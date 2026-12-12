"""Run against a fresh, unlocked phone emulator with an installed release and no active locks."""
import argparse
import re
import subprocess
import time
from xml.etree import ElementTree

APP = "com.focuslock.app.preview18"
ACTIVITY = APP + "/com.focuslock.app.MainActivity"


def shell(*args):
    return subprocess.check_output(
        ["adb", "-s", serial, "shell", *map(str, args)], timeout=150, text=True
    ).strip()


def wait_for(*labels, rotation=None):
    deadline = time.monotonic() + 125
    seen = set()
    while time.monotonic() < deadline:
        # Read the focused window, including a dialog in its own window.
        dump = shell('ui=$(mktemp /data/local/tmp/focus-ui.XXXXXX) || exit 1; '
                     'uiautomator dump "$ui" >/dev/null && cat "$ui"; rm -f "$ui"')
        start, end = dump.find("<hierarchy"), dump.rfind("</hierarchy>")
        if start >= 0 and end >= 0:
            root = ElementTree.fromstring(dump[start:end + len("</hierarchy>")])
            nodes = [n for n in root.iter("node") if n.get("package") == APP]
            seen = {n.get("text") for n in nodes}
            if (rotation is None or root.get("rotation") == str(rotation)) and all(label in seen for label in labels):
                return nodes
        time.sleep(1)
    raise AssertionError(f"Expected {labels} at rotation {rotation}, found {seen}")


def center(nodes, label):
    node = next(n for n in nodes if n.get("text") == label)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    return (left + right) // 2, (top + bottom) // 2


def swipe(nodes, right):
    x, edit_y = center(nodes, "Edit time")
    _, tab_y = center(nodes, "Soft Lock")
    # Leave time for MOVE events on software-emulated devices. Crossing the blank
    # space above the clock also avoids accidentally opening it when a guest stalls.
    y = (edit_y + tab_y) // 2
    # The timer is centered in the safe area. Start well inside Android's Back gesture inset.
    distance = x * 2 // 3
    if not right:
        distance = -distance
    shell("input", "swipe", x - distance, y, x + distance, y, 1500)


def run():
    if shell("getprop", "ro.kernel.qemu") != "1" and shell("getprop", "ro.boot.qemu") != "1":
        raise RuntimeError("Use an Android emulator")
    rotation = shell("settings get system user_rotation")
    automatic = shell("settings get system accelerometer_rotation")
    try:
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation 0")
        shell("am", "start", "-n", ACTIVITY)
        soft = wait_for("24:00:00", "Edit time")
        swipe(soft, True)
        hard = wait_for("01:00:00", "Schedules", "Edit time")
        print("Soft to Hard passed", flush=True)
        shell("input", "tap", *center(hard, "Edit time"))
        wait_for("Duration", "Hours", "Minutes")
        shell("settings put system user_rotation 1")
        time.sleep(2)
        wait_for("Duration", "Hours", "Minutes", rotation=1)
        shell("settings put system user_rotation 0")
        time.sleep(2)
        wait_for("Duration", "Hours", "Minutes", rotation=0)
        shell("input keyevent BACK")
        hard = wait_for("01:00:00", "Schedules", "Edit time")
        print("Duration editor survives rotation and cancel preserves the original time", flush=True)
        swipe(hard, False)
        wait_for("24:00:00", "Edit time")
        print("Hard to Soft passed", flush=True)
    finally:
        for key, value in [("user_rotation", rotation), ("accelerometer_rotation", automatic)]:
            if value == "null":
                shell("settings", "delete", "system", key)
            else:
                shell("settings", "put", "system", key, value)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="ADB emulator serial")
    serial = parser.parse_args().serial
    run()
