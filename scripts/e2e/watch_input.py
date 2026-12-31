#!/usr/bin/env python3
"""Prints key and button presses and releases from all input devices of this machine.

Sunshine creates kernel input devices, which a virtual X display never sees.
"""

import glob
import os
import select
import struct
import time

EVENT = struct.Struct("llHHi")
EV_KEY, EV_ABS = 1, 3
NAMES = {0x110: "BTN_LEFT", 0x111: "BTN_RIGHT", 29: "KEY_LEFTCTRL", 30: "KEY_A", 48: "KEY_B"}

opened = {}
while True:
    for path in glob.glob("/dev/input/event*"):
        if path not in opened.values():
            try:
                opened[os.open(path, os.O_RDONLY | os.O_NONBLOCK)] = path
                print("device " + path, flush=True)
            except OSError:
                pass
    if not opened:
        time.sleep(0.2)
        continue
    for fd in select.select(list(opened), [], [], 0.2)[0]:
        try:
            data = os.read(fd, EVENT.size * 64)
        except OSError:
            os.close(fd)
            del opened[fd]
            continue
        for offset in range(0, len(data) - EVENT.size + 1, EVENT.size):
            _, _, kind, code, value = EVENT.unpack_from(data, offset)
            if kind == EV_KEY and value in (0, 1):
                print(("release ", "press ")[value] + NAMES.get(code, str(code)), flush=True)
            elif kind == EV_ABS:
                print("abs %d %d" % (code, value), flush=True)
