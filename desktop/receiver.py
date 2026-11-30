"""Galaxy Watch Touchpad Windows receiver. Start/stop is explicit; no autostart."""
import argparse
import base64
import ctypes
from ctypes import wintypes
import ipaddress
import json
import math
import os
from pathlib import Path
import queue
import socket
import sys
import threading
import time
import tkinter as tk
from tkinter import ttk, messagebox

from lan_protocol import Packet, Kind, SecureChannel, InputGate, token_key, new_token, READY, ACK, REJECTED


ULONG_PTR = ctypes.c_size_t


class MOUSEINPUT(ctypes.Structure):
    _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD), ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [("wVk", wintypes.WORD), ("wScan", wintypes.WORD), ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]


class INPUTUNION(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT)]


class INPUT(ctypes.Structure):
    _anonymous_ = ("u",)
    _fields_ = [("type", wintypes.DWORD), ("u", INPUTUNION)]


def mouse(flags, dx=0, dy=0, data=0):
    return INPUT(type=0, u=INPUTUNION(mi=MOUSEINPUT(dx, dy, data & 0xFFFFFFFF, flags, 0, 0)))


def key(vk, up=False):
    return INPUT(type=1, u=INPUTUNION(ki=KEYBDINPUT(vk, 0, 2 if up else 0, 0, 0)))


class WindowsInput:
    def __init__(self):
        self.user = ctypes.WinDLL("user32", use_last_error=True)
        self.user.SendInput.argtypes = [wintypes.UINT, ctypes.POINTER(INPUT), ctypes.c_int]
        self.user.SendInput.restype = wintypes.UINT
        self.user.OpenInputDesktop.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        self.user.OpenInputDesktop.restype = wintypes.HANDLE
        self.user.CloseDesktop.argtypes = [wintypes.HANDLE]
        self.user.GetUserObjectInformationW.argtypes = [wintypes.HANDLE, ctypes.c_int, ctypes.c_void_p, wintypes.DWORD, ctypes.POINTER(wintypes.DWORD)]
        self.user.GetAsyncKeyState.argtypes = [ctypes.c_int]
        self.user.GetAsyncKeyState.restype = ctypes.c_short
        self.remainder_x = self.remainder_y = self.wheel_x = self.wheel_y = self.zoom = 0.0
        self.dragging = False

    def ready(self):
        desktop = self.user.OpenInputDesktop(0, False, 1)
        if not desktop:
            return False
        try:
            name = ctypes.create_unicode_buffer(64)
            needed = wintypes.DWORD()
            return bool(self.user.GetUserObjectInformationW(desktop, 2, name, ctypes.sizeof(name), ctypes.byref(needed))) and name.value.casefold() == "default"
        finally:
            self.user.CloseDesktop(desktop)

    def send(self, inputs):
        if not inputs:
            return
        data = (INPUT * len(inputs))(*inputs)
        if self.user.SendInput(len(inputs), data, ctypes.sizeof(INPUT)) != len(inputs):
            raise OSError("Windows가 입력을 거부했습니다. 관리자 창·잠금 화면은 제어할 수 없습니다.")

    def hotkey(self, vk, modifier):
        held = bool(self.user.GetAsyncKeyState(modifier) & 0x8000)
        inputs = ([] if held else [key(modifier)]) + [key(vk), key(vk, True)] + ([] if held else [key(modifier, True)])
        try:
            self.send(inputs)
        except OSError:
            if not held:
                self.send([key(modifier, True)])
            raise

    def action(self, packet):
        kind, x, y = packet.kind, packet.x, packet.y
        if kind == Kind.MOVE:
            self.remainder_x += max(-160, min(160, x)); self.remainder_y += max(-160, min(160, y))
            dx, dy = int(self.remainder_x), int(self.remainder_y)
            self.remainder_x -= dx; self.remainder_y -= dy
            if dx or dy:
                self.send([mouse(0x0001, dx, dy)])
        elif kind in (Kind.CLICK, Kind.DOUBLE_CLICK):
            self.send([mouse(0x0002), mouse(0x0004)] * (2 if kind == Kind.DOUBLE_CLICK else 1))
        elif kind == Kind.LONG_PRESS:
            self.send([mouse(0x0008), mouse(0x0010)])  # Windows context menu
        elif kind == Kind.SCROLL:
            self.wheel_x += x * 3; self.wheel_y -= y * 3
            dx, dy = int(self.wheel_x), int(self.wheel_y)
            self.wheel_x -= dx; self.wheel_y -= dy
            if dx: self.send([mouse(0x1000, data=dx)])
            if dy: self.send([mouse(0x0800, data=dy)])
        elif kind == Kind.ZOOM:
            # Ctrl+wheel is the supported desktop equivalent in browsers and many apps.
            self.zoom += max(-.7, min(.7, x))
            steps = int(self.zoom / .08)
            if steps:
                self.zoom -= steps * .08
                held = bool(self.user.GetAsyncKeyState(0x11) & 0x8000)
                try:
                    self.send(([] if held else [key(0x11)]) + [mouse(0x0800, data=120*steps)] + ([] if held else [key(0x11, True)]))
                except OSError:
                    if not held: self.send([key(0x11, True)])
                    raise
        elif kind == Kind.RECENTS:
            self.hotkey(0x09, 0x5B)  # Win+Tab
        elif kind == Kind.HOME:
            self.hotkey(0x44, 0x5B)  # Win+D
        elif kind == Kind.BACK:
            self.hotkey(0x25, 0x12)  # Alt+Left
        elif kind == Kind.DRAG_START:
            if not self.dragging: self.send([mouse(0x0002)]); self.dragging = True
        elif kind in (Kind.DRAG_END, Kind.STOP):
            self.release()
        else:
            return False
        return True

    def release(self):
        if self.dragging:
            self.send([mouse(0x0004)])
            self.dragging = False
        self.remainder_x = self.remainder_y = self.wheel_x = self.wheel_y = self.zoom = 0.0


