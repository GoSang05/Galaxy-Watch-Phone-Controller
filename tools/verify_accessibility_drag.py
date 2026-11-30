"""Real Android DOWN/MOVE/UP regression, using only the app's empty debug window.

Requires USB/wireless ADB and the user-enabled accessibility service. No permission
or setting is modified. The debug activity is protected by shell's DUMP permission
and is absent from release APKs. Instrumentation is deliberately not used: it kills
the target process that also hosts the live accessibility service.
"""
import argparse
import re
import subprocess
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--phone", required=True)
    parser.add_argument("--watch", help="Also test the real Watch8 -> Data Layer -> phone path")
    parser.add_argument("--watch-only", action="store_true", help="Run only the end-to-end case (requires --watch)")
    args = parser.parse_args()

    def device_shell(serial, *command):
        return subprocess.run([args.adb, "-s", serial, "shell", *command],
                              check=True, capture_output=True, text=True, encoding="utf-8", timeout=15).stdout

    def shell(*command):
        return device_shell(args.phone, *command)

    if args.watch_only and not args.watch:
        parser.error("--watch-only requires --watch")
    for mode in (() if args.watch_only else ("engine", "subpixel", "hold-only", "release-in-flight")):
        shell("am", "start", "-W", "-f", "0x10008000", "-n",
              "dev.galaxy.airmouse/dev.galaxy.airmouse.mobile.DragProbeActivity", "--es", "mode", mode)
        deadline = time.monotonic() + 12
        result = ""
        while time.monotonic() < deadline:
            result = shell("run-as", "dev.galaxy.airmouse", "cat", "files/drag-probe.txt")
            if "RESULT " in result or "NO_SERVICE" in result:
                break
            time.sleep(.15)
        print(mode + ":\n" + result, flush=True)
        match = re.search(r"RESULT downs=(\d+) moves=(\d+) ups=(\d+) cancels=(\d+) travel=([\d.]+) errors=(\d+) active=(\w+)", result)
        assert match, "Missing live-service test result: " + mode
        down, move, up, cancel, travel, errors, active = match.groups()
        assert (down, up, cancel, errors, active) == ("1", "1", "0", "0", "false"), result
        if mode != "hold-only":
            assert int(move) > 0 and float(travel) > 200, result
        if mode in ("engine", "subpixel"):
            assert "HOLD downs=1 ups=0 cancels=0 active=true" in result, result
        print("PASS " + mode, flush=True)
    if not args.watch_only:
        print("PASS: 4 live Android drag regressions", flush=True)
    if args.watch:
        device_shell(args.watch, "input", "keyevent", "224")
        device_shell(args.watch, "am", "start", "-W", "-n", "dev.galaxy.airmouse/dev.galaxy.airmouse.wear.MainActivity")
        time.sleep(3.5)  # Capability discovery plus HELLO/STATUS clock handshake.
        shell("am", "start", "-W", "-f", "0x10008000", "-n",
              "dev.galaxy.airmouse/dev.galaxy.airmouse.mobile.DragProbeActivity", "--es", "mode", "watch")
        time.sleep(1.3)
        assert "dev.galaxy.airmouse/" in shell("dumpsys", "window").split("mCurrentFocus=")[-1].splitlines()[0]
        watch_focus = device_shell(args.watch, "dumpsys", "window")
        assert "dev.galaxy.airmouse/" in watch_focus.split("mCurrentFocus=")[-1].splitlines()[0], "Watch app must be in foreground"
        size = device_shell(args.watch, "wm", "size")
        width, height = map(int, re.findall(r"(\d+)x(\d+)", size)[-1])
        x, y, end_y = width//2, height//2, int(height*.33)
        # Only the watch's empty touchpad receives synthetic input. The phone
        # receives actual app/Data Layer/AccessibilityService events in its probe.
        command = (f"input touchscreen tap {x} {y}; sleep 0.08; "
                   f"input touchscreen motionevent DOWN {x} {y}; sleep 0.25; "
                   f"input touchscreen motionevent MOVE {x} {end_y}; sleep 0.4; "
                   f"input touchscreen motionevent UP {x} {end_y}")
        device_shell(args.watch, command)
        time.sleep(.5)
        result = shell("run-as", "dev.galaxy.airmouse", "cat", "files/drag-probe.txt")
        print("watch-to-phone:\n" + result, flush=True)
        events = re.findall(r"TOUCH action=1 downs=(\d+) moves=(\d+) ups=(\d+) cancels=(\d+) travel=([\d.]+)", result)
        assert events, "Watch drag never reached phone UP: " + result
        down, move, up, cancel, travel = events[-1]
        assert (down, up, cancel) == ("1", "1", "0") and int(move)>0 and float(travel)>5, result
        print("PASS: real Watch -> Data Layer -> phone continuous drag", flush=True)


if __name__ == "__main__":
    main()
