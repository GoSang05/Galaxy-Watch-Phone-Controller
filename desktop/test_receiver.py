import ctypes
from dataclasses import replace
import queue
import socket
import threading
import time
import unittest

from cryptography.exceptions import InvalidTag
from lan_protocol import *
from receiver import Receiver, WindowsInput, INPUT, MOUSEINPUT


class FakeInput:
    def __init__(self): self.actions = queue.Queue(); self.released = 0; self.available = True
    def ready(self): return self.available
    def action(self, packet): self.actions.put(packet); return True
    def release(self): self.released += 1


class RecordingInput(WindowsInput):
    def __init__(self):
        super().__init__()
        self.recorded = []
        class User:
            def GetAsyncKeyState(self, _): return 0
        self.user = User()
    def send(self, inputs): self.recorded.extend(inputs)


class ProtocolTests(unittest.TestCase):
    def test_packet_round_trip_and_invalid_values(self):
        self.assertEqual(FORMAT.size, 52)
        for kind in Kind:
            p = Packet(kind, -5, 123, 555, 444, 1.25, -3.5, ACTIVE, 50)
            self.assertEqual(Packet.decode(p.encode()), p)
        for p in (Packet(Kind.MOVE, 1, x=float("nan")), Packet(Kind.ZOOM, 1, sequence=-1)):
            with self.assertRaises(ValueError): Packet.decode(p.encode())

    def test_gate_rejects_stale_replayed_wrong_session_and_expired(self):
        gate = InputGate(); now = 1_000_000_000
        self.assertTrue(gate.accept(Packet(Kind.HELLO, 1), now))
        p = Packet(Kind.ZOOM, 1, 50, now, x=.2)
        self.assertTrue(gate.accept(p, now)); self.assertFalse(gate.accept(p, now))
        self.assertFalse(gate.accept(replace(p, sequence=51, time=now-251_000_000), now))
        self.assertFalse(gate.accept(replace(p, sequence=51, time=now+101_000_000), now))
        self.assertFalse(gate.accept(replace(p, sequence=51, session=2), now))
        self.assertTrue(gate.accept(Packet(Kind.RECENTS, 1, 1, now), now))
        self.assertFalse(gate.accept(replace(p, sequence=51, time=now+3_000_000_000), now+3_000_000_000))


class WindowsMappingTests(unittest.TestCase):
    def test_native_struct_layout_matches_win32(self):
        self.assertEqual(ctypes.sizeof(INPUT), 40 if ctypes.sizeof(ctypes.c_void_p)==8 else 28)
        self.assertEqual(MOUSEINPUT.dwExtraInfo.offset, 24 if ctypes.sizeof(ctypes.c_void_p)==8 else 20)

    def test_subpixel_move_accumulates_without_sending_clicks(self):
        target = RecordingInput()
        for _ in range(4): target.action(Packet(Kind.MOVE, 1, x=.4))
        self.assertEqual(len(target.recorded), 1)
        self.assertEqual(target.recorded[0].mi.dwFlags, 1)
        self.assertEqual(target.recorded[0].mi.dx, 1)
        target.release(); self.assertEqual(target.remainder_x, 0)

    def test_vertical_horizontal_scroll_and_zoom_directions(self):
        target = RecordingInput(); target.action(Packet(Kind.SCROLL, 1, x=10, y=20))
        self.assertEqual([i.mi.dwFlags for i in target.recorded], [0x1000, 0x800])
        self.assertEqual(ctypes.c_int32(target.recorded[0].mi.mouseData).value, 30)
        self.assertEqual(ctypes.c_int32(target.recorded[1].mi.mouseData).value, -60)
        target.recorded.clear(); target.action(Packet(Kind.ZOOM, 1, x=.2))
        self.assertEqual([i.type for i in target.recorded], [1, 0, 1])
        self.assertGreater(ctypes.c_int32(target.recorded[1].mi.mouseData).value, 0)
        self.assertEqual(target.recorded[-1].ki.dwFlags, 2)

    def test_navigation_shortcuts_and_drag_cleanup(self):
        target = RecordingInput()
        for kind, modifier, vk in ((Kind.RECENTS,0x5b,0x09),(Kind.HOME,0x5b,0x44),(Kind.BACK,0x12,0x25)):
            target.recorded.clear(); target.action(Packet(kind, 1))
            self.assertEqual([i.ki.wVk for i in target.recorded], [modifier, vk, vk, modifier])
            self.assertEqual([i.ki.dwFlags for i in target.recorded], [0,0,2,2])
        target.recorded.clear(); target.action(Packet(Kind.DRAG_START, 1)); target.release()
        self.assertEqual([i.mi.dwFlags for i in target.recorded], [2,4]); self.assertFalse(target.dragging)


class NetworkTests(unittest.TestCase):
    def setUp(self):
        self.controller = FakeInput(); self.token = new_token()
        self.receiver = Receiver(self.token, self.controller, lambda _: None, port=0)
        self.receiver.start()
        until = time.monotonic()+3
        while self.receiver.port==0 and time.monotonic()<until: time.sleep(.01)
        self.assertNotEqual(self.receiver.port, 0)
    def tearDown(self): self.receiver.stop()
    def connect(self, token=None):
        sock = socket.create_connection(("127.0.0.1",self.receiver.port), timeout=2)
        return sock, SecureChannel(sock, token_key(token or self.token), server=False)

    def test_authenticated_click_ack_and_stale_input_discard(self):
        sock, wire = self.connect()
        with sock:
            wire.write(Packet(Kind.HELLO,7,1,time.monotonic_ns(),flags=ACTIVE)); reply = wire.read()
            self.assertTrue(reply.flags & READY)
            now = time.monotonic_ns(); p = Packet(Kind.CLICK,7,2,now,flags=ACTIVE)
            wire.write(p); self.assertFalse(wire.read().flags & REJECTED)
            self.assertEqual(self.controller.actions.get(timeout=1),p)
            wire.write(p); self.assertTrue(wire.read().flags & REJECTED)
            wire.write(replace(p,sequence=3,time=now-500_000_000)); self.assertTrue(wire.read().flags & REJECTED)
            self.assertTrue(self.controller.actions.empty())

    def test_wrong_pairing_key_cannot_control(self):
        sock, wire = self.connect(new_token())
        with sock:
            wire.write(Packet(Kind.HELLO,1))
            with self.assertRaises((EOFError, OSError, InvalidTag)): wire.read()
        self.assertTrue(self.controller.actions.empty())

    def test_lock_disables_input_and_disconnect_releases(self):
        sock, wire = self.connect()
        with sock:
            wire.write(Packet(Kind.HELLO,8,time=time.monotonic_ns())); wire.read()
            self.controller.available = False
            wire.write(Packet(Kind.MOVE,8,1,time.monotonic_ns(),x=20)); self.assertTrue(wire.read().flags & REJECTED)
            self.assertTrue(self.controller.actions.empty())
        until=time.monotonic()+1
        while not self.controller.released and time.monotonic()<until: time.sleep(.01)
        self.assertGreater(self.controller.released,0)

    def test_tampered_ciphertext_is_rejected(self):
        sock, wire = self.connect()
        class Tamper:
            def sendall(self, data): sock.sendall(data[:-1]+bytes([data[-1]^1]))
        with sock:
            wire.sock=Tamper(); wire.write(Packet(Kind.HELLO,1))
            with self.assertRaises((EOFError,OSError)): receive_exact(sock,1)
        self.assertTrue(self.controller.actions.empty())


if __name__ == "__main__": unittest.main()