class Receiver:
    def __init__(self, token, controller, report, port=40678):
        self.secret = token_key(token)
        self.controller, self.report, self.port = controller, report, port
        self.stop_event = threading.Event()
        self.listener = self.client = None
        self.thread = None

    def start(self):
        self.thread = threading.Thread(target=self.run, daemon=True)
        self.thread.start()

    def stop(self):
        self.stop_event.set()
        for sock in (self.client, self.listener):
            if sock:
                try: sock.shutdown(socket.SHUT_RDWR)
                except OSError: pass
                sock.close()
        if self.thread: self.thread.join(timeout=3)

    def run(self):
        try:
            with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
                self.listener = listener
                # Exclusive binding prevents a second local app hijacking this endpoint.
                if hasattr(socket, "SO_EXCLUSIVEADDRUSE"): listener.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
                listener.bind(("0.0.0.0", self.port)); listener.listen(2); listener.settimeout(.5)
                self.port = listener.getsockname()[1]
                self.report("수신 대기 · 휴대전화에서 이 PC를 선택하세요")
                while not self.stop_event.is_set():
                    try: client, _ = listener.accept()
                    except socket.timeout: continue
                    except OSError:
                        if self.stop_event.is_set(): break
                        raise
                    authenticated = False
                    with client:
                        self.client = client
                        client.settimeout(2.5); client.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                        try:
                            wire = SecureChannel(client, self.secret)
                            gate = InputGate()
                            while not self.stop_event.is_set():
                                packet = wire.read()
                                now = time.monotonic_ns()
                                if not authenticated:
                                    if packet.kind != Kind.HELLO: raise ValueError("Handshake required")
                                    authenticated = True
                                    self.report("휴대전화 연결됨 · 입력 수신 중")
                                available = self.controller.ready()
                                accepted = gate.accept(packet, now)
                                if accepted and packet.kind != Kind.HELLO:
                                    accepted = available and self.controller.action(packet)
                                if not available: self.controller.release()
                                wire.write(Packet(Kind.STATUS, packet.session, packet.sequence, time.monotonic_ns(), packet.time,
                                                  flags=ACK | (READY if available else 0) | (0 if accepted else REJECTED)))
                        except Exception as exc:
                            # Never log packet contents or pairing keys.
                            if authenticated and not self.stop_event.is_set():
                                self.report("연결 종료 · 수신 대기" if not isinstance(exc, OSError) else "연결 종료 · 네트워크 또는 Windows 입력 권한 확인")
                        finally:
                            if authenticated:
                                try: self.controller.release()
                                except OSError: pass
                            self.client = None
        except OSError:
            if not self.stop_event.is_set(): self.report("수신 실패 · 포트 40678 사용 여부와 방화벽을 확인하세요")
        finally:
            self.listener = None


def load_token(directory):
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / "receiver-key.json"
    if path.exists():
        value = json.loads(path.read_text(encoding="utf-8"))["token"]
        token_key(value)
        return value
    value = new_token()
    path.write_text(json.dumps({"token": value}), encoding="utf-8")
    return value


