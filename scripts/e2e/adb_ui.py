#!/usr/bin/env python3
"""Uses the SecondDesk app through adb the way a person does: it reads the
screen, taps buttons and types. The app has no test hooks."""

import json
import os
import re
import ssl
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET

PACKAGE = "io.github.leopck.seconddesk.debug"
ARTIFACTS = os.environ.get("ARTIFACTS", ".")
HOST = "10.0.2.2"  # The build machine, seen from the emulator.
API = "https://127.0.0.1:47990/api/pin"


def adb(*args):
    return subprocess.run(("adb",) + args, check=True, stdout=subprocess.PIPE).stdout


def screenshot(name):
    with open(os.path.join(ARTIFACTS, name + ".png"), "wb") as output:
        output.write(adb("exec-out", "screencap", "-p"))


def nodes():
    """All elements on the screen, or none while it is still changing."""
    done = subprocess.run(["adb", "exec-out", "uiautomator", "dump", "/dev/tty"],
                          stdout=subprocess.PIPE, stderr=subprocess.DEVNULL).stdout
    start, end = done.find(b"<?xml"), done.rfind(b"</hierarchy>")
    if start < 0 or end < 0:
        return []
    return list(ET.fromstring(done[start:end + len(b"</hierarchy>")]).iter("node"))


def find(wanted, timeout=60):
    deadline = time.time() + timeout
    while True:
        shown = nodes()
        matches = [node for node in shown if wanted(node)]
        if matches:
            return matches[0]
        # The build machine is slow, and Android then complains about its own launcher.
        if any("isn't responding" in node.get("text", "") for node in shown):
            for node in shown:
                if node.get("text") == "Wait":
                    tap(node)
        if time.time() > deadline:
            raise RuntimeError("Not on the screen in time")
        time.sleep(1)


def text(value):
    def matches(node):
        shown = node.get("text", "") + "\n" + node.get("content-desc", "")
        return value.lower() in shown.lower()
    return matches


def tap(node, hold=False):
    x1, y1, x2, y2 = (int(v) for v in re.findall(r"-?\d+", node.get("bounds")))
    x, y = str((x1 + x2) // 2), str((y1 + y2) // 2)
    if hold:
        adb("shell", "input", "swipe", x, y, x, y, "1200")
    else:
        adb("shell", "input", "tap", x, y)


def step(message):
    print("step: " + message, flush=True)


def open_app():
    """Exactly what a tap on the app icon does: a running app comes back as it was."""
    adb("shell", "am", "start", "-W", "-a", "android.intent.action.MAIN",
        "-c", "android.intent.category.LAUNCHER", "-f", "0x10200000",
        "-n", PACKAGE + "/com.limelight.PcView")


def host_api(body=None):
    context = ssl.create_default_context()
    context.check_hostname = False
    context.verify_mode = ssl.CERT_NONE
    request = urllib.request.Request(
        API, data=json.dumps(body).encode() if body else None,
        headers={"Content-Type": "application/json", "Authorization": "Basic " + os.environ["SUNSHINE_AUTH"]})
    with urllib.request.urlopen(request, context=context, timeout=60) as response:
        return json.load(response)


def approve(pin):
    waiting = host_api()["pairings"]
    if len(waiting) != 1:
        raise RuntimeError("Expected one pairing request on the host, found %r" % waiting)
    answer = host_api({"pin": pin, "name": "e2e", "pairing_id": waiting[0]["id"]})
    if answer.get("status") is not True:
        raise RuntimeError("The host refused the PIN: %r" % answer)


def pair_and_stream():
    step("add the computer")
    open_app()
    time.sleep(3)
    screenshot("01-computers")
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/com.limelight.preferences.AddComputerManually")
    tap(find(lambda node: node.get("class") == "android.widget.EditText"))
    adb("shell", "input", "text", HOST)
    screenshot("02-add")
    adb("shell", "input", "keyevent", "KEYCODE_ENTER")
    time.sleep(8)

    step("pair with the PIN")
    open_app()
    tap(find(text("fixture")), hold=True)
    screenshot("03-menu")
    tap(find(text("Pair with PC")))
    pin_node = find(lambda node: re.search(r"PIN[^0-9]*\d{4}", node.get("text", ""), re.S))
    screenshot("04-pin")
    approve(re.search(r"PIN[^0-9]*(\d{4})", pin_node.get("text"), re.S).group(1))

    step("open the desktop")
    try:
        desktop = find(text("Desktop"), timeout=20)
    except RuntimeError:
        tap(find(text("fixture")))
        desktop = find(text("Desktop"))
    screenshot("05-apps")
    tap(desktop)


def use_key_bar():
    step("open the session menu and the key bar")
    tap(find(text("Session menu")))
    keyboard = find(lambda node: node.get("text") == "Keyboard")
    screenshot("06-session-menu")
    tap(keyboard)
    ctrl = find(lambda node: node.get("text", "").lower() == "ctrl")
    screenshot("07-key-bar")
    tap(ctrl)
    time.sleep(1)
    screenshot("08-ctrl")


if __name__ == "__main__":
    try:
        if sys.argv[1:] == ["open"]:
            open_app()
        elif sys.argv[1:] == ["key-bar"]:
            use_key_bar()
        else:
            pair_and_stream()
    except Exception:
        screenshot("failed")
        for shown in nodes():
            if shown.get("text") or shown.get("content-desc"):
                print("on screen: %r %r" % (shown.get("text"), shown.get("content-desc")), file=sys.stderr)
        raise
