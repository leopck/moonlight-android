#!/usr/bin/env python3
"""Drive the production SecondDesk activities through adb; no app test hooks."""

import argparse
import re
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.leopck.seconddesk.debug"


def adb(*args, check=True):
    return subprocess.check_output(["adb"] + list(args)) if check else subprocess.call(["adb"] + list(args))


def dump():
    with tempfile.NamedTemporaryFile(suffix=".xml") as output:
        path = "/sdcard/window.xml"
        subprocess.check_output(["adb", "shell", "uiautomator", "dump", path],
                                stderr=subprocess.DEVNULL)
        subprocess.check_output(["adb", "pull", path, output.name], stdout=subprocess.DEVNULL)
        return ET.parse(output.name).getroot()


def center(node):
    values = [int(value) for value in re.findall(r"\d+", node.attrib["bounds"])]
    return str((values[0] + values[2]) // 2), str((values[1] + values[3]) // 2)


def nodes_with_text(text):
    root = dump()
    return [node for node in root.iter("node")
            if text.lower() in node.attrib.get("text", "").lower()]


def click_text(text, long_press=False, timeout=45):
    deadline = time.time() + timeout
    while time.time() < deadline:
        matches = nodes_with_text(text)
        if matches:
            x, y = center(matches[-1])
            if long_press:
                adb("shell", "input", "swipe", x, y, x, y, "1000")
            else:
                adb("shell", "input", "tap", x, y)
            return
        time.sleep(1)
    raise RuntimeError("Text not found: " + text)


def launch(component):
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/" + component)


def add_and_pair(host, api, username, password):
    launch("com.limelight/.preferences.AddComputerManually")
    root = dump()
    matches = [node for node in root.iter("node")
               if node.attrib.get("class") == "android.widget.EditText"]
    if not matches:
        click_text("Tailscale name")
        matches = nodes_with_text("Tailscale name")
    x, y = center(matches[0])
    adb("shell", "input", "tap", x, y)
    adb("shell", "input", "text", host)
    click_text("OK")
    time.sleep(12)
    launch("com.limelight/.PcView")
    click_text("fixture", long_press=True, timeout=60)
    click_text("Pair with PC")
    deadline = time.time() + 30
    pin = None
    while time.time() < deadline and pin is None:
        root = dump()
        for node in root.iter("node"):
            match = re.search(r"\b(\d{4})\b", node.attrib.get("text", ""))
            if match:
                pin = match.group(1)
                break
        if pin is None:
            time.sleep(1)
    if pin is None:
        raise RuntimeError("Pairing PIN was not displayed")
    subprocess.check_call(["curl", "-fsSk", "-u", username + ":" + password,
                           "-H", "Content-Type: application/json", "-X", "POST", api + "/api/pin",
                           "--data", '{"pin":"%s","name":"seconddesk-e2e"}' % pin])
    time.sleep(10)
    launch("com.limelight/.PcView")
    click_text("fixture", timeout=60)
    click_text("Desktop", timeout=60)
    time.sleep(20)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["add-pair-stream"])
    parser.add_argument("--host", default="10.0.2.2")
    parser.add_argument("--api", default="https://127.0.0.1:47990")
    parser.add_argument("--username", default="e2e")
    parser.add_argument("--password", default="e2e-only-password")
    args = parser.parse_args()
    add_and_pair(args.host, args.api, args.username, args.password)


if __name__ == "__main__":
    main()