class App:
    def __init__(self, root, directory, controller=None):
        self.root = root
        self.token = load_token(directory)
        self.controller = controller or WindowsInput()
        self.receiver = None
        self.events = queue.Queue(maxsize=32)
        root.title("Galaxy Watch Touchpad · Windows 수신기")
        root.geometry("660x530"); root.minsize(580, 500)
        root.configure(background="#101c2d")
        style = ttk.Style(root); style.theme_use("clam")
        style.configure("TFrame", background="#101c2d")
        style.configure("TLabel", background="#101c2d", foreground="#d7e9fa", font=("맑은 고딕", 10))
        style.configure("Title.TLabel", font=("맑은 고딕", 20, "bold"), foreground="#80d8ff")
        style.configure("TButton", font=("맑은 고딕", 11), padding=10)
        frame = ttk.Frame(root, padding=28); frame.pack(fill="both", expand=True)
        ttk.Label(frame, text="Galaxy Watch Touchpad", style="Title.TLabel").pack(anchor="w")
        ttk.Label(frame, text="Windows PC를 워치의 터치패드로 조작합니다.").pack(anchor="w", pady=(6, 16))
        self.status = tk.StringVar(value="중지됨 · 수신 시작을 누르세요")
        ttk.Label(frame, textvariable=self.status, wraplength=570).pack(anchor="w", pady=(0, 14))
        self.button = ttk.Button(frame, text="수신 시작", command=self.toggle); self.button.pack(fill="x")
        ttk.Label(frame, text="휴대전화와 PC를 같은 Wi-Fi에 연결하고 아래 연결키를\n휴대전화 Air Mouse → 연결 기기에 등록하세요.").pack(anchor="w", pady=(18, 8))
        addresses = sorted({info[4][0] for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET) if ipaddress.ip_address(info[4][0]).is_private and not info[4][0].startswith("127.")})
        self.address = tk.StringVar(value=addresses[0] if addresses else "127.0.0.1")
        chooser = ttk.Combobox(frame, textvariable=self.address, values=addresses, state="readonly"); chooser.pack(fill="x")
        self.code = tk.StringVar()
        def refresh(*_): self.code.set(f"am1://{self.address.get()}:40678/{self.token}")
        self.address.trace_add("write", refresh); refresh()
        entry = ttk.Entry(frame, textvariable=self.code, state="readonly", show="●"); entry.pack(fill="x", pady=8)
        ttk.Button(frame, text="연결키 복사", command=self.copy).pack(fill="x")
        ttk.Label(frame, text="탭·이동·가로/세로 스크롤 지원. 핀치는 Ctrl+휠로 확대합니다.\n아래 끝에서 위로 밀고 홀드 = 작업 보기. 오른쪽 끝에서 왼쪽 = 뒤로.\n관리자 창·잠금 화면에서는 동작하지 않습니다.\nBluetooth 마우스 + 기존 Multi Control 경로에서는 이 수신기가 필요 없습니다.", wraplength=580).pack(anchor="w", pady=(18, 0))
        root.protocol("WM_DELETE_WINDOW", self.close)
        root.after(100, self.poll)

    def report(self, message):
        try: self.events.put_nowait(message)
        except queue.Full: pass

    def poll(self):
        while not self.events.empty(): self.status.set(self.events.get_nowait())
        self.root.after(100, self.poll)

    def copy(self):
        self.root.clipboard_clear(); self.root.clipboard_append(self.code.get())
        self.status.set("연결키를 복사했습니다 · 휴대전화에 붙여넣으세요")

    def toggle(self):
        if self.receiver:
            self.receiver.stop(); self.receiver = None
            self.button.configure(text="수신 시작"); self.status.set("중지됨")
        else:
            self.receiver = Receiver(self.token, self.controller, self.report)
            self.receiver.start(); self.button.configure(text="수신 중지")

    def close(self):
        if self.receiver: self.receiver.stop()
        self.root.destroy()


def main():
    parser = argparse.ArgumentParser(); parser.add_argument("--smoke-test", action="store_true"); parser.add_argument("--data-dir", type=Path)
    args = parser.parse_args()
    if os.name != "nt": raise SystemExit("Windows 전용 수신기입니다")
    try: ctypes.windll.user32.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
    except (OSError, AttributeError): pass
    directory = args.data_dir or Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "GalaxyWatchTouchpad"
    root = tk.Tk()
    if args.smoke_test: root.withdraw()
    try:
        app = App(root, directory)
        if args.smoke_test:
            root.withdraw(); root.update(); assert ctypes.sizeof(INPUT) == (40 if ctypes.sizeof(ctypes.c_void_p) == 8 else 28)
            app.close(); print("Windows UI and native input layout: PASS (no input injected)")
        else:
            root.mainloop()
    except Exception:
        if not args.smoke_test:
            root.withdraw(); messagebox.showerror("Air Mouse", "수신기를 시작할 수 없습니다. 설치 파일·사용자 폴더 권한을 확인하세요.")
        root.destroy()
        raise


if __name__ == "__main__":
    main()
