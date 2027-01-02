#!/usr/bin/env python3
"""Drives the debug APK on a running emulator and records what happens.

Before the accessibility service is switched on, the harness reads the screen with uiautomator and taps labelled
controls. uiautomator suspends every other accessibility service while it runs, so once Nega's service is on the
harness stops using it. From then on it sends debug broadcasts (see DebugControlReceiver), takes screenshots and
reads the results from logcat. Everything lands in the output folder. A failed step is logged and the run carries
on, so one run shows as much as possible.
"""
import base64
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import struct
import time
import xml.etree.ElementTree as ET
import zipfile
import zlib

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.zdmgold.autoclickernega.debug"
SERVICE = f"{PKG}/com.zdmgold.autoclickernega.service.NegaAccessibilityService"
MAIN = f"{PKG}/com.zdmgold.autoclickernega.MainActivity"
RECEIVER = f"{PKG}/com.zdmgold.autoclickernega.lab.DebugControlReceiver"
os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(OUT, "results.txt"), "w", encoding="utf-8")
SHOTS = 0


def log(message):
    print(message, flush=True)
    LOG.write(message + "\n")
    LOG.flush()


def adb(*args, timeout=180):
    result = subprocess.run(["adb", *args], capture_output=True, text=True, errors="replace", timeout=timeout)
    return result.stdout + result.stderr


def shot(name):
    global SHOTS
    SHOTS += 1
    path = os.path.join(OUT, f"{SHOTS:02d}_{name}.png")
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    with open(path, "wb") as handle:
        handle.write(data)
    return path


def dump():
    for flags in (["--windows"], []):
        out = adb("shell", "uiautomator", "dump", *flags, "/sdcard/ui.xml")
        if "dumped" in out.lower():
            break
    raw = adb("shell", "cat", "/sdcard/ui.xml")
    try:
        root = ET.fromstring(raw[raw.index("<"):])
    except (ValueError, ET.ParseError):
        return []
    nodes = []
    for node in root.iter("node"):
        numbers = re.findall(r"\d+", node.get("bounds", ""))
        if len(numbers) != 4:
            continue
        left, top, right, bottom = map(int, numbers)
        nodes.append(
            {
                "text": node.get("text", ""),
                "desc": node.get("content-desc", ""),
                "cx": (left + right) // 2,
                "cy": (top + bottom) // 2,
                "box": (left, top, right, bottom),
            }
        )
    return nodes


def matches(node, label, contains):
    for value in (node["text"], node["desc"]):
        if value and ((label.lower() in value.lower()) if contains else (value == label)):
            return True
    return False


def dismiss_not_responding(nodes):
    """An emulator that is slow to boot can show a system "isn't responding" dialog. Press Wait, and carry on."""
    if not any("isn't responding" in (n["text"] or "") for n in nodes):
        return False
    for node in nodes:
        if (node["text"] or "") == "Wait":
            adb("shell", "input", "tap", str(node["cx"]), str(node["cy"]))
            log("dismissed a system not-responding dialog")
            time.sleep(2)
            return True
    return False


def find(label, contains=False, nodes=None, last=False):
    found = None
    if nodes is None:
        nodes = dump()
        if dismiss_not_responding(nodes):
            nodes = dump()
    for node in nodes:
        if matches(node, label, contains):
            if not last:
                return node
            found = node
    return found


def wait_for(label, timeout=40, contains=False):
    end = time.time() + timeout
    while time.time() < end:
        node = find(label, contains)
        if node:
            return node
        time.sleep(1.5)
    return None


def scroll_down():
    adb("shell", "input", "swipe", "540", "1900", "540", "700", "400")
    time.sleep(1)


def scroll_up():
    adb("shell", "input", "swipe", "540", "700", "540", "1900", "400")
    time.sleep(1)


def tap(label, timeout=30, contains=False, scroll=False, last=False):
    end = time.time() + timeout
    scrolled = 0
    while time.time() < end:
        node = find(label, contains, last=last)
        if node:
            adb("shell", "input", "tap", str(node["cx"]), str(node["cy"]))
            return True
        if scroll and scrolled < 4:
            scroll_down()
            scrolled += 1
        else:
            time.sleep(1.5)
    return False


def step(name, action):
    try:
        outcome = action()
        log(f"{'PASS' if outcome else 'FAIL'}  {name}")
        if not outcome:
            texts = [n["text"] or n["desc"] for n in dump() if n["text"] or n["desc"]]
            log("   on screen: " + " | ".join(texts)[:600])
        return bool(outcome)
    except Exception as error:  # noqa: BLE001 - the harness must keep going
        log(f"ERROR {name}: {error!r}")
        return False


def lab_report():
    for node in dump():
        if node["text"].startswith("Nega Detection lab report"):
            return node["text"]
    return None


def lab_message(text, timeout):
    return wait_for(text, timeout=timeout, contains=True)


def to_top():
    for _ in range(4):
        scroll_up()


def bcast(action, *extras):
    adb("shell", "am", "broadcast", "-n", RECEIVER, "-a", action, *extras)


def lab_lines():
    return adb("logcat", "-d", "-s", "NegaLab:I")


def wait_log(text, timeout, already=0):
    end = time.time() + timeout
    while time.time() < end:
        if lab_lines().count(text) > already:
            return True
        time.sleep(3)
    return False


def lab_command(label, action, done, timeout, *extras):
    """Sends a lab command and waits until logcat says it finished. No screen reader is used here."""
    before = lab_lines()
    already = before.count(done)
    bcast(action, *extras)
    finished = wait_log(done, timeout, already)
    log(f"{'PASS' if finished else 'FAIL'}  {label}")
    after = lab_lines()
    new = after[len(before):] if after.startswith(before) else after
    log("\n".join(line.split("NegaLab:")[-1].strip() for line in new.splitlines() if "NegaLab" in line))
    adb("logcat", "-d", "-b", "crash")
    return finished


def dump_scripts():
    """Every stored script as parsed JSON, read back out of the app's own storage."""
    bcast("nega.DUMP")
    time.sleep(3)
    raw = adb("shell", "run-as", PKG, "cat", "files/dump.json")
    try:
        return json.loads(raw)
    except ValueError:
        log("dump unreadable: " + raw[:300])
        return []


def verify(name, ok, detail=""):
    log(f"{'PASS' if ok else 'FAIL'}  verify {name}")
    if not ok:
        log("   " + str(detail)[:700])


def pick(scripts, mode, name):
    return [s for s in scripts if s.get("mode") == mode and s.get("name") == name]


def checks_simple(script):
    steps = script.get("steps", [])
    out = [
        ("simple schema and screen", script.get("schema") == 1 and script.get("screen", {}).get("w", 0) > 0, script.get("screen")),
        ("simple step types", [s.get("type") for s in steps] == ["tap", "wait"], steps),
    ]
    if len(steps) == 2:
        out.append(("simple tap has coordinates", isinstance(steps[0].get("x"), int) and isinstance(steps[0].get("y"), int), steps[0]))
        out.append(("simple wait is one second", steps[1].get("ms") == 1000, steps[1]))
    return out


def checks_smart(script):
    events = script.get("events", [])
    out = [("smart has one event", len(events) == 1, events)]
    if len(events) == 1:
        when = events[0].get("when", {})
        out.append(("smart conditions are two timers", [i.get("type") for i in when.get("items", [])] == ["timer", "timer"], when))
        out.append(("smart conditions combine with AND", when.get("op") == "AND", when))
        out.append(("smart action is stop", [a.get("type") for a in events[0].get("do", [])] == ["stop"], events[0].get("do")))
    return out


def checks_pasted(script):
    steps = script.get("steps", [])
    ok = len(steps) == 1 and steps[0].get("type") == "tap" and steps[0].get("x") == 10 and steps[0].get("y") == 20
    return [("pasted tap is at 10, 20", ok, steps)]


def checks_wizard_text(script):
    events = script.get("events", [])
    items = events[0].get("when", {}).get("items", []) if events else []
    actions = events[0].get("do", []) if events else []
    return [
        ("wizard condition is the typed text", len(items) == 1 and items[0].get("type") == "text" and items[0].get("text") == "Collect", items),
        ("wizard text language is set", bool(items) and bool(items[0].get("lang")), items),
        ("wizard action taps the match", len(actions) == 1 and actions[0].get("type") == "tap" and actions[0].get("at") == "match", actions),
    ]


SCRIPT_CHECKS = {
    "simple": ("simple", "My script", checks_simple),
    "smart": ("smart", "My script", checks_smart),
    "pasted": ("simple", "Pasted", checks_pasted),
    "wizard": ("smart", "Tap when text appears", checks_wizard_text),
}


def verify_script(key):
    mode, name, checks = SCRIPT_CHECKS[key]
    found = pick(dump_scripts(), mode, name)
    verify(f"{key} script stored once", len(found) == 1, f"{len(found)} found")
    if len(found) == 1:
        for label, ok, detail in checks(found[0]):
            verify(label, ok, detail)


def verify_simple():
    verify_script("simple")


def verify_smart():
    verify_script("smart")


def verify_pasted():
    verify_script("pasted")


def verify_wizard_text():
    verify_script("wizard")


GOOD_SIMPLE = {"schema": 1, "mode": "simple", "name": "My script", "screen": {"w": 1080, "h": 2400, "density": 420},
               "steps": [{"type": "tap", "x": 1, "y": 2}, {"type": "wait", "ms": 1000}]}
GOOD_SMART = {"schema": 1, "mode": "smart", "name": "My script", "events": [
    {"when": {"op": "AND", "items": [{"type": "timer"}, {"type": "timer"}]}, "do": [{"type": "stop"}]}]}
GOOD_PASTED = {"steps": [{"type": "tap", "x": 10, "y": 20}]}
GOOD_WIZARD = {"events": [{"when": {"items": [{"type": "text", "text": "Collect", "lang": "en"}]},
                           "do": [{"type": "tap", "at": "match"}]}]}


def mutated(good, path, value):
    copy = json.loads(json.dumps(good))
    target = copy
    for key in path[:-1]:
        target = target[key]
    target[path[-1]] = value
    return copy


def controls():
    """The checks must pass on correct data and catch each wrong value, or they prove nothing."""
    cases = [
        ("simple", checks_simple, GOOD_SIMPLE, [
            ("a wrong wait", ["steps", 1, "ms"], 999), ("a wrong step type", ["steps", 0, "type"], "swipe"),
            ("coordinates as text", ["steps", 0, "x"], "1"), ("a wrong schema", ["schema"], 2)]),
        ("smart", checks_smart, GOOD_SMART, [
            ("a wrong condition type", ["events", 0, "when", "items", 1, "type"], "image"),
            ("a wrong operator", ["events", 0, "when", "op"], "OR"), ("a wrong action", ["events", 0, "do", 0, "type"], "tap")]),
        ("pasted", checks_pasted, GOOD_PASTED, [("a wrong x", ["steps", 0, "x"], 11), ("a wrong y", ["steps", 0, "y"], 21)]),
        ("wizard", checks_wizard_text, GOOD_WIZARD, [
            ("wrong typed text", ["events", 0, "when", "items", 0, "text"], "Collec"),
            ("a missing language", ["events", 0, "when", "items", 0, "lang"], ""),
            ("an action not at the match", ["events", 0, "do", 0, "at"], "point")]),
    ]
    for name, checks, good, wrongs in cases:
        verify(f"control: correct {name} data passes every check", all(ok for _, ok, _ in checks(good)), checks(good))
        for label, path, value in wrongs:
            caught = not all(ok for _, ok, _ in checks(mutated(good, path, value)))
            verify(f"control: {name} check catches {label}", caught, "the check accepted wrong data")


FIXTURE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "contract", "fixtures", "valid", "smart_all_conditions.json")


def strip_name(script):
    """A script without its name, so what the editor left alone can be compared exactly."""
    return {key: value for key, value in script.items() if key not in ("name", "updatedAt")}


def checks_fixture(script, original):
    events = script.get("events", [])
    wanted = original["events"]
    out = [("fixture events keep their ids and order", [e.get("id") for e in events] == [e["id"] for e in wanted], events)]
    for event, want in zip(events, wanted):
        tag = want["id"]
        out.append((f"fixture {tag} conditions", [i.get("type") for i in event["when"]["items"]] == [i["type"] for i in want["when"]["items"]], event["when"]))
        out.append((f"fixture {tag} operator", event["when"].get("op") == want["when"]["op"], event["when"]))
        out.append((f"fixture {tag} actions", [a.get("type") for a in event["do"]] == [a["type"] for a in want["do"]], event["do"]))
        out.append((f"fixture {tag} priority and cooldown", event.get("priority") == want.get("priority") and event.get("cooldownMs") == want.get("cooldownMs"), event))
    out.append(("fixture counters survive", [c.get("id") for c in script.get("counters", [])] == [c["id"] for c in original["counters"]], script.get("counters")))
    out.append(("fixture template reference survives", list(script.get("templates", {})) == list(original["templates"]), script.get("templates")))
    return out


def fixture_edit_test():
    """Imports a script with every condition and action kind, edits it in the editor, and reads it back."""
    original = json.load(open(FIXTURE))
    payload = base64.b64encode(json.dumps(original).encode()).decode()
    bcast("nega.IMPORT", "--es", "b64", payload)
    time.sleep(4)
    imported = [line for line in lab_lines().splitlines() if "import: ok" in line or "import: failed" in line]
    verify("fixture imported", any("import: ok" in line for line in imported), imported[-1:] or "no import line")
    before = pick(dump_scripts(), "smart", original["name"])
    verify("fixture stored once", len(before) == 1, f"{len(before)} found")
    if len(before) != 1:
        return
    for label, ok, detail in checks_fixture(before[0], original):
        verify(label, ok, detail)

    adb("shell", "am", "start", "-n", MAIN)
    step("fixture row on home", lambda: wait_for(original["name"]))
    step("open fixture script", lambda: tap(original["name"]))
    step("fixture editor shows", lambda: wait_for("Name"))
    shot("fixture_editor")
    step("focus name field", lambda: tap(original["name"], last=True))
    time.sleep(1)
    shot("fixture_focused")
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    time.sleep(0.5)
    adb("shell", "input", "keyevent", *(["KEYCODE_DEL"] * len(original["name"])))
    time.sleep(1)
    shot("fixture_cleared")
    adb("shell", "input", "text", "Edited%sfixture")
    time.sleep(1)
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1)
    shot("fixture_renamed")
    step("move second event up", lambda: tap("Move up", scroll=True, last=True))
    shot("fixture_after_edit")
    step("fixture save", lambda: tap("Save", scroll=True))
    step("fixture saved banner", lambda: wait_for("Saved"))

    after_all = dump_scripts()
    after = pick(after_all, "smart", "Edited fixture")
    verify("edited script stored once under the new name", len(after) == 1, f"{len(after)} found")
    verify("old name is gone, so it was updated not copied", not pick(after_all, "smart", original["name"]), original["name"])
    if len(after) != 1:
        return
    by_id_before = {e["id"]: e for e in before[0]["events"]}
    by_id_after = {e["id"]: e for e in after[0]["events"]}
    verify("same events after the edit", set(by_id_before) == set(by_id_after), list(by_id_after))
    for event_id, event in by_id_after.items():
        same = event.get("when") == by_id_before[event_id].get("when") and event.get("do") == by_id_before[event_id].get("do")
        verify(f"event {event_id} conditions and actions unchanged by the edit", same, event)
    verify("counters unchanged by the edit", after[0].get("counters") == before[0].get("counters"), after[0].get("counters"))
    verify("templates unchanged by the edit", after[0].get("templates") == before[0].get("templates"), after[0].get("templates"))
    verify("run settings unchanged by the edit", after[0].get("run") == before[0].get("run"), after[0].get("run"))
    order = [e["id"] for e in sorted(after[0]["events"], key=lambda e: e.get("priority", 0))]
    verify("second event now has the higher priority", order == ["e2", "e1"], order)

    step("back from edited fixture", lambda: tap("Back"))
    step("edited fixture on home", lambda: wait_for("Edited fixture"))
    step("reopen edited fixture", lambda: tap("Edited fixture"))
    step("delete script", lambda: tap("Delete", scroll=True))
    step("delete confirm", lambda: wait_for("Delete this script?"))
    step("confirm delete", lambda: tap("Delete", last=True))
    step("undo offered", lambda: wait_for("Undo"))
    verify("deleted script is gone from storage", not pick(dump_scripts(), "smart", "Edited fixture"), "still stored")
    shot("undo_before")
    step("undo delete", lambda: tap("Undo"))
    shot("undo_after")
    # Record how long the restore takes to show in storage: late is a test timing fault, never is a lost script.
    started = time.time()
    restored = pick(dump_scripts(), "smart", "Edited fixture")
    while not restored and time.time() - started < 20:
        time.sleep(2)
        restored = pick(dump_scripts(), "smart", "Edited fixture")
    log(f"undo: {len(restored)} in storage after {time.time() - started:.1f} s")
    verify("undo restores the script", len(restored) == 1, f"{len(restored)} found")
    if len(restored) == 1:
        verify("undo restores it unchanged", strip_name(restored[0]).get("events") == strip_name(after[0]).get("events"), "events differ")


def resumed():
    for line in adb("shell", "dumpsys", "activity", "activities").splitlines():
        if "topResumedActivity" in line or "mResumedActivity" in line:
            return line.strip()
    return ""


def engine_state():
    bcast("nega.STATE")
    time.sleep(2)
    lines = [line for line in lab_lines().splitlines() if "NegaLab" in line and " state: " in line]
    return lines[-1].split(" state: ")[-1].strip() if lines else ""


def enable_service():
    adb("shell", "settings", "put", "secure", "enabled_accessibility_services", SERVICE)
    adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
    time.sleep(10)


def last_log(prefix):
    lines = [line.split("NegaLab:")[-1].strip() for line in lab_lines().splitlines() if f" {prefix}" in line]
    return lines[-1] if lines else ""


# Home in its settled layout with the service on: the status card is one short line, so rows sit higher than
# they do in a screen reading, which sees the taller "not running" card because reading suspends the service.
HOME_QUICK_Y = 1020
HOME_NEW_SCRIPT_Y = 705


def wait_service(timeout=60):
    """True once the service answers. Reading the screen suspends it for a few seconds, so this waits it out."""
    end = time.time() + timeout
    while time.time() < end:
        bcast("nega.PANEL")
        time.sleep(3)
        if "Success" in last_log("panel:") and "Failure" not in last_log("panel:"):
            bcast("nega.PANEL_HIDE")
            time.sleep(2)
            return True
        time.sleep(3)
    return False


def home_tap(y, tag):
    """Taps a Home row by position, once the service is back and the layout has settled. No screen reading."""
    adb("shell", "am", "start", "-n", MAIN)
    time.sleep(2)
    ready = wait_service()
    time.sleep(3)
    shot(tag)
    adb("shell", "input", "tap", "540", str(y))
    time.sleep(2)
    return ready


def tap_when_bound(label, **kwargs):
    """Finds a button with a screen reading, waits for the service to return, then taps its position."""
    node = None
    end = time.time() + 30
    while time.time() < end and not node:
        node = find(label, **kwargs)
        if not node:
            time.sleep(1.5)
    if not node:
        return False
    if not wait_service():
        return False
    adb("shell", "input", "tap", str(node["cx"]), str(node["cy"]))
    return True


def tap_capture(tag):
    """Taps the floating Capture button, found by its colour in the lower part of the screen."""
    button = find_colour((0x12, 0xC7, 0x9C), top=1700)
    verify(f"{tag}: the floating Capture button is up", button is not None, button)
    shot(f"{tag}_capture_button")
    if button:
        adb("shell", "input", "tap", str(button[0]), str(button[1]))
        time.sleep(3)


def drag_crop(box, tag):
    # Leave with the Home key, as a person would, and take longer than any old countdown before capturing.
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(10)
    tap_capture(tag)
    shot(f"{tag}_crop_overlay")
    adb("shell", "input", "swipe", *[str(v) for v in box], "600")
    time.sleep(1)
    adb("shell", "input", "tap", "943", "2200")
    time.sleep(3)
    shot(f"{tag}_crop_confirmed")


def open_wizard():
    home_tap(HOME_QUICK_Y, "home_before_wizard")
    return wait_for("What should it do?", timeout=15)


def find_colour(rgb, tolerance=24, top=0):
    """The middle of every pixel close to a colour, from a raw screenshot. None when there are too few to be an icon."""
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=60).stdout
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    start = len(raw) - width * height * 4
    hits = []
    for y in range(top, height, 2):
        for x in range(0, width, 2):
            at = start + (y * width + x) * 4
            if all(abs(raw[at + i] - rgb[i]) <= tolerance for i in range(3)):
                hits.append((x, y))
    if len(hits) < 20:
        return None
    xs, ys = [h[0] for h in hits], [h[1] for h in hits]
    return ((min(xs) + max(xs)) // 2, (min(ys) + max(ys)) // 2, max(xs) - min(xs), max(ys) - min(ys))


def panel_image_test():
    """The panel's 'Add image target' button: the picture must end up as a stored script, with no app screen open."""
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(5)
    verify("service connected for the panel", wait_service(), last_log("panel:"))
    before = pick(dump_scripts(), "smart", "Image target")
    verify("no panel picture script yet", not before, before)
    bcast("nega.PANEL")
    time.sleep(3)
    shot("panel_before_image")
    button = find_colour((0x9B, 0x45, 0xD6))
    verify("image button found on the panel", button is not None and button[2] < 120 and button[3] < 120, button)
    if not button:
        return
    adb("shell", "input", "tap", str(button[0]), str(button[1]))
    time.sleep(4)
    shot("panel_image_crop_overlay")
    adb("shell", "input", "swipe", "150", "820", "950", "950", "600")
    time.sleep(1)
    adb("shell", "input", "tap", "943", "2200")
    time.sleep(2)
    shot("panel_image_saved_message")
    time.sleep(3)
    found = pick(dump_scripts(), "smart", "Image target")
    verify("panel picture stored as one script", len(found) == 1, f"{len(found)} found")
    if found:
        events = found[0].get("events", [])
        items = events[0].get("when", {}).get("items", []) if events else []
        refs = found[0].get("templates", {})
        verify("panel script condition is its picture", len(items) == 1 and items[0].get("template") in refs, items)
        actions = events[0].get("do", []) if events else []
        verify("panel script taps the match", len(actions) == 1 and actions[0].get("at") == "match", actions)
        size = [(r.get("w"), r.get("h")) for r in refs.values()]
        verify("panel picture has the dragged size", len(size) == 1 and abs(size[0][0] - 800) <= 8 and abs(size[0][1] - 130) <= 8, size)
    bcast("nega.PANEL_HIDE")


def screen_pixel(x, y):
    """The colour of one pixel of the screen as #RRGGBB, from a raw screenshot."""
    raw = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=60).stdout
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    at = len(raw) - width * height * 4 + (y * width + x) * 4
    return "#%02X%02X%02X" % (raw[at], raw[at + 1], raw[at + 2])


def open_from_home(name, inside, tries=4):
    """Opens a script from Home. Reading the screen suspends the service, which makes the status card taller and
    shifts every row, so the reading is corrected by how far the Quick scenario row is from its settled place."""
    for _ in range(tries):
        adb("shell", "am", "start", "-n", MAIN)
        time.sleep(2)
        for _ in range(4):
            scroll_up()
        nodes = dump()
        row, anchor = find(name, nodes=nodes), find("Quick scenario", nodes=nodes)
        if not row or not anchor:
            go_home()
            continue
        y = row["cy"] - (anchor["cy"] - HOME_QUICK_Y)
        home_tap(y, "pick_home")
        if wait_for(inside, timeout=8):
            return True
        go_home()
    return False


def screen_pick_test():
    """'Pick from screen' and 'Draw the area on screen' in the condition forms, read back from storage."""
    script = {
        "schema": 1, "name": "Pick me", "mode": "smart", "screen": {"w": 1080, "h": 2400, "density": 420},
        "run": {"globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0}, "templates": {}, "counters": [],
        "events": [{"id": "e1", "name": "Pick event", "priority": 1, "cooldownMs": 500,
                    "when": {"op": "AND", "items": [
                        {"type": "color", "x": 10, "y": 10, "rgb": "#000000", "tolerance": 20},
                        {"type": "text", "text": "Network", "kind": "contains", "lang": "en"}]},
                    "do": [{"type": "stop"}]}],
    }
    answer = import_bytes(json.dumps(script).encode())
    verify("pick: script imported", answer.startswith("ok"), answer)
    step("pick: open script", lambda: open_from_home("Pick me", "Pick event"))
    step("pick: open event", lambda: tap("Pick event", scroll=True))
    step("pick: open colour condition", lambda: tap("Colour #000000", scroll=True))
    step("pick: tap pick from screen", lambda: tap_when_bound("Pick from screen"))
    drag_crop((300, 800, 700, 1000), "pick_colour")
    expected = screen_pixel(500, 900)
    adb("shell", "am", "start", "-n", MAIN)
    time.sleep(3)
    shot("pick_colour_form")
    # The typed fields themselves, not only what is stored: they once kept their old values after a pick.
    fields = dump()
    for value in ("500", "900", expected[1:]):
        verify(f"pick: the form shows {value}", find(value, nodes=fields) is not None, value)
    step("pick: colour done", lambda: tap("Done", scroll=True, last=True))
    step("pick: open text condition", lambda: tap('Text "Network"', scroll=True))
    step("pick: tap draw area", lambda: tap_when_bound("Draw the area on screen"))
    drag_crop((200, 600, 800, 1100), "pick_area")
    adb("shell", "am", "start", "-n", MAIN)
    time.sleep(3)
    shot("pick_area_form")
    step("pick: area done", lambda: tap("Done", scroll=True, last=True))
    step("pick: event done", lambda: tap("Done", scroll=True, last=True))
    step("pick: save", lambda: tap("Save", scroll=True, last=True))
    step("pick: saved", lambda: wait_for("Saved"))
    found = pick(dump_scripts(), "smart", "Pick me")
    verify("pick: stored once", len(found) == 1, len(found))
    if found:
        items = found[0]["events"][0]["when"]["items"]
        colour, text = items[0], items[1]
        verify("pick: colour point is the middle of the box", abs(colour.get("x", 0) - 500) <= 6 and abs(colour.get("y", 0) - 900) <= 6, colour)
        verify("pick: colour is the pixel that was there", str(colour.get("rgb", "")).upper() == expected and expected != "#000000", (colour.get("rgb"), expected))
        region = text.get("region") or []
        verify("pick: text area is the dragged box", len(region) == 4 and all(abs(a - b) <= 6 for a, b in zip(region, [200, 600, 800, 1100])), region)


def record_lab_test():
    """Gate T6's tool: record twenty gestures on its pad, replay them, and read its verdict."""
    adb("shell", "am", "start", "-n", f"{PKG}/com.zdmgold.autoclickernega.lab.RecordLabActivity")
    time.sleep(3)
    step("record lab: start", lambda: tap_when_bound("Start recording"))
    time.sleep(3)
    shot("recordlab_recording")
    # Sixteen taps and four swipes, clear of the panel and the screen edges, and far enough apart to pass through.
    for n in range(20):
        x, y = 150 + (n % 4) * 180, 900 + (n // 4) * 180
        if n % 5 == 4:
            adb("shell", "input", "swipe", str(x), str(y), str(x + 60), str(y + 240), "400")
        else:
            adb("shell", "input", "tap", str(x), str(y))
        time.sleep(1.5)
    bcast("nega.RECORD_STOP")
    time.sleep(3)
    shot("recordlab_recorded")
    step("record lab: replay", lambda: tap_when_bound("Replay and compare"))
    end = time.time() + 120
    while time.time() < end and not last_log("recordlab:"):
        time.sleep(5)
    result = last_log("recordlab:")
    log(result)
    shot("recordlab_report")
    verify("record lab: twenty recorded", "gestures recorded: 20" in result, result)
    verify("record lab: all reached the page while recording", "while recording: 20" in result, result)
    verify("record lab: all reached the page on replay", "on replay: 20" in result, result)
    # Positions and timing are the measurement itself. The emulator's verdict is logged, and the phone's is the gate.
    verify("record lab: a verdict was given", "T6: " in result, result)
    position = re.search(r"position error: (\d+) px", result)
    verify("record lab: positions within 12 px", bool(position) and int(position.group(1)) <= 12, result)


def service_tests():
    """Everything that needs the accessibility service on: the wizard's two capture scenarios, Run now, a real
    detect-and-tap run, and Record mode into the editor. Home is tapped by position and the service is confirmed
    bound before every step that needs it, because reading the screen suspends the service."""
    enable_service()
    verify("service connected", wait_service(), last_log("panel:"))

    # Tap every N milliseconds: 750 ms, on the middle of a box dragged over Settings.
    step("open the wizard", open_wizard)
    step("choose every", lambda: tap("Tap every N milliseconds"))
    step("every step shows", lambda: wait_for("Milliseconds between taps"))
    step("focus interval", lambda: tap("1000", last=True))
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    adb("shell", "input", "keyevent", *(["KEYCODE_DEL"] * 4))
    adb("shell", "input", "text", "750")
    time.sleep(1)
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1)
    step("start every capture", lambda: tap_when_bound("Start"))
    drag_crop((300, 800, 700, 1000), "every")
    adb("shell", "am", "start", "-n", MAIN)
    step("every scenario saved", lambda: wait_for("Scenario saved"))
    found = pick(dump_scripts(), "simple", "Tap repeatedly")
    verify("every scenario stored once", len(found) == 1, f"{len(found)} found")
    if found:
        steps = found[0].get("steps", [])
        ok = len(steps) == 1 and steps[0].get("type") == "tap"
        verify("every scenario is one tap", ok, steps)
        if ok:
            verify("every tap is in the middle of the box", abs(steps[0].get("x", 0) - 500) <= 6 and abs(steps[0].get("y", 0) - 900) <= 6, steps[0])
            verify("every interval is the typed 750 ms", steps[0].get("intervalMs") == 750, steps[0])
        verify("every scenario repeats until stopped", found[0].get("run", {}).get("loops") == 0, found[0].get("run"))
    step("run every scenario", lambda: tap_when_bound("Run now"))
    time.sleep(8)
    state = engine_state()
    verify("run now starts the run", "Running" in state or "Countdown" in state, state)
    bcast("nega.STOP")
    time.sleep(3)
    state = engine_state()
    verify("stop ends the run", "Idle" in state, state)
    step("every done", lambda: tap("Done"))

    # Tap when this appears: crop the Network & internet row (clear of the screen edge, where a drag is a Back gesture), then run against a fresh Settings screen.
    step("open the wizard again", open_wizard)
    step("choose image", lambda: tap("Tap when this appears"))
    step("image step shows", lambda: wait_for("Start"))
    step("start image capture", lambda: tap_when_bound("Start"))
    drag_crop((150, 820, 950, 950), "image")
    adb("shell", "am", "start", "-n", MAIN)
    step("image scenario saved", lambda: wait_for("Scenario saved"))
    found = pick(dump_scripts(), "smart", "Tap when image appears")
    verify("image scenario stored once", len(found) == 1, f"{len(found)} found")
    if found:
        events = found[0].get("events", [])
        items = events[0].get("when", {}).get("items", []) if events else []
        verify("image condition refers to a template", len(items) == 1 and items[0].get("type") == "image" and items[0].get("template") in found[0].get("templates", {}), items)
        actions = events[0].get("do", []) if events else []
        verify("image action taps the match", len(actions) == 1 and actions[0].get("type") == "tap" and actions[0].get("at") == "match", actions)
        files = adb("shell", "run-as", PKG, "find", "files/templates", "-name", "*.png", "-size", "+1k").split()
        verify("template picture is stored", len(files) >= 1, files)
        if files:
            head = adb("shell", "run-as", PKG, "head", "-c", "8", files[0])
            verify("template picture is a real PNG", "PNG" in head, repr(head))
    step("run image scenario", lambda: tap_when_bound("Run now"))
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(3)
    before = resumed()
    shot("image_run_settings_home")
    time.sleep(20)
    after = resumed()
    shot("image_run_after")
    log(f"resumed before: {before}")
    log(f"resumed after: {after}")
    verify("the run detected the image and tapped it", before != after and "com.android.settings" in after, f"{before} -> {after}")
    bcast("nega.STOP")
    time.sleep(2)
    adb("shell", "am", "start", "-n", MAIN)
    step("image done", lambda: tap("Done"))

    # Record mode into the editor.
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(5)
    verify("service connected for recording", wait_service(), last_log("panel:"))
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(5)
    bcast("nega.RECORD_START")
    time.sleep(3)
    verify("recording started", "Success" in last_log("record start:"), last_log("record start:"))
    adb("shell", "input", "tap", "540", "884")
    time.sleep(4)
    adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
    time.sleep(4)
    bcast("nega.RECORD_STOP")
    time.sleep(3)
    verify("recording stopped with two steps", "Success(value=2)" in last_log("record stop:"), last_log("record stop:"))
    bcast("nega.PANEL_HIDE")
    time.sleep(2)
    home_tap(HOME_NEW_SCRIPT_Y, "home_with_recorded_draft")
    step("recorded editor shows", lambda: wait_for("Name"))
    shot("record_editor")
    step("save recorded script", lambda: tap("Save", scroll=True))
    step("recorded script saved", lambda: wait_for("Saved"))
    found = pick(dump_scripts(), "simple", "New script")
    verify("recorded script stored once", len(found) == 1, f"{len(found)} found")
    if found:
        steps = found[0].get("steps", [])
        verify("recorded steps are a tap then a swipe", [s.get("type") for s in steps] == ["tap", "swipe"], steps)
        if len(steps) == 2:
            verify("recorded tap coordinates", steps[0].get("x") == 540 and steps[0].get("y") == 884, steps[0])
            verify("recorded swipe path", steps[1].get("from") == [540, 1700] and steps[1].get("to") == [540, 700], steps[1])

    panel_image_test()
    screen_pick_test()
    record_lab_test()


SINK = f"{PKG}/com.zdmgold.autoclickernega.sink.TapSinkActivity"


def start_sink(secure=False):
    """Opens the tap-counting page fresh, so its counts start at zero."""
    adb("shell", "am", "start", "-n", SINK, "--activity-clear-task", "--ez", "secure", "true" if secure else "false")
    time.sleep(3)


def sink():
    raw = adb("shell", "run-as", PKG, "cat", "files/taps.json")
    try:
        return json.loads(raw)
    except ValueError:
        return {"downs": [], "ups": 0, "moves": 0}


def taps():
    return sink()["downs"]


def run_json(name, steps, loops=1, timer=0, delay=0):
    return json.dumps({"schema": 1, "name": name, "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
                       "run": {"loops": loops, "globalTimerMs": timer, "startDelayMs": delay, "countdownSec": 0},
                       "steps": steps}, separators=(",", ":"))


def tap_step(x, y, interval):
    return {"type": "tap", "x": x, "y": y, "holdMs": 40, "intervalMs": interval}


def event_lines():
    return [line.split("NegaLab:")[-1].strip() for line in lab_lines().splitlines() if "NegaLab" in line and " event: " in line]


def start_run(js):
    """Starts a run and returns how many engine events had been logged, and when the broadcast went out."""
    mark = len(event_lines())
    started = time.time()
    bcast("nega.RUN", "--es", "json", "'" + js + "'")
    time.sleep(2)
    return mark, started


def stat(values):
    ordered = sorted(values)
    return {"n": len(ordered), "min": ordered[0], "median": ordered[len(ordered) // 2],
            "p95": ordered[min(len(ordered) - 1, int(len(ordered) * 0.95))], "max": ordered[-1]}


def stopped_with(mark, reason):
    return any("Stopped" in line and f"reason={reason}" in line for line in event_lines()[mark:])


def run_tests():
    """How runs behave on the real service, measured by a page that counts every tap it receives."""
    enable_service()
    verify("service connected", wait_service(), last_log("panel:"))

    # A. Rate: 20 taps, 250 ms apart.
    start_sink()
    mark, _ = start_run(run_json("rate", [tap_step(540, 1200, 250)], loops=20))
    time.sleep(8)
    downs = taps()
    verify("rate: exactly 20 taps arrive", len(downs) == 20, len(downs))
    if len(downs) >= 2:
        gaps = [b[0] - a[0] for a, b in zip(downs, downs[1:])]
        info = stat(gaps)
        log(f"rate: gaps ms {info}")
        verify("rate: median gap is 250 ms within 15", abs(info["median"] - 250) <= 15, info)
        span = downs[-1][0] - downs[0][0]
        # Start-to-start timing: a tap that runs late is followed by one on time, so one gap can be short. What must
        # not happen is drift (the total drifting from 19 x 250 ms) or a burst (several quick taps in a row).
        verify("rate: no drift, 19 gaps add up to 4750 ms within 150", abs(span - 4750) <= 150, span)
        verify("rate: no burst (no gap under 125 ms)", info["min"] >= 125, info)
        verify("rate: no two short gaps in a row", not any(a < 200 and b < 200 for a, b in zip(gaps, gaps[1:])), gaps)
        verify("rate: slowest gap under 400 ms", info["max"] < 400, info)
    verify("rate: every tap is at the point asked", all(abs(t[1] - 540) <= 2 and abs(t[2] - 1200) <= 2 for t in downs), downs[:3])
    verify("rate: the run ended itself as Done", stopped_with(mark, "Done"), event_lines()[mark:])
    verify("rate: the engine is idle after", "Idle" in engine_state(), engine_state())

    # B. Loops: two different taps, three loops, in order.
    start_sink()
    mark, _ = start_run(run_json("loops", [tap_step(200, 400, 200), tap_step(880, 400, 200)], loops=3))
    time.sleep(6)
    downs = taps()
    verify("loops: six taps arrive", len(downs) == 6, len(downs))
    verify("loops: taps alternate in order", [t[1] for t in downs] == [200, 880] * 3, [t[1] for t in downs])
    verify("loops: the run ended itself as Done", stopped_with(mark, "Done"), event_lines()[mark:])

    # C. Global timer: runs forever except for a 3 second limit.
    start_sink()
    mark, _ = start_run(run_json("timer", [tap_step(540, 1200, 200)], loops=0, timer=3000))
    time.sleep(7)
    downs = taps()
    span = downs[-1][0] - downs[0][0] if len(downs) > 1 else 0
    verify("timer: between 10 and 17 taps before the limit", 10 <= len(downs) <= 17, len(downs))
    verify("timer: taps spread over no more than 3.4 s", span <= 3400, span)
    verify("timer: the run ended as Timer", stopped_with(mark, "Timer"), event_lines()[mark:])
    count_after = len(taps())
    time.sleep(3)
    verify("timer: no taps after the limit", len(taps()) == count_after, (count_after, len(taps())))

    # D. Pause and resume.
    start_sink()
    mark, _ = start_run(run_json("pause", [tap_step(540, 1200, 200)], loops=0))
    time.sleep(3)
    verify("pause: taps arrive while running", len(taps()) >= 8, len(taps()))
    bcast("nega.PAUSE")
    time.sleep(1.5)
    before = len(taps())
    state = engine_state()
    time.sleep(3)
    verify("pause: state is Paused", "Paused" in state, state)
    verify("pause: no taps while paused", len(taps()) - before <= 1, (before, len(taps())))
    bcast("nega.RESUME")
    time.sleep(3)
    verify("pause: taps arrive again after resume", len(taps()) - before >= 8, (before, len(taps())))
    bcast("nega.STOP")
    time.sleep(2)
    verify("pause: stop ends the run as User", stopped_with(mark, "User"), event_lines()[mark:])

    # E. Start in X: a 15 second wait, then a cancelled 60 second wait.
    start_sink()
    mark, started = start_run(run_json("wait", [tap_step(540, 1200, 300)], loops=3, delay=15000))
    time.sleep(3)
    state = engine_state()
    verify("wait: state is Waiting", "Waiting" in state, state)
    verify("wait: no taps during the wait", len(taps()) == 0, len(taps()))
    first = None
    while time.time() - started < 40 and first is None:
        if taps():
            first = time.time() - started
        time.sleep(1)
    log(f"wait: first tap after {first} s")
    verify("wait: the first tap comes after about 15 s", first is not None and 14 <= first <= 22, first)
    time.sleep(3)
    start_sink()
    mark, _ = start_run(run_json("cancel", [tap_step(540, 1200, 300)], loops=3, delay=60000))
    time.sleep(2)
    verify("cancel: state is Waiting", "Waiting" in engine_state(), engine_state())
    bcast("nega.STOP")
    time.sleep(3)
    verify("cancel: state is Idle after cancelling", "Idle" in engine_state(), engine_state())
    time.sleep(5)
    verify("cancel: no tap ever arrives", len(taps()) == 0, len(taps()))
    log("cancel: events " + str(event_lines()[mark:]))
    verify("cancel: an end event was logged", any("Stopped" in line for line in event_lines()[mark:]), event_lines()[mark:])

    # F. Screen off stops the run.
    start_sink()
    mark, _ = start_run(run_json("screenoff", [tap_step(540, 1200, 200)], loops=0))
    time.sleep(3)
    verify("screen off: taps arrive first", len(taps()) >= 8, len(taps()))
    adb("shell", "input", "keyevent", "KEYCODE_SLEEP")
    time.sleep(4)
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    time.sleep(3)
    verify("screen off: the run ended as ScreenOff", stopped_with(mark, "ScreenOff"), event_lines()[mark:])
    verify("screen off: the engine is idle", "Idle" in engine_state(), engine_state())
    count_after = len(taps())
    time.sleep(3)
    verify("screen off: no taps after waking", len(taps()) == count_after, (count_after, len(taps())))

    # G. Losing the service, then getting it back.
    start_sink()
    mark, _ = start_run(run_json("loss", [tap_step(540, 1200, 200)], loops=0))
    time.sleep(3)
    verify("loss: taps arrive first", len(taps()) >= 8, len(taps()))
    adb("shell", "settings", "delete", "secure", "enabled_accessibility_services")
    adb("shell", "settings", "put", "secure", "accessibility_enabled", "0")
    time.sleep(6)
    count_after = len(taps())
    time.sleep(3)
    verify("loss: taps stop when the service is lost", len(taps()) - count_after <= 1, (count_after, len(taps())))
    state = engine_state()
    log(f"loss: state {state}; events {event_lines()[mark:]}")
    verify("loss: the engine reports it", "ServiceLost" in state or stopped_with(mark, "ServiceLost"), (state, event_lines()[mark:]))
    enable_service()
    verify("loss: the service comes back", wait_service(90), last_log("panel:"))
    start_sink()
    start_run(run_json("recover", [tap_step(540, 1200, 200)], loops=10))
    time.sleep(5)
    verify("loss: a new run works after recovery", len(taps()) == 10, len(taps()))

    # H. Colour condition on a real screen, a colour that is absent, and a screen that cannot be captured.
    def colour_script(rgb, negate=False):
        item = {"type": "color", "x": 540, "y": 1200, "rgb": rgb, "tolerance": 20}
        if negate:
            item["negate"] = True
        return json.dumps({"schema": 1, "name": "colour", "mode": "smart", "screen": {"w": 1080, "h": 2400, "density": 420},
                           "run": {"globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0}, "templates": {}, "counters": [],
                           "events": [{"id": "e1", "name": "colour", "priority": 1, "cooldownMs": 300,
                                       "when": {"op": "AND", "items": [item]},
                                       "do": [tap_step(540, 1200, 100)]}]}, separators=(",", ":"))

    start_sink()
    mark, _ = start_run(colour_script("#FF8800"))
    time.sleep(6)
    downs = taps()
    log(f"colour: {len(downs)} taps")
    verify("colour: the matching colour is found and tapped", len(downs) >= 5, len(downs))
    verify("colour: every tap is on the point", all(abs(t[1] - 540) <= 2 and abs(t[2] - 1200) <= 2 for t in downs), downs[:3])
    bcast("nega.STOP")
    time.sleep(2)

    start_sink()
    start_run(colour_script("#0000FF"))
    time.sleep(6)
    verify("colour: a colour that is not there is never tapped", len(taps()) == 0, len(taps()))
    bcast("nega.STOP")
    time.sleep(2)

    start_sink()
    start_run(colour_script("#0000FF", negate=True))
    time.sleep(6)
    verify("colour: a negated condition taps when the colour is absent", len(taps()) >= 5, len(taps()))
    bcast("nega.STOP")
    time.sleep(2)

    start_sink(secure=True)
    start_run(colour_script("#0000FF", negate=True))
    time.sleep(8)
    verify("secure screen: a NEGATED condition never taps blind", len(taps()) == 0, len(taps()))
    bcast("nega.STOP")
    time.sleep(2)

    start_sink(secure=True)
    mark, _ = start_run(colour_script("#FF8800"))
    time.sleep(8)
    log("secure: events " + str(event_lines()[mark:])[:400] + " state " + engine_state())
    verify("secure screen: no tap is ever made", len(taps()) == 0, len(taps()))
    verify("secure screen: the engine says it cannot see the screen", any("CaptureUnavailable" in line for line in event_lines()[mark:]) or "Blocked" in engine_state(), (event_lines()[mark:], engine_state()))
    bcast("nega.STOP")
    time.sleep(2)

    gesture_dispatch_test()
    smart_priority_test()
    smart_image_tests()


def gesture_dispatch_test():
    """A swipe, a curve and a two-finger step delivered to the touch-recording page, counted by what it received."""
    steps = [
        {"type": "swipe", "from": [200, 1800], "to": [800, 600], "durationMs": 400, "intervalMs": 800},
        {"type": "curve", "points": [[200, 1800], [900, 1200], [200, 600]], "durationMs": 600, "intervalMs": 800},
        {"type": "multi", "strokes": [{"from": [300, 1500], "to": [300, 700]}, {"from": [780, 1500], "to": [780, 700]}],
         "durationMs": 500, "intervalMs": 800},
    ]
    start_sink()
    mark, _ = start_run(run_json("Gestures", steps, loops=1))
    time.sleep(10)
    verify("gestures: the run ends as Done", stopped_with(mark, "Done"), event_lines()[mark:][-3:])
    got = sink().get("gestures", [])
    log("gestures delivered: " + json.dumps(got)[:900])
    verify("gestures: exactly three gestures arrive", len(got) == 3, len(got))
    if len(got) != 3:
        return

    def near(a, b, tol=25):
        return abs(a[0] - b[0]) <= tol and abs(a[1] - b[1]) <= tol

    swipe, curve, multi = got
    verify("gestures: swipe starts and ends where it should", near(swipe["down"], (200, 1800)) and near(swipe["up"], (800, 600)), (swipe["down"], swipe["up"]))
    verify("gestures: swipe is a drag, not a tap", len(swipe["path"]) >= 3, len(swipe["path"]))
    verify("gestures: swipe is one finger", swipe["max"] == 1, swipe["max"])
    xs = [pt[0] for pt in curve["path"]]
    verify("gestures: curve starts and ends at its end points", near(curve["down"], (200, 1800)) and near(curve["up"], (200, 600)), (curve["down"], curve["up"]))
    verify("gestures: curve really bends out to its middle point", bool(xs) and max(xs) >= 850, max(xs) if xs else None)
    verify("gestures: two fingers touch at once", multi["max"] == 2, multi["max"])
    verify("gestures: first finger starts at its point", near(multi["down"], (300, 1500)) or near(multi["down"], (780, 1500)), multi["down"])
    verify("gestures: second finger lands on its own point", len(multi["extra"]) == 1 and (near(multi["extra"][0], (780, 1500)) or near(multi["extra"][0], (300, 1500))), multi["extra"])
    bcast("nega.STOP")
    time.sleep(2)


def smart_priority_test():
    """Three events that all pass on the same orange page, told apart by where they tap. The highest priority runs
    first, a cooldown lets the next one fill in, and a counter caps an event at three fires."""
    orange = {"type": "color", "x": 540, "y": 1200, "rgb": "#FF8800", "tolerance": 20}
    pos_c, pos_a, pos_b = (300, 600), (500, 900), (800, 1800)
    events = [
        # Listed first but the lowest priority, with no cooldown: it fires whenever the others cannot.
        {"id": "lo", "name": "lo", "priority": 2, "cooldownMs": 0, "when": {"op": "AND", "items": [orange]},
         "do": [tap_step(pos_b[0], pos_b[1], 50)]},
        {"id": "hi", "name": "hi", "priority": 1, "cooldownMs": 2000, "when": {"op": "AND", "items": [orange]},
         "do": [tap_step(pos_a[0], pos_a[1], 50)]},
        {"id": "cnt", "name": "cnt", "priority": 0, "cooldownMs": 300,
         "when": {"op": "AND", "items": [{"type": "counter", "id": "c1", "cmp": "<", "value": 3}, orange]},
         "do": [tap_step(pos_c[0], pos_c[1], 50), {"type": "counter", "id": "c1", "op": "add", "value": 1}]},
    ]
    script = json.dumps({"schema": 1, "name": "priority", "mode": "smart", "screen": {"w": 1080, "h": 2400, "density": 420},
                         "run": {"globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0}, "templates": {},
                         "counters": [{"id": "c1", "name": "n", "start": 0}], "events": events}, separators=(",", ":"))
    start_sink()
    start_run(script)
    time.sleep(11)
    bcast("nega.STOP")
    time.sleep(2)
    downs = taps()

    def kind(t):
        for name, pos in (("C", pos_c), ("A", pos_a), ("B", pos_b)):
            if abs(t[1] - pos[0]) <= 6 and abs(t[2] - pos[1]) <= 6:
                return name
        return "?"

    seq = [(kind(t), t[0]) for t in downs]
    order = "".join(k for k, _ in seq)
    log(f"priority sequence: {order}")
    verify("priority: every tap is on one of the three spots", "?" not in order, order)
    verify("priority: the counter capped its event at exactly three fires", order.count("C") == 3, order)
    verify("priority: the highest priority runs first, three times", order.startswith("CCC"), order)
    verify("priority: then priority 1 beats priority 2 although it is listed second", order[3:4] == "A", order)
    a_times = [t for k, t in seq if k == "A"]
    gaps = [b - a for a, b in zip(a_times, a_times[1:])]
    verify("priority: the cooldown keeps priority 1 at least 2 s apart", len(gaps) >= 2 and min(gaps) >= 1950, gaps)
    verify("priority: priority 1 fires again after each cooldown", len(a_times) >= 3, len(a_times))
    between = [any(k == "B" and a1 < t < a2 for k, t in seq) for a1, a2 in zip(a_times, a_times[1:])]
    verify("priority: the lower priority fills in during every cooldown", bool(between) and all(between), between)
    first_a = a_times[0] if a_times else None
    verify("priority: the lower priority never fires before the first priority-1 fire",
           first_a is not None and not any(k == "B" and t < first_a for k, t in seq), order)



def smart_run_script(name, events, counters=None, templates=None):
    return {"schema": 1, "name": name, "mode": "smart", "screen": {"w": 1080, "h": 2400, "density": 420},
            "run": {"globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0}, "templates": templates or {},
            "counters": counters or [], "events": events}


PATCH_TEMPLATES = {"t1": {"file": "t1.png", "w": 96, "h": 64, "refDensity": 420},
                   "t2": {"file": "t2.png", "w": 80, "h": 50, "refDensity": 420}}


def patch_image(template="t1", negate=False):
    return {"type": "image", "template": template, "confidence": 0.85, "mode": "safe", "negate": negate,
            "region": [300, 900, 700, 1200]}


def spot_colour(rgb, negate=False):
    return {"type": "color", "x": 900, "y": 1800, "rgb": rgb, "tolerance": 20, "negate": negate}


def run_saved_script(script, seconds):
    """Imports a script with the pattern pictures, runs it from the library on the pattern page and returns the taps."""
    answer = import_bytes(make_bundle(script, {"t1": png_bytes(), "t2": png_bytes(80, 50, 5, 7)}))
    verify(f"images: {script['name']} imported", answer.startswith("ok"), answer)
    start_sink()
    mark = len(event_lines())
    bcast("nega.RUN_SAVED", "--es", "name", script["name"])
    time.sleep(seconds)
    bcast("nega.STOP")
    time.sleep(2)
    return mark, taps()


def kind_at(t, spots):
    for name, (x, y) in spots.items():
        if abs(t[1] - x) <= 14 and abs(t[2] - y) <= 14:
            return name
    return "?"


def smart_image_tests():
    """Priority and cooldown with an image condition, AND, OR and NOT across image, colour and counter conditions, and
    a timer measured from an event's last fire, all on the page that draws the known pattern."""
    # Priority and cooldown driven by an image, with a tap at the match.
    at_match = {"type": "tap", "at": "match", "offset": [0, 0], "holdMs": 40}
    events = [
        {"id": "lo", "name": "lo", "priority": 2, "cooldownMs": 0, "when": {"op": "AND", "items": [patch_image()]},
         "do": [tap_step(800, 1800, 50)]},
        {"id": "hi", "name": "hi", "priority": 1, "cooldownMs": 2000, "when": {"op": "AND", "items": [patch_image()]},
         "do": [at_match]},
    ]
    mark, downs = run_saved_script(smart_run_script("img-priority", events, templates=PATCH_TEMPLATES), 10)
    origin = sink().get("origin", [0, 0])
    spots = {"A": (origin[0] + 448, origin[1] + 1032), "B": (800, 1800)}
    log(f"the tap page sits at {origin} on the screen, so the pattern centre is {spots['A']}")
    seq = [(kind_at(t, spots), t[0]) for t in downs]
    order = "".join(k for k, _ in seq)
    log(f"image priority sequence: {order}; taps at the match, as x,y: {[t[1:] for t in downs if kind_at(t, spots) != 'B'][:6]}")
    verify("images: every tap is at the match or at the fixed spot", "?" not in order and order != "", order)
    verify("images: the tap at the match fired several times, each on the middle of the pattern", order.count("A") >= 3, order)
    verify("images: priority 1 fires first although it is listed second", order[:1] == "A", order)
    a_times = [t for k, t in seq if k == "A"]
    gaps = [b - a for a, b in zip(a_times, a_times[1:])]
    verify("images: the cooldown keeps priority 1 at least 2 s apart", len(gaps) >= 2 and min(gaps) >= 1950, gaps)
    between = [any(k == "B" and a1 < t < a2 for k, t in seq) for a1, a2 in zip(a_times, a_times[1:])]
    verify("images: the lower priority fills in during every cooldown", bool(between) and all(between), between)

    # AND, OR and NOT across kinds.
    blue, orange = "#0000FF", "#FF8800"
    spots = {"D": (200, 300), "E": (200, 700), "F": (200, 1100), "G": (200, 1500), "H": (200, 1900), "I": (900, 300)}
    counters = [{"id": "c1", "name": "n", "start": 0}]

    def ev(eid, priority, cooldown, op, items, tap):
        return {"id": eid, "name": eid, "priority": priority, "cooldownMs": cooldown, "when": {"op": op, "items": items},
                "do": [tap_step(tap[0], tap[1], 50)] + ([{"type": "counter", "id": "c1", "op": "add", "value": 1}] if eid == "D" else [])}

    events = [
        ev("D", 0, 300, "AND", [patch_image(), spot_colour(orange), {"type": "counter", "id": "c1", "cmp": "<", "value": 2}], spots["D"]),
        ev("E", 1, 3000, "OR", [spot_colour(blue), patch_image()], spots["E"]),
        ev("F", 2, 0, "OR", [spot_colour(blue), patch_image("t2")], spots["F"]),
        ev("G", 3, 0, "AND", [patch_image(), spot_colour(blue)], spots["G"]),
        ev("H", 4, 3000, "AND", [patch_image(), spot_colour(blue, negate=True)], spots["H"]),
        ev("I", 5, 0, "AND", [patch_image(), spot_colour(orange, negate=True)], spots["I"]),
    ]
    mark, downs = run_saved_script(smart_run_script("img-logic", events, counters, PATCH_TEMPLATES), 14)
    counts = {k: sum(1 for t in downs if kind_at(t, spots) == k) for k in spots}
    log(f"logic taps by event: {counts}; unplaced: {sum(1 for t in downs if kind_at(t, spots) == '?')}")
    verify("logic: AND of an image, a colour and a counter fires exactly twice", counts["D"] == 2, counts)
    verify("logic: OR with a true image fires although the colour is absent", counts["E"] >= 3, counts)
    verify("logic: OR of an absent colour and an absent image never fires", counts["F"] == 0, counts)
    verify("logic: AND with an absent colour never fires", counts["G"] == 0, counts)
    verify("logic: a negated absent colour makes its AND true", counts["H"] >= 3, counts)
    verify("logic: a negated present colour makes its AND false", counts["I"] == 0, counts)
    verify("logic: no tap landed anywhere else", all(kind_at(t, spots) != "?" for t in downs), len(downs))

    # A timer measured from when another event last fired.
    spots = {"A": (300, 600), "B": (800, 1800)}
    orange_here = {"type": "color", "x": 540, "y": 1200, "rgb": orange, "tolerance": 20}
    counters = [{"id": "c1", "name": "a", "start": 0}, {"id": "c2", "name": "b", "start": 0}]
    events = [
        {"id": "base", "name": "base", "priority": 0, "cooldownMs": 1500,
         "when": {"op": "AND", "items": [{"type": "counter", "id": "c1", "cmp": "<", "value": 3}, orange_here]},
         "do": [tap_step(300, 600, 50), {"type": "counter", "id": "c1", "op": "add", "value": 1}]},
        {"id": "after", "name": "after", "priority": 1, "cooldownMs": 0,
         "when": {"op": "AND", "items": [{"type": "timer", "since": "event:base", "cmp": ">=", "ms": 3000},
                                         {"type": "counter", "id": "c2", "cmp": "<", "value": 1}]},
         "do": [tap_step(800, 1800, 50), {"type": "counter", "id": "c2", "op": "add", "value": 1}]},
    ]
    start_sink()
    start_run(json.dumps(smart_run_script("timer-since", events, counters), separators=(",", ":")))
    time.sleep(13)
    bcast("nega.STOP")
    time.sleep(2)
    seq = [(kind_at(t, spots), t[0]) for t in taps()]
    order = "".join(k for k, _ in seq)
    log(f"timer sequence: {order}; times: {[t for _, t in seq]}")
    verify("timer: the base event fires exactly three times, then the timed one once", order == "AAAB", order)
    if order == "AAAB":
        gap = seq[3][1] - seq[2][1]
        verify("timer: the timed event waits 3 s after the base event's last fire", 2950 <= gap <= 4500, gap)


def keyboard_shown():
    return "mInputShown=true" in adb("shell", "dumpsys", "input_method")


def hide_keyboard():
    if keyboard_shown():
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1)


def type_field(label, value, dy=95, last=False, deletes=14, retry=True):
    """Taps the field under a label, replaces its text, and hides the keyboard. Refuses to send delete keys unless
    the keyboard really is up, because a delete key with nothing focused acts as Back."""
    node = find(label, last=last)
    if not node:
        return False
    adb("shell", "input", "tap", str(node["cx"]), str(node["cy"] + dy))
    time.sleep(1)
    if not keyboard_shown():
        return False
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    adb("shell", "input", "keyevent", *(["KEYCODE_DEL"] * deletes))
    adb("shell", "input", "text", value.replace(" ", "%s"))
    time.sleep(0.5)
    hide_keyboard()
    time.sleep(0.5)
    nodes = dump()
    field = find(label, nodes=nodes, last=last)
    held = [x["text"] for x in nodes if field and x["text"] and 40 < x["cy"] - field["cy"] < 160]
    if held and value not in held:
        # Never silently: a mismatch here is either a dropped emulator key or the app losing input.
        log(f"TYPING MISMATCH: wanted {value!r}, field held {held}, retry={retry}")
        if retry:
            return type_field(label, value, dy, last, deletes=max(deletes, 40), retry=False)
    return True


def typing_test(rounds=20):
    """Replaces a script's name many times in a row, with the keys sent as fast as adb can, and counts how often
    the field ends up holding something else. This is what separates a lost keystroke from a one-off."""
    script = {
        "schema": 1, "name": "Typing", "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
        "run": {"loops": 1, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 3},
        "steps": [{"type": "wait", "ms": 1000}],
    }
    answer = import_bytes(json.dumps(script).encode())
    verify("typing: script imported", answer.startswith("ok"), answer)
    go_home()
    step("typing: open script", lambda: tap("Typing", scroll=True))
    step("typing: editor", lambda: wait_for("Name"))
    for _ in range(3):
        scroll_up()
    wrong = []
    for n in range(rounds):
        value = f"Typing round {n:02d}"
        typed = type_field("Name", value, deletes=30, retry=False)
        time.sleep(1.5)
        nodes = dump()
        label = find("Name", nodes=nodes)
        held = [x["text"] for x in nodes if label and x["text"] and 40 < x["cy"] - label["cy"] < 160]
        if not typed or value not in held:
            wrong.append((value, held))
            log(f"typing: wanted {value!r}, field held {held}")
    log(f"typing: {len(wrong)} of {rounds} rounds wrong")
    shot("typing_done")
    verify(f"typing: all {rounds} names held", not wrong, f"{len(wrong)} wrong: {wrong[:4]}")


def simple_edit_test():
    """Imports a Simple script, edits a step, renames and reorders it in the editor, saves, then deletes and undoes,
    reading the stored script back at every stage."""
    original = {
        "schema": 1, "name": "Simple edit", "mode": "simple",
        "screen": {"w": 1080, "h": 2400, "density": 420},
        "run": {"loops": 1, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 3},
        "steps": [
            {"type": "tap", "x": 540, "y": 1200, "holdMs": 40, "intervalMs": 100, "jitterPx": 0},
            {"type": "wait", "ms": 1000},
            {"type": "tap", "x": 300, "y": 400, "holdMs": 40, "intervalMs": 100, "jitterPx": 0},
        ],
    }
    bcast("nega.IMPORT", "--es", "b64", base64.b64encode(json.dumps(original).encode()).decode())
    time.sleep(4)
    before = pick(dump_scripts(), "simple", "Simple edit")
    verify("simple: imported once", len(before) == 1, f"{len(before)} found")
    if len(before) != 1:
        return
    kinds = [x.get("type") for x in before[0].get("steps", [])]
    verify("simple: imported steps are tap, wait, tap", kinds == ["tap", "wait", "tap"], before[0].get("steps"))

    step("simple: back to home", lambda: tap("Back"))
    step("simple: home settled", lambda: wait_for("Quick scenario"))
    step("simple: open the script", lambda: tap("Simple edit"))
    step("simple: editor shows", lambda: wait_for("Search rate"))
    shot("simple_editor")
    step("simple: rename", lambda: type_field("Name", "Simple edited"))
    step("simple: open the first step", lambda: tap("Tap at 540, 1200"))
    step("simple: step form", lambda: wait_for("Interval (ms)", contains=False))
    step("simple: x is 111", lambda: type_field("X", "111"))
    shot("simple_step_form")
    step("simple: step done", lambda: tap("Done", last=True))
    step("simple: back on the list", lambda: wait_for("Search rate"))
    step("simple: move the third step up", lambda: tap("Move up", scroll=True, last=True))
    shot("simple_after_edit")
    step("simple: save", lambda: tap("Save", scroll=True))
    step("simple: saved banner", lambda: wait_for("Saved"))

    all_after = dump_scripts()
    after = pick(all_after, "simple", "Simple edited")
    verify("simple: stored once under the new name", len(after) == 1, f"{len(after)} found")
    verify("simple: old name is gone, so it was updated not copied", not pick(all_after, "simple", "Simple edit"), "old name still stored")
    if len(after) != 1:
        return
    steps = after[0].get("steps", [])
    verify("simple: step order is tap, tap, wait", [x.get("type") for x in steps] == ["tap", "tap", "wait"], steps)
    if len(steps) == 3:
        verify("simple: edited tap is at 111, 1200", steps[0].get("x") == 111 and steps[0].get("y") == 1200, steps[0])
        verify("simple: moved tap is unchanged at 300, 400", steps[1].get("x") == 300 and steps[1].get("y") == 400, steps[1])
        verify("simple: wait is unchanged at 1000", steps[2].get("ms") == 1000, steps[2])
    verify("simple: run settings unchanged", after[0].get("run") == before[0].get("run"), after[0].get("run"))

    step("simple: back from editor", lambda: tap("Back"))
    step("simple: edited on home", lambda: wait_for("Simple edited"))
    step("simple: reopen", lambda: tap("Simple edited"))
    step("simple: delete", lambda: tap("Delete", scroll=True))
    step("simple: delete confirm", lambda: wait_for("Delete this script?"))
    step("simple: confirm delete", lambda: tap("Delete", last=True))
    step("simple: undo offered", lambda: wait_for("Undo"))
    verify("simple: deleted script is gone from storage", not pick(dump_scripts(), "simple", "Simple edited"), "still stored")
    step("simple: undo", lambda: tap("Undo"))
    restored = pick(dump_scripts(), "simple", "Simple edited")
    verify("simple: undo restores the script", len(restored) == 1, f"{len(restored)} found")
    if len(restored) == 1:
        verify("simple: undo restores it unchanged", restored[0].get("steps") == after[0].get("steps"), restored[0].get("steps"))


def gesture_forms_test():
    """Swipe, curve and multi-finger steps built through the Simple editor's forms, with Repeat set to 2 and then to
    Forever, saved and read back from storage."""
    def xy(point):
        return (point[0], point[1]) if isinstance(point, list) else (point.get("x"), point.get("y"))

    step("gform: new script", lambda: tap("New script"))
    step("gform: editor shows", lambda: wait_for("Search rate"))
    step("gform: name", lambda: type_field("Name", "Gestures"))
    step("gform: repeat up to 2", lambda: tap("Increase"))

    step("gform: add a swipe", lambda: tap("Add a step", scroll=True))
    step("gform: swipe kind sheet", lambda: wait_for("What should it do?"))
    step("gform: pick swipe", lambda: tap("Swipe", last=True))
    step("gform: swipe listed", lambda: wait_for("Swipe ", contains=True))
    time.sleep(1)
    step("gform: open the swipe", lambda: tap("Swipe ", contains=True, scroll=True, last=True))
    step("gform: swipe form", lambda: wait_for("From X"))
    step("gform: swipe from x 123", lambda: type_field("From X", "123"))
    step("gform: swipe to y 456", lambda: type_field("To Y", "456"))
    shot("gform_swipe")
    step("gform: swipe done", lambda: tap("Done", last=True))

    step("gform: add a curve", lambda: tap("Add a step", scroll=True))
    step("gform: curve kind sheet", lambda: wait_for("What should it do?"))
    step("gform: pick curve", lambda: tap("Curve", last=True))
    time.sleep(1)
    step("gform: open the curve", lambda: tap("Curve through", contains=True, scroll=True, last=True))
    step("gform: curve form", lambda: wait_for("Point 1"))
    step("gform: curve first x 222", lambda: type_field("X", "222"))
    step("gform: curve add a point", lambda: tap("Add a point", scroll=True))
    shot("gform_curve")
    step("gform: curve done", lambda: tap("Done", scroll=True, last=True))

    step("gform: add a multi-finger step", lambda: tap("Add a step", scroll=True))
    step("gform: multi kind sheet", lambda: wait_for("What should it do?"))
    step("gform: pick multi", lambda: tap("Multi-finger", last=True))
    time.sleep(1)
    step("gform: open the multi-finger step", lambda: tap("-finger gesture", contains=True, scroll=True, last=True))
    step("gform: multi form", lambda: wait_for("Finger 1"))
    step("gform: finger one from x 333", lambda: type_field("From X", "333"))
    step("gform: multi add a finger", lambda: tap("Add a point", scroll=True))
    shot("gform_multi")
    step("gform: multi done", lambda: tap("Done", scroll=True, last=True))

    step("gform: save", lambda: tap("Save", scroll=True))
    step("gform: saved banner", lambda: wait_for("Saved"))
    stored = pick(dump_scripts(), "simple", "Gestures")
    verify("gform: stored once", len(stored) == 1, f"{len(stored)} found")
    if len(stored) != 1:
        return
    steps = stored[0].get("steps", [])
    verify("gform: steps are swipe, curve, multi", [x.get("type") for x in steps] == ["swipe", "curve", "multi"], steps)
    verify("gform: Repeat 2 is stored as loops 2", stored[0].get("run", {}).get("loops") == 2, stored[0].get("run"))
    if len(steps) == 3:
        verify("gform: swipe from x 123", xy(steps[0]["from"])[0] == 123, steps[0])
        verify("gform: swipe to y 456", xy(steps[0]["to"])[1] == 456, steps[0])
        verify("gform: curve has four points", len(steps[1].get("points", [])) == 4, steps[1])
        verify("gform: curve first point x 222", xy(steps[1]["points"][0])[0] == 222, steps[1])
        verify("gform: multi has three fingers", len(steps[2].get("strokes", [])) == 3, steps[2])
        verify("gform: finger one from x 333", xy(steps[2]["strokes"][0]["from"])[0] == 333, steps[2])

    step("gform: repeat down to 1", lambda: tap("Decrease"))
    step("gform: repeat down to forever", lambda: tap("Decrease"))
    step("gform: forever is shown", lambda: wait_for("Forever"))
    step("gform: save again", lambda: tap("Save", scroll=True))
    step("gform: saved again", lambda: wait_for("Saved"))
    again = pick(dump_scripts(), "simple", "Gestures")
    verify("gform: forever is stored as loops 0", len(again) == 1 and again[0].get("run", {}).get("loops") == 0, again and again[0].get("run"))
    verify("gform: steps unchanged by the Repeat edit", len(again) == 1 and again[0].get("steps") == steps, "steps differ")
    step("gform: back", lambda: tap("Back"))


def tap_row_end(label, x=960):
    """Taps the right-hand end of a row that holds a switch, where the switch is."""
    node = find(label)
    if not node:
        return False
    adb("shell", "input", "tap", str(x), str(node["cy"]))
    time.sleep(0.8)
    return True


def smart_forms_test():
    """Text and number conditions, and swipe, curve and multi-finger actions, built through the Smart editor's forms;
    then the image condition of an imported script edited through its form. Everything is read back from storage."""
    def xy(point):
        return (point[0], point[1]) if isinstance(point, list) else (point.get("x"), point.get("y"))

    step("sform: new smart script", lambda: tap("New Smart script"))
    step("sform: editor shows", lambda: wait_for("Add an event"))
    step("sform: script name", lambda: type_field("Name", "Cond forms"))
    step("sform: add an event", lambda: tap("Add an event", scroll=True))
    step("sform: event sheet", lambda: wait_for("Add a condition"))
    step("sform: event name", lambda: type_field("Event name", "Cond event"))

    step("sform: add a text condition", lambda: tap("Add a condition"))
    step("sform: condition kinds", lambda: wait_for("What should it look for?"))
    step("sform: pick text", lambda: tap("Text", last=True))
    step("sform: text form", lambda: wait_for("Text to find"))
    step("sform: text typed", lambda: type_field("Text to find", "Collect"))
    step("sform: equals", lambda: tap("Equals"))
    step("sform: match case on", lambda: tap_row_end("Match case"))
    shot("sform_text")
    step("sform: text done", lambda: tap("Done", scroll=True, last=True))

    step("sform: back on the event sheet", lambda: wait_for("Add a condition"))
    step("sform: add a number condition", lambda: tap("Add a condition"))
    step("sform: kinds again", lambda: wait_for("What should it look for?"))
    step("sform: pick number", lambda: tap("Number", last=True))
    step("sform: number form", lambda: wait_for("Compare"))
    step("sform: number region left 11", lambda: type_field("Left", "11"))
    step("sform: number compare >=", lambda: tap(">="))
    step("sform: number value 7", lambda: type_field("Value", "7"))
    shot("sform_number")
    step("sform: number done", lambda: tap("Done", scroll=True, last=True))

    step("sform: back on the event sheet again", lambda: wait_for("Add a condition"))
    step("sform: add a swipe action", lambda: tap("Add an action", scroll=True))
    step("sform: action kinds", lambda: wait_for("What should it do?"))
    step("sform: pick swipe", lambda: tap("Swipe", last=True))
    step("sform: swipe from x 123", lambda: type_field("From X", "123"))
    step("sform: swipe to y 456", lambda: type_field("To Y", "456"))
    step("sform: swipe done", lambda: tap("Done", scroll=True, last=True))
    step("sform: add a curve action", lambda: tap("Add an action", scroll=True))
    step("sform: pick curve", lambda: tap("Curve", last=True))
    step("sform: curve first x 222", lambda: type_field("X", "222"))
    step("sform: curve add a point", lambda: tap("Add a point", scroll=True))
    step("sform: curve done", lambda: tap("Done", scroll=True, last=True))
    step("sform: add a multi action", lambda: tap("Add an action", scroll=True))
    step("sform: pick multi", lambda: tap("Multi-finger", last=True))
    step("sform: finger one from x 333", lambda: type_field("From X", "333"))
    step("sform: multi add a finger", lambda: tap("Add a point", scroll=True))
    shot("sform_multi")
    step("sform: multi done", lambda: tap("Done", scroll=True, last=True))
    step("sform: event done", lambda: tap("Done", scroll=True, last=True))
    step("sform: save", lambda: tap("Save", scroll=True))
    step("sform: saved banner", lambda: wait_for("Saved"))

    found = pick(dump_scripts(), "smart", "Cond forms")
    verify("sform: stored once", len(found) == 1, f"{len(found)} found")
    if len(found) == 1:
        events = found[0].get("events", [])
        verify("sform: one event named as typed", len(events) == 1 and events[0].get("name") == "Cond event", events)
        if events:
            items = events[0].get("when", {}).get("items", [])
            log("sform conditions: " + json.dumps(items))
            kinds = [c.get("type") for c in items]
            verify("sform: conditions are timer, text, number", kinds == ["timer", "text", "number"], kinds)
            if kinds == ["timer", "text", "number"]:
                text, number = items[1], items[2]
                verify("sform: text is Collect", text.get("text") == "Collect", text)
                verify("sform: text kind is equals", text.get("kind") == "equals", text)
                verify("sform: match case is on", text.get("caseSensitive") is True, text)
                verify("sform: number compares >=", number.get("cmp") == ">=", number)
                verify("sform: number value is 7", float(number.get("value", -1)) == 7.0, number)
                verify("sform: number region left is 11", number.get("region", [None])[0] == 11, number)
            acts = events[0].get("do", [])
            log("sform actions: " + json.dumps(acts))
            verify("sform: actions are swipe, curve, multi", [a.get("type") for a in acts] == ["swipe", "curve", "multi"], acts)
            if len(acts) == 3:
                verify("sform: swipe from x 123 to y 456", xy(acts[0]["from"])[0] == 123 and xy(acts[0]["to"])[1] == 456, acts[0])
                verify("sform: curve has four points, first x 222", len(acts[1].get("points", [])) == 4 and xy(acts[1]["points"][0])[0] == 222, acts[1])
                verify("sform: multi has three fingers, first from x 333", len(acts[2].get("strokes", [])) == 3 and xy(acts[2]["strokes"][0]["from"])[0] == 333, acts[2])
    step("sform: back", lambda: tap("Back"))

    # The image condition of an imported script, edited through its form.
    original = json.load(open(FIXTURE))
    original["name"] = "Zq forms"
    bcast("nega.IMPORT", "--es", "b64", base64.b64encode(json.dumps(original).encode()).decode())
    time.sleep(4)
    before = pick(dump_scripts(), "smart", "Zq forms")
    verify("image forms: imported once", len(before) == 1, f"{len(before)} found")
    if len(before) != 1:
        return
    step("image forms: home settled", lambda: wait_for("Quick scenario"))
    step("image forms: open the script", lambda: tap("Zq forms"))
    step("image forms: editor shows", lambda: wait_for("Add an event"))
    step("image forms: open event e1", lambda: tap("e1", scroll=True))
    step("image forms: event sheet", lambda: wait_for("Add a condition"))
    step("image forms: open the image condition", lambda: tap("Image", contains=True, last=True))
    step("image forms: image form", lambda: wait_for("Match mode"))
    shot("iform_image")
    step("image forms: fast mode", lambda: tap("Fast"))
    scroll_down()
    step("image forms: not on", lambda: tap_row_end("Not (true when it is NOT found)"))
    step("image forms: image done", lambda: tap("Done", scroll=True, last=True))
    step("image forms: event done", lambda: tap("Done", scroll=True, last=True))
    step("image forms: save", lambda: tap("Save", scroll=True))
    step("image forms: saved banner", lambda: wait_for("Saved"))
    after = pick(dump_scripts(), "smart", "Zq forms")
    verify("image forms: still stored once", len(after) == 1, f"{len(after)} found")
    if len(after) == 1:
        old = before[0]["events"][0]["when"]["items"][0]
        new = after[0]["events"][0]["when"]["items"][0]
        log("image before: " + json.dumps(old) + " after: " + json.dumps(new))
        verify("image forms: mode is now fast", new.get("mode") == "fast", new)
        verify("image forms: negate is now on", new.get("negate") is True, new)
        verify("image forms: template, confidence and region unchanged", all(new.get(k) == old.get(k) for k in ("template", "confidence", "region")), (old, new))
        verify("image forms: the other conditions and the template list are unchanged", after[0]["events"][0]["when"]["items"][1:] == before[0]["events"][0]["when"]["items"][1:] and after[0].get("templates") == before[0].get("templates"), "differs")
    step("image forms: back", lambda: tap("Back"))


def png_bytes(w=96, h=64, fx=2, fy=3):
    """A real, decodable 8-bit grey PNG."""
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
    rows = b"".join(b"\x00" + bytes((x * fx + y * fy) % 256 for x in range(w)) for y in range(h))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 0, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def sha(data):
    return hashlib.sha256(data).hexdigest()


def bundle_script(name):
    return {
        "schema": 1, "name": name, "mode": "smart", "screen": {"w": 1080, "h": 2400, "density": 420},
        "run": {"globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 3},
        "templates": {"t1": {"file": "t1.png", "w": 96, "h": 64, "refDensity": 420}}, "counters": [],
        "events": [{"id": "e1", "name": "Pic", "priority": 1, "cooldownMs": 500,
                    "when": {"op": "AND", "items": [{"type": "image", "template": "t1", "confidence": 0.85,
                                                      "mode": "safe", "region": [0, 1600, 1080, 2400]}]},
                    "do": [{"type": "tap", "at": "match", "offset": [0, 0], "holdMs": 40}]}],
    }


def make_bundle(script, pngs, manifest=None, extra=None, script_text=None):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("script.json", script_text if script_text is not None else json.dumps(script))
        z.writestr("manifest.json", json.dumps(manifest if manifest is not None else
                                               {"schema": 1, "appVersion": "0.1.0", "templates": {k: sha(v) for k, v in pngs.items()}}))
        for key, data in pngs.items():
            z.writestr(f"templates/{key}.png", data)
        for entry, data in (extra or {}).items():
            z.writestr(entry, data)
    return buf.getvalue()


def import_bytes(data):
    """Imports through the same path the Import sheet uses and returns the app's one-line answer."""
    def answers():
        return [line for line in lab_lines().splitlines() if " import: " in line]
    before = len(answers())
    bcast("nega.IMPORT", "--es", "b64", base64.b64encode(data).decode())
    for _ in range(30):
        time.sleep(0.5)
        now = answers()
        if len(now) > before:
            return now[-1].split(" import: ", 1)[1].strip()
    return "no answer"


def device_pngs():
    """Every stored template as (path, sha256), read on the device."""
    paths = [x for x in adb("shell", "run-as", PKG, "find", "files/templates", "-name", "*.png").split()
             if x.startswith("files/templates/") and x.endswith(".png")]
    out = []
    for path in paths:
        digest = adb("shell", "run-as", PKG, "sha256sum", path).split()
        out.append((path, digest[0] if digest else ""))
    return out


def device_file(path):
    return subprocess.run(["adb", "exec-out", "run-as", PKG, "cat", path], capture_output=True, timeout=60).stdout


def import_export_test():
    """A real .nega bundle in and out, hostile and malformed input refused without storing anything, and the exported
    file read back from the device and imported again."""
    png = png_bytes()
    base_count = len(dump_scripts())
    base_pngs = device_pngs()

    good = make_bundle(bundle_script("Pic bundle"), {"t1": png})
    answer = import_bytes(good)
    log("bundle import: " + answer)
    verify("import: a valid .nega bundle is accepted", answer.startswith("ok"), answer)
    stored = pick(dump_scripts(), "smart", "Pic bundle")
    verify("import: it is stored once with its template reference", len(stored) == 1 and list(stored[0].get("templates", {})) == ["t1"], stored)
    now_pngs = device_pngs()
    new_hashes = [h for _, h in now_pngs if (_, h) not in base_pngs]
    verify("import: its picture is on the device, byte for byte", new_hashes == [sha(png)], (new_hashes, sha(png)))

    def refused(name, data, reason=None):
        stored_before = len(dump_scripts())
        files_before = len(device_pngs())
        answer = import_bytes(data)
        ok = answer.startswith("failed") and (reason is None or reason in answer)
        verify(f"refused: {name}", ok, answer[:300])
        unchanged = len(dump_scripts()) == stored_before and len(device_pngs()) == files_before
        verify(f"refused: {name} stores nothing", unchanged, "a script or picture was stored")

    script = bundle_script("Bad bundle")
    refused("a picture whose hash does not match", make_bundle(script, {"t1": png}, manifest={"schema": 1, "templates": {"t1": "0" * 64}}), "HashMismatch")
    refused("a template that is not a PNG", make_bundle(script, {"t1": b"this is not a picture"}), "BadBundle")
    refused("a missing picture", make_bundle(script, {}, manifest={"schema": 1, "templates": {"t1": sha(png)}}), "BadBundle")
    refused("an unexpected extra file", make_bundle(script, {"t1": png}, extra={"templates/extra.png": png}), "BadBundle")
    refused("a path that climbs out of the folder", make_bundle(script, {"t1": png}, extra={"templates/../evil.png": png}), "BadBundle")
    refused("a bundle made by a newer version", make_bundle(script, {"t1": png}, manifest={"schema": 2, "templates": {"t1": sha(png)}}))
    refused("one picture over 2 MB once unpacked", make_bundle(script, {"t1": b"\x89PNG\r\n\x1a\n" + b"\x00" * (2 * 1024 * 1024 + 10)}), "TooLarge")
    refused("a script.json over 256 KB", make_bundle(script, {"t1": png}, script_text=json.dumps(script) + " " * (300 * 1024)), "TooLarge")
    many = {f"p{i}": b"\x89PNG\r\n\x1a\n" + b"\x00" * (1900 * 1024) for i in range(10)}
    refused("a bundle that unpacks past 16 MB", make_bundle(script, {"t1": png}, extra={f"templates/p{i}.png": v for i, v in many.items()}), "TooLarge")
    refused("a zip header with garbage after it", b"PK\x03\x04" + b"garbage" * 50, None)

    text = json.dumps({"schema": 1, "name": "Plain", "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
                       "run": {"loops": 1, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0},
                       "steps": [{"type": "wait", "ms": 100}]})
    refused("text that is not JSON", b"hello there")
    refused("JSON cut off half way", text[: len(text) // 2].encode())
    refused("JSON that is not a script", b"[]")
    refused("a file holding only a blank line", b"\n\n")
    refused("JSON nested 40 levels deep", ('{"a":' * 40 + "1" + "}" * 40).encode())
    refused("a script with 501 steps", json.dumps({**json.loads(text), "steps": [{"type": "wait", "ms": 100}] * 501}).encode())
    refused("a script made by a newer version", json.dumps({**json.loads(text), "schema": 2}).encode())
    refused("a script with a number where the name goes", json.dumps({**json.loads(text), "name": 5}).encode())
    refused("an unknown step type", json.dumps({**json.loads(text), "steps": [{"type": "explode"}]}).encode())

    # Export through the editor, read the file back from the device, and import it again.
    step("export: home", lambda: wait_for("Quick scenario"))
    step("export: open the bundle script", lambda: tap("Pic bundle"))
    step("export: editor", lambda: wait_for("Add an event"))
    step("export: tap export", lambda: tap("Export", scroll=True))
    step("export: the private-content warning", lambda: wait_for("Share pictures from your screen?"))
    shot("export_warning")
    step("export: share", lambda: tap("Share", last=True))
    time.sleep(3)
    shot("export_share_sheet")
    name = adb("shell", "run-as", PKG, "ls", "cache/exports").strip()
    log("exported file: " + name)
    verify("export: one .nega file was written", name.endswith(".nega") and "\n" not in name, name)
    data = device_file("cache/exports/" + name) if name.endswith(".nega") else b""
    try:
        z = zipfile.ZipFile(io.BytesIO(data))
        names = sorted(z.namelist())
        exported_script = json.loads(z.read("script.json"))
        manifest = json.loads(z.read("manifest.json"))
        exported_png = z.read("templates/t1.png")
    except (zipfile.BadZipFile, KeyError, ValueError) as err:
        log("exported file unreadable: " + str(err))
        names, exported_script, manifest, exported_png = [], {}, {}, b""
    verify("export: the file holds script, manifest and the picture", names == ["manifest.json", "script.json", "templates/t1.png"], names)
    verify("export: the picture is byte for byte the original", exported_png == png, len(exported_png))
    verify("export: the manifest hash matches the picture", manifest.get("templates", {}).get("t1") == sha(png), manifest)
    verify("export: the script is the stored one", exported_script.get("name") == "Pic bundle" and exported_script.get("events") == stored[0].get("events"), exported_script.get("name"))
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    answer = import_bytes(data) if data else "no file"
    log("round trip import: " + answer)
    verify("export: the exported file imports again", answer.startswith("ok"), answer)
    again = pick(dump_scripts(), "smart", "Pic bundle")
    verify("export: the copy has the same events and template list", len(again) == 2 and again[0].get("events") == again[1].get("events") and again[0].get("templates") == again[1].get("templates"), len(again))
    hashes = [h for _, h in device_pngs() if h == sha(png)]
    verify("export: both copies keep the picture byte for byte", len(hashes) == 2, hashes)
    verify("export: nothing else was stored by the refused imports", len(dump_scripts()) == base_count + 2, (len(dump_scripts()), base_count))
    # Duplicate: the copy must get its own picture, not just point at one it does not have.
    step("duplicate: tap", lambda: tap("Duplicate", scroll=True))
    step("duplicate: confirmation shows", lambda: wait_for("Saved a copy named", contains=True))
    shot("duplicate_done")
    copies = pick(dump_scripts(), "smart", "Pic bundle copy")
    verify("duplicate: one copy is stored", len(copies) == 1, len(copies))
    if copies:
        verify("duplicate: same events and template list", copies[0].get("events") == stored[0].get("events") and copies[0].get("templates") == stored[0].get("templates"), copies[0].get("events"))
    hashes = [h for _, h in device_pngs() if h == sha(png)]
    verify("duplicate: the copy has its own picture on the device", len(hashes) == 3, hashes)
    step("export: leave the editor", lambda: tap("Back"))
    step("export: back on home", lambda: wait_for("Quick scenario"))


def push_download(name, data):
    local = os.path.join(OUT, "push_" + name)
    with open(local, "wb") as handle:
        handle.write(data)
    adb("push", local, "/sdcard/Download/" + name)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Download/" + name)


def choose_file(name):
    """Opens the Import sheet from Home, taps Choose a file and picks `name` in Android's document picker."""
    for _ in range(5):
        scroll_up()
    step("picker: home", lambda: wait_for("Quick scenario"))
    step("picker: open the import sheet", lambda: tap("Import a script", scroll=True))
    step("picker: choose a file", lambda: tap("Choose a .json or .nega file"))
    time.sleep(3)
    shot("picker_opened")
    if not find(name, contains=True):
        for label in ("Show roots", "Navigate up"):
            if find(label, contains=True):
                tap(label, contains=True)
                time.sleep(1.5)
                break
        if find("Downloads"):
            tap("Downloads", last=True)
            time.sleep(2)
        shot("picker_downloads")
    step("picker: the file is listed", lambda: wait_for(name, contains=True))
    step("picker: pick the file", lambda: tap(name))
    time.sleep(3)


def file_picker_test():
    """Scripts chosen through Android's own document picker: a valid script, a broken file and a real bundle."""
    good = json.dumps({"schema": 1, "name": "Picked file", "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
                       "run": {"loops": 1, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 0},
                       "steps": [{"type": "tap", "x": 321, "y": 654, "holdMs": 40, "intervalMs": 100, "jitterPx": 0}]}).encode()
    png = png_bytes()
    bundle = make_bundle(bundle_script("Picked bundle"), {"t1": png})
    push_download("picked_file.json", good)
    push_download("broken_file.json", b"this is not a script")
    push_download("picked_bundle.nega", bundle)
    base = len(dump_scripts())

    choose_file("picked_file.json")
    step("picker: imported banner", lambda: wait_for("Imported Picked file"))
    shot("picker_imported")
    time.sleep(6)
    verify("picker: the import confirmation dismissed itself", find("Imported Picked file") is None, "still on screen")
    found = pick(dump_scripts(), "simple", "Picked file")
    verify("picker: the chosen script is stored once", len(found) == 1, f"{len(found)} found")
    if len(found) == 1:
        st = found[0].get("steps", [])
        verify("picker: with its tap at 321, 654", len(st) == 1 and st[0].get("x") == 321 and st[0].get("y") == 654, st)

    choose_file("broken_file.json")
    step("picker: the broken file is explained", lambda: wait_for("That file is not a script this app can read."))
    shot("picker_broken")
    verify("picker: the broken file stores nothing", len(dump_scripts()) == base + 1, len(dump_scripts()))

    pngs_before = len(device_pngs())
    choose_file("picked_bundle.nega")
    step("picker: bundle banner", lambda: wait_for("Imported Picked bundle"))
    shot("picker_bundle")
    bundled = pick(dump_scripts(), "smart", "Picked bundle")
    verify("picker: the chosen bundle is stored once", len(bundled) == 1, f"{len(bundled)} found")
    verify("picker: its picture arrived byte for byte", [h for _, h in device_pngs()].count(sha(png)) >= 1 and len(device_pngs()) == pngs_before + 1, device_pngs())


def open_home_script(name):
    step(f"items: home for {name}", lambda: wait_for("Quick scenario"))
    step(f"items: open {name}", lambda: tap(name, scroll=True))


def slider_drag(to_right):
    """Drags the confidence slider's track from its middle to one end."""
    tracks = [n for n in dump() if n["desc"] == "Confidence" or n["text"] == "Confidence"]
    track = max(tracks, key=lambda n: n["box"][2] - n["box"][0]) if tracks else None
    if not track:
        return False
    left, top, right, bottom = track["box"]
    end = right + 80 if to_right else max(2, left - 80)
    adb("shell", "input", "swipe", str((left + right) // 2), str(track["cy"]), str(end), str(track["cy"]), "400")
    time.sleep(1)
    return True


def editor_items_test():
    """Existing gesture steps edited, the finger, point and Repeat limits, the image form's slider, search area and a
    second saved image, colour tolerance and Not, and the counter manager, each read back from storage."""
    def xy(point):
        return (point[0], point[1]) if isinstance(point, list) else (point.get("x"), point.get("y"))

    gestures = {"schema": 1, "name": "Gestures", "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
                "run": {"loops": 0, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 3},
                "steps": [{"type": "swipe", "from": [100, 200], "to": [300, 400], "durationMs": 400, "intervalMs": 500},
                          {"type": "curve", "points": [[100, 100], [300, 500], [200, 900], [400, 1300]], "durationMs": 500, "intervalMs": 500},
                          {"type": "multi", "strokes": [{"from": [100, 100], "to": [100, 500]}, {"from": [300, 100], "to": [300, 500]},
                                                        {"from": [500, 100], "to": [500, 500]}], "durationMs": 400, "intervalMs": 500}]}
    verify("items: gestures script imported", import_bytes(json.dumps(gestures).encode()).startswith("ok"), "import failed")
    open_home_script("Gestures")
    step("items: editor", lambda: wait_for("Search rate"))
    step("items: open the swipe", lambda: tap("Swipe ", contains=True, scroll=True, last=True))
    step("items: swipe form", lambda: wait_for("From X"))
    step("items: swipe to x 777", lambda: type_field("To X", "777"))
    step("items: swipe done", lambda: tap("Done", scroll=True, last=True))
    step("items: open the curve", lambda: tap("Curve through", contains=True, scroll=True, last=True))
    step("items: curve form", lambda: wait_for("Point 1"))
    step("items: curve add a fifth point", lambda: tap("Add a point", scroll=True))
    tap("Add a point", scroll=True)
    time.sleep(1)
    shot("items_curve_max")
    step("items: curve done", lambda: tap("Done", scroll=True, last=True))
    step("items: open the multi-finger step", lambda: tap("-finger gesture", contains=True, scroll=True, last=True))
    step("items: multi form", lambda: wait_for("Finger 1"))
    tap("Add a point", scroll=True)
    time.sleep(1)
    shot("items_multi_max")
    step("items: multi done", lambda: tap("Done", scroll=True, last=True))
    scroll_up()
    scroll_up()
    for n in range(4):
        step(f"items: repeat up {n + 1}", lambda: tap("Increase"))
    step("items: save the gestures", lambda: tap("Save", scroll=True))
    step("items: saved", lambda: wait_for("Saved"))
    got = pick(dump_scripts(), "simple", "Gestures")
    verify("items: gestures stored once", len(got) == 1, f"{len(got)} found")
    if len(got) == 1:
        st = got[0].get("steps", [])
        verify("items: steps keep their kinds and order", [x.get("type") for x in st] == ["swipe", "curve", "multi"], st)
        if len(st) == 3:
            verify("items: swipe to x is 777 and the rest of the swipe is unchanged", xy(st[0]["to"])[0] == 777 and xy(st[0]["to"])[1] == 400 and xy(st[0]["from"]) == (100, 200), st[0])
            verify("items: the curve stops at five points, a sixth is refused", len(st[1].get("points", [])) == 5, st[1])
            verify("items: the first four curve points are unchanged", [xy(q) for q in st[1]["points"][:4]] == [(100, 100), (300, 500), (200, 900), (400, 1300)], st[1])
            verify("items: multi stays at three fingers, a fourth is refused", len(st[2].get("strokes", [])) == 3, st[2])
        verify("items: Repeat stepped up from Forever is stored as 4", got[0].get("run", {}).get("loops") == 4, got[0].get("run"))
    step("items: back", lambda: tap("Back"))

    # The image form: confidence slider, search area, and a second saved image.
    other = png_bytes(80, 50)
    script = bundle_script("Img forms")
    script["templates"]["t2"] = {"file": "t2.png", "w": 80, "h": 50, "refDensity": 420}
    verify("items: two-image bundle imported", import_bytes(make_bundle(script, {"t1": png_bytes(), "t2": other})).startswith("ok"), "import failed")

    def image_pass(label, edit):
        open_home_script("Img forms")
        step(f"items: {label}: editor", lambda: wait_for("Add an event"))
        step(f"items: {label}: open the event", lambda: tap("Pic", scroll=True))
        step(f"items: {label}: event sheet", lambda: wait_for("Add a condition"))
        step(f"items: {label}: open the image condition", lambda: tap("Image", contains=True, last=True))
        step(f"items: {label}: image form", lambda: wait_for("Match mode"))
        edit()
        step(f"items: {label}: image done", lambda: tap("Done", scroll=True, last=True))
        step(f"items: {label}: event done", lambda: tap("Done", scroll=True, last=True))
        step(f"items: {label}: save", lambda: tap("Save", scroll=True))
        step(f"items: {label}: saved", lambda: wait_for("Saved"))
        step(f"items: {label}: back", lambda: tap("Back"))
        found = pick(dump_scripts(), "smart", "Img forms")
        return found[0]["events"][0]["when"]["items"][0] if len(found) == 1 else {}

    def first_edit():
        step("items: pick the second saved image", lambda: tap("t2"))
        step("items: slider to the top", lambda: slider_drag(True))
        shot("items_slider_top")
        scroll_down()
        step("items: search area left 25", lambda: type_field("Left", "25"))

    cond = image_pass("first", first_edit)
    log("image condition after the first pass: " + json.dumps(cond))
    verify("items: the second image is selected", cond.get("template") == "t2", cond)
    verify("items: the slider reaches the top of its range", 0.97 <= cond.get("confidence", 0) <= 0.98, cond.get("confidence"))
    verify("items: search area left is 25, the rest unchanged", cond.get("region") == [25, 1600, 1080, 2400], cond.get("region"))
    cond = image_pass("second", lambda: step("items: slider to the bottom", lambda: slider_drag(False)))
    verify("items: the slider reaches the bottom of its range", 0.59 <= cond.get("confidence", 0) <= 0.61, cond.get("confidence"))
    verify("items: the second pass kept the image and area", cond.get("template") == "t2" and cond.get("region") == [25, 1600, 1080, 2400], cond)

    # Colour tolerance and Not, and the counter manager.
    step("items: home", lambda: wait_for("Quick scenario"))
    step("items: new smart script", lambda: tap("New Smart script"))
    step("items: smart editor", lambda: wait_for("Add an event"))
    step("items: script name", lambda: type_field("Name", "Tol forms"))
    step("items: open counters", lambda: tap("Counters", scroll=True))
    step("items: add a counter", lambda: tap("Add a counter"))
    step("items: counter shown", lambda: wait_for("Starts at"))
    step("items: counter name", lambda: type_field("Name", "Collected", last=True))
    step("items: counter start 7", lambda: type_field("Starts at", "7"))
    step("items: add a second counter", lambda: tap("Add a counter"))
    time.sleep(1)
    step("items: remove the second counter", lambda: tap("Remove counter", scroll=True, last=True))
    shot("items_counters")
    step("items: counters done", lambda: tap("Done", scroll=True, last=True))

    def colour_event(name, edited):
        step(f"items: add event {name}", lambda: tap("Add an event", scroll=True))
        step(f"items: event {name} sheet", lambda: wait_for("Add a condition"))
        step(f"items: event {name} name", lambda: type_field("Event name", name))
        step(f"items: event {name} add colour", lambda: tap("Add a condition"))
        step(f"items: event {name} kinds", lambda: wait_for("What should it look for?"))
        step(f"items: event {name} pick colour", lambda: tap("Colour"))
        step(f"items: event {name} colour form", lambda: wait_for("Colour (hex)"))
        step(f"items: event {name} hex", lambda: type_field("Colour (hex)", "00FF00"))
        if edited:
            step("items: tolerance up", lambda: tap("Increase", last=True))
            step("items: tolerance up again", lambda: tap("Increase", last=True))
            scroll_down()
            step("items: colour Not on", lambda: tap_row_end("Not (true when it is NOT found)"))
        step(f"items: event {name} colour done", lambda: tap("Done", scroll=True, last=True))
        step(f"items: event {name} done", lambda: tap("Done", scroll=True, last=True))

    colour_event("A", True)
    colour_event("B", False)
    step("items: save the tolerance script", lambda: tap("Save", scroll=True))
    step("items: tolerance script saved", lambda: wait_for("Saved"))
    tol = pick(dump_scripts(), "smart", "Tol forms")
    verify("items: tolerance script stored once", len(tol) == 1, f"{len(tol)} found")
    if len(tol) == 1:
        counters = tol[0].get("counters", [])
        verify("items: one counter named Collected starting at 7, the second removed", len(counters) == 1 and counters[0].get("name") == "Collected" and counters[0].get("start") == 7, counters)
        colours = [c for e in tol[0].get("events", []) for c in e["when"]["items"] if c.get("type") == "color"]
        log("colour conditions: " + json.dumps(colours))
        verify("items: two colour conditions", len(colours) == 2, colours)
        if len(colours) == 2:
            verify("items: tolerance went up on the edited one only", colours[0].get("tolerance", 0) > colours[1].get("tolerance", 0), colours)
            verify("items: Not is on for the edited one only", colours[0].get("negate") is True and colours[1].get("negate") is not True, colours)
            verify("items: the hex was stored", str(colours[0].get("rgb", "")).lower() == "#00ff00", colours[0])
    step("items: back", lambda: tap("Back"))


def set_look(dark, scale):
    adb("shell", "cmd", "uimode", "night", "yes" if dark else "no")
    adb("shell", "settings", "put", "system", "font_scale", str(scale))
    time.sleep(4)


def on_home():
    """Home is the screen with the Quick scenario row and no Back button; the wizard has the same words as a title."""
    nodes = dump()
    return bool(find("Quick scenario", nodes=nodes)) and not find("Back", nodes=nodes) \
        and not find("Choose a .json or .nega file", nodes=nodes)


def go_home():
    for _ in range(7):
        if on_home():
            return True
        if find("Discard your changes?"):
            tap("Discard", last=True)
        else:
            adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1.2)
    return on_home()


def look_check(label, dark):
    """Screenshot plus automatic checks: nothing sticks out sideways, text keeps a readable contrast against what is
    drawn behind it, and a dark look really is dark."""
    path = shot(label)
    try:
        from PIL import Image
    except ImportError:
        verify(f"look: {label}: the image library is available", False, "Pillow is missing")
        return
    img = Image.open(path).convert("RGB")
    width, height = img.size
    px = img.load()

    def luminance(rgb):
        def lin(c):
            c /= 255
            return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4
        return 0.2126 * lin(rgb[0]) + 0.7152 * lin(rgb[1]) + 0.0722 * lin(rgb[2])

    sample = [luminance(px[x, y]) for x in range(0, width, 40) for y in range(200, height - 200, 40)]
    mean = sum(sample) / len(sample)
    if dark:
        verify(f"look: {label}: the screen is dark", mean < 0.25, round(mean, 3))
    sideways, faint = [], []
    for n in dump():
        text = (n.get("text") or "").strip()
        if not text or re.fullmatch(r"\d{1,2}:\d{2}", text):
            continue
        left, top, right, bottom = n["box"]
        if left < -2 or right > width + 2:
            sideways.append((text[:30], left, right))
        if right - left < 24 or bottom - top < 24 or top < 0 or bottom > height or left < 0 or right > width:
            continue
        inner = [luminance(px[x, y]) for x in range(left + 4, right - 4, 2) for y in range(top + 4, bottom - 4, 2)]
        if not inner:
            continue
        ratio = (max(inner) + 0.05) / (min(inner) + 0.05)
        if ratio < 3.0:
            faint.append((text[:30], round(ratio, 2)))
    verify(f"look: {label}: no text sticks out sideways", not sideways, sideways[:5])
    verify(f"look: {label}: every text keeps a contrast of at least 3", not faint, faint[:6])


def look_tour(tag, dark):
    """The built screens, one after another, each checked."""
    go_home()
    look_check(f"{tag}_home", dark)
    scroll_down()
    look_check(f"{tag}_home_bottom", dark)
    tap("Import a script", scroll=True)
    time.sleep(1.5)
    look_check(f"{tag}_import_sheet", dark)
    go_home()
    tap("Quick scenario")
    time.sleep(1.5)
    look_check(f"{tag}_wizard", dark)
    go_home()
    tap("Look simple", scroll=True)
    time.sleep(2)
    look_check(f"{tag}_simple_editor", dark)
    tap("Tap at", contains=True, scroll=True)
    time.sleep(1.5)
    look_check(f"{tag}_step_sheet", dark)
    go_home()
    tap("Look smart", scroll=True)
    time.sleep(2)
    look_check(f"{tag}_smart_editor", dark)
    tap("e1", scroll=True)
    time.sleep(1.5)
    look_check(f"{tag}_event_sheet", dark)
    tap("Image", contains=True, last=True)
    time.sleep(1.5)
    look_check(f"{tag}_image_form", dark)
    scroll_down()
    look_check(f"{tag}_image_form_bottom", dark)
    go_home()
    tap("Detection lab", scroll=True)
    time.sleep(2)
    look_check(f"{tag}_lab", dark)
    go_home()


def current_pid():
    return adb("shell", "pidof", PKG).strip()


def look_test():
    """Dark mode and 200% font over every built screen, then rotation and process death in the editor."""
    simple = {"schema": 1, "name": "Look simple", "mode": "simple", "screen": {"w": 1080, "h": 2400, "density": 420},
              "run": {"loops": 1, "globalTimerMs": 0, "startDelayMs": 0, "countdownSec": 3},
              "steps": [{"type": "tap", "x": 540, "y": 1200, "holdMs": 40, "intervalMs": 100, "jitterPx": 0},
                        {"type": "wait", "ms": 1000},
                        {"type": "swipe", "from": [100, 200], "to": [300, 400], "durationMs": 400, "intervalMs": 500}]}
    smart = json.load(open(FIXTURE))
    smart["name"] = "Look smart"
    verify("look: scripts imported", import_bytes(json.dumps(simple).encode()).startswith("ok") and import_bytes(json.dumps(smart).encode()).startswith("ok"), "import failed")
    step("look: home", lambda: wait_for("Quick scenario"))
    for tag, dark, scale in (("dark", True, 1.0), ("large", False, 2.0), ("darklarge", True, 2.0)):
        set_look(dark, scale)
        look_tour(tag, dark)
    set_look(False, 1.0)
    adb("shell", "cmd", "uimode", "night", "auto")

    # Rotation: a typed name and an open sheet must survive turning the phone.
    go_home()
    tap("Look simple", scroll=True)
    step("rotate: editor", lambda: wait_for("Search rate"))
    step("rotate: type a name", lambda: type_field("Name", "Rot test"))
    step("rotate: open the step sheet", lambda: tap("Tap at", contains=True, scroll=True))
    step("rotate: the sheet is open", lambda: wait_for("Interval (ms)"))
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(4)
    look_check("rotate_landscape_sheet", False)
    verify("rotate: the open step sheet survives turning to landscape", find("Interval (ms)") is not None, "sheet lost")
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    time.sleep(4)
    look_check("rotate_back_to_portrait", False)
    verify("rotate: the open step sheet survives turning back", find("Interval (ms)") is not None, "sheet lost")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1.5)
    verify("rotate: closing the sheet shows the editor with the typed name", find("Rot test") is not None, "name lost")
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "1")

    # Process death: unsaved typing, app sent away and killed, then brought back. The app is started afresh the way a
    # launcher starts it, so the system's record of the task matches what a launcher tap later resumes.
    adb("shell", "am", "force-stop", PKG)
    time.sleep(2)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)
    go_home()
    tap("Look simple", scroll=True)
    step("death: editor", lambda: wait_for("Search rate"))
    step("death: type a name", lambda: type_field("Name", "Proc test"))
    before = current_pid()
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    stopped = [l.strip() for l in adb("shell", "dumpsys", "activity", "activities").splitlines() if "haveState" in l and "autoclickernega" in l]
    log("before the kill, the system's record of our activity: " + " | ".join(stopped[:3]))
    adb("shell", "run-as", PKG, "kill", "-9", before)
    time.sleep(3)
    verify("death: the process really died", current_pid() != before and not current_pid(), (before, current_pid()))
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)
    shot("death_after_restore")
    verify("death: the editor is open again", find("Search rate") is not None, "not on the editor")
    verify("death: the unsaved name was restored", find("Proc test") is not None, "name lost")
    shot("death_restored_editor")
    restore_lines = [l.split("NegaRestore", 1)[-1].strip() for l in adb("logcat", "-d", "-s", "NegaRestore:I").splitlines() if "NegaRestore" in l]
    log("restore lines: " + " | ".join(restore_lines[-3:]))
    stored = dump_scripts()
    verify("death: the restored name was not saved by itself", not pick(stored, "simple", "Proc test"), "saved without being asked")
    verify("death: the stored script is still the original", len(pick(stored, "simple", "Look simple")) == 1, "storage changed")
    step("death: save the restored edit", lambda: tap("Save", scroll=True))
    step("death: saved banner", lambda: wait_for("Saved"))
    after = dump_scripts()
    renamed = pick(after, "simple", "Proc test")
    verify("death: the restored edit saves under the restored name", len(renamed) == 1 and len(renamed[0].get("steps", [])) == 3, f"{len(renamed)} found")
    verify("death: the old name is gone, so it was an edit not a copy", not pick(after, "simple", "Look simple"), "old name still stored")
    step("death: back goes to Home, not out of the app", lambda: tap("Back"))
    step("death: home after restoring", lambda: wait_for("Quick scenario"))
    verify("death: the stack held Home under the editor", on_home(), "not on Home")

    # The system destroying the screen when it is left ("don't keep activities") rebuilds it from saved state, the same
    # path a process death takes, and can be driven reliably.
    adb("shell", "settings", "put", "global", "always_finish_activities", "1")
    go_home()
    opener = "Proc test" if find("Proc test") else "Look simple"
    tap(opener, scroll=True)
    step("destroyed: editor", lambda: wait_for("Search rate"))
    step("destroyed: type a new name", lambda: type_field("Name", "Destroyed test"))
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(3)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)
    shot("destroyed_after_return")
    adb("shell", "settings", "put", "global", "always_finish_activities", "0")
    log("restore lines after destroy: " + " | ".join([l.split("NegaRestore", 1)[-1].strip() for l in adb("logcat", "-d", "-s", "NegaRestore:I").splitlines() if "NegaRestore" in l][-4:]))
    verify("destroyed: the editor is open again", find("Search rate") is not None, "not on the editor")
    verify("destroyed: the unsaved name was restored", find("Destroyed test") is not None, "name lost")
    go_home()

    # Killed while only Home is open: it comes back on Home.
    before = current_pid()
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    adb("shell", "run-as", PKG, "kill", "-9", before)
    time.sleep(3)
    verify("death: the process died again", current_pid() != before and not current_pid(), (before, current_pid()))
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)
    verify("death: killed on Home it comes back on Home", on_home(), "not on Home")
    verify("death: the script list is intact", find("Proc test", nodes=dump()) is not None and find("Look smart", nodes=dump()) is not None, "a script is missing")


def forms_stage_one():
    """One event built entirely through the editor forms: three condition kinds, OR, the 3-condition limit, and four
    action kinds, saved and read back."""
    step("forms: new smart script", lambda: tap("New Smart script"))
    step("forms: editor shows", lambda: wait_for("Add an event"))
    step("forms: script name", lambda: type_field("Name", "Forms"))
    step("forms: open counters", lambda: tap("Counters", scroll=True))
    step("forms: add a counter", lambda: tap("Add a counter"))
    step("forms: counter added", lambda: wait_for("Counter 1", contains=True))
    step("forms: counters done", lambda: tap("Done", last=True))
    step("forms: add an event", lambda: tap("Add an event", scroll=True))
    step("forms: event sheet", lambda: wait_for("Add a condition"))
    step("forms: event name", lambda: type_field("Event name", "Forms event"))
    verify("forms: no operator toggle with one condition", find("Any of these") is None, "toggle shown with 1 condition")
    shot("forms_event_start")

    step("forms: open the default timer", lambda: tap("Time >= 1 s", contains=True))
    step("forms: timer form", lambda: wait_for("Wait (ms)"))
    step("forms: timer wait 2500", lambda: type_field("Wait (ms)", "2500"))
    shot("forms_timer")
    step("forms: timer done", lambda: tap("Done", last=True))

    step("forms: add a colour condition", lambda: tap("Add a condition"))
    step("forms: condition kinds", lambda: wait_for("What should it look for?"))
    step("forms: pick colour", lambda: tap("Colour"))
    step("forms: colour form", lambda: wait_for("Colour (hex)"))
    step("forms: colour x", lambda: type_field("X", "300"))
    step("forms: colour y", lambda: type_field("Y", "500"))
    step("forms: colour hex", lambda: type_field("Colour (hex)", "FF8800"))
    shot("forms_colour")
    step("forms: colour done", lambda: tap("Done", last=True))
    step("forms: operator toggle appears with two conditions", lambda: wait_for("Any of these"))
    step("forms: operator Any of these", lambda: tap("Any of these"))

    step("forms: add a counter condition", lambda: tap("Add a condition"))
    step("forms: condition kinds again", lambda: wait_for("What should it look for?"))
    step("forms: pick counter", lambda: tap("Counter", last=True))
    step("forms: counter form", lambda: wait_for("Compare"))
    step("forms: choose the counter", lambda: tap("Counter 1"))
    step("forms: counter value 5", lambda: type_field("Value", "5"))
    shot("forms_counter")
    step("forms: counter condition done", lambda: tap("Done", last=True))
    step("forms: back on the event sheet", lambda: wait_for("Add a condition"))
    time.sleep(1)
    shot("forms_three_conditions")
    tap("Add a condition", scroll=True)
    time.sleep(1.5)
    verify("forms: the disabled 4th add opens nothing", find("What should it look for?") is None, "kinds sheet opened")
    scroll_down()
    verify("forms: the limit is explained", find("An event holds at most 3 conditions.") is not None, "no limit text")
    shot("forms_limit")

    step("forms: add a tap action", lambda: tap("Add an action", scroll=True))
    step("forms: action kinds", lambda: wait_for("What should it do?"))
    step("forms: pick tap", lambda: tap("Tap"))
    step("forms: tap x", lambda: type_field("X", "100"))
    step("forms: tap y", lambda: type_field("Y", "200"))
    step("forms: tap done", lambda: tap("Done", last=True))
    step("forms: add a wait action", lambda: tap("Add an action", scroll=True))
    step("forms: pick wait", lambda: tap("Wait", last=True))
    step("forms: wait 700", lambda: type_field("Wait (ms)", "700"))
    step("forms: wait done", lambda: tap("Done", last=True))
    step("forms: add a counter action", lambda: tap("Add an action", scroll=True))
    step("forms: pick change a counter", lambda: tap("Change a counter"))
    step("forms: counter action value", lambda: type_field("Value", "2"))
    shot("forms_counter_action")
    step("forms: counter action done", lambda: tap("Done", last=True))
    step("forms: add a stop action", lambda: tap("Add an action", scroll=True))
    step("forms: pick stop", lambda: tap("Stop the run"))
    step("forms: stop done", lambda: tap("Done", last=True))
    shot("forms_event_filled")
    step("forms: event done", lambda: tap("Done", scroll=True, last=True))
    step("forms: save", lambda: tap("Save", scroll=True))
    step("forms: saved banner", lambda: wait_for("Saved"))

    found = pick(dump_scripts(), "smart", "Forms")
    verify("forms: script stored once", len(found) == 1, f"{len(found)} found")
    if len(found) != 1:
        return
    script = found[0]
    verify("forms: one counter exists", len(script.get("counters", [])) == 1, script.get("counters"))
    events = script.get("events", [])
    verify("forms: one event named as typed", len(events) == 1 and events[0].get("name") == "Forms event", events)
    if len(events) != 1:
        return
    when = events[0].get("when", {})
    items = when.get("items", [])
    verify("forms: Any of these stored as OR", when.get("op") == "OR", when)
    verify("forms: three conditions of the chosen kinds", [i.get("type") for i in items] == ["timer", "color", "counter"], items)
    if len(items) == 3:
        verify("forms: timer wait is 2500", items[0].get("ms") == 2500, items[0])
        verify("forms: colour spot is 300, 500", items[1].get("x") == 300 and items[1].get("y") == 500, items[1])
        verify("forms: colour is FF8800", "FF8800" in str(items[1].get("rgb", "")).upper(), items[1])
        counters = script.get("counters", [])
        verify("forms: counter condition uses the counter and value 5", counters and items[2].get("id") == counters[0].get("id") and items[2].get("value") == 5, (items[2], counters))
    actions = events[0].get("do", [])
    verify("forms: four actions of the chosen kinds", [a.get("type") for a in actions] == ["tap", "wait", "counter", "stop"], actions)
    if len(actions) == 4:
        verify("forms: tap is at 100, 200", actions[0].get("x") == 100 and actions[0].get("y") == 200, actions[0])
        verify("forms: wait is 700", actions[1].get("ms") == 700, actions[1])
        verify("forms: counter action adds 2", actions[2].get("value") == 2, actions[2])


def record_test():
    """Records a tap and a swipe over Android Settings and checks each reached the app underneath as well."""
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(4)
    shot("record_settings_before")
    bcast("nega.RECORD_START")
    time.sleep(3)
    log("record start: " + "; ".join(line for line in lab_lines().splitlines() if "record start:" in line)[-200:])
    shot("record_on")
    adb("shell", "input", "tap", "540", "884")
    time.sleep(4)
    shot("record_after_tap")
    adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
    time.sleep(4)
    shot("record_after_swipe")
    bcast("nega.RECORD_STOP")
    time.sleep(3)
    stop = [line.split("NegaLab:")[-1].strip() for line in lab_lines().splitlines() if "record stop:" in line or "record draft:" in line]
    log("record result: " + " || ".join(stop)[-900:])
    shot("record_stopped")


TAP_SCRIPT = (
    '{"schema":1,"name":"emu tap","mode":"simple","screen":{"w":1080,"h":2400,"density":420},'
    '"run":{"loops":1,"globalTimerMs":0,"startDelayMs":0,"countdownSec":0},'
    '"steps":[{"type":"tap","x":540,"y":884,"holdMs":40,"intervalMs":100,"jitterPx":0}]}'
)


def heap_dump_during_repeat():
    """Starts the repeat test, takes a heap dump 28 seconds in, and prints what fills the heap."""
    before = lab_lines()
    already = before.count("done: Repeat test")
    bcast("nega.LAB_REPEAT")
    time.sleep(20)
    pid = adb("shell", "pidof", PKG).strip()
    log(f"app pid {pid}")
    adb("shell", "touch", "/data/local/tmp/h.hprof")
    adb("shell", "chmod", "666", "/data/local/tmp/h.hprof")
    adb("shell", "am", "dumpheap", pid, "/data/local/tmp/h.hprof")
    last = -1
    for _ in range(40):
        time.sleep(3)
        size = adb("shell", "stat", "-c", "%s", "/data/local/tmp/h.hprof").strip()
        if size == last and size not in ("", "0"):
            break
        last = size
    adb("pull", "/data/local/tmp/h.hprof", "/tmp/h.hprof")
    result = subprocess.run(
        ["python3", "scripts/hprof_referrers.py", "/tmp/h.hprof", "2592000", "8"], capture_output=True, text=True, timeout=1500
    )
    log("heap dump size " + str(last) + "\n" + result.stdout + result.stderr[-600:])
    finished = wait_log("done: Repeat test", 900, already)
    log(f"{'PASS' if finished else 'FAIL'}  repeat test")
    after = lab_lines()
    log("\n".join(line.split("NegaLab:")[-1].strip() for line in after[len(before):].splitlines() if "NegaLab" in line))


def background_repeat():
    """The same repeat test with the app in the background, in a fresh process, so no screen is redrawing."""
    log("---- experiment: repeat test with the app in the background ----")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "settings", "put", "secure", "enabled_accessibility_services", SERVICE)
    adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
    time.sleep(10)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    lab_command(
        "background reference", "nega.LAB_REFERENCE_BOX", "done: Capture reference region", 60,
        "--ei", "l", "100", "--ei", "t", "120", "--ei", "r", "700", "--ei", "b", "300",
    )
    lab_command("background frame", "nega.LAB_FRAME", "done: Capture test frame", 60)
    heap_dump_during_repeat()


def main():
    log(adb("shell", "getprop", "ro.build.version.release").strip() + " / " + adb("shell", "wm", "size").strip())
    log(adb("install", "-r", "-g", APK).strip())
    # A busy CI runner makes the emulator's own launcher hang again and again. Its "isn't responding" dialog steals
    # focus from the app under test, so system error dialogs are switched off for the run.
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    adb("shell", "am", "force-stop", PKG)
    adb("logcat", "-c")
    adb("shell", "am", "start", "-n", MAIN)

    # Screens that need no service: read with uiautomator.
    step("welcome shows", lambda: wait_for("Continue", 40))
    shot("welcome")
    step("continue", lambda: tap("Continue"))
    step("disclosure shows", lambda: wait_for("Agree and continue"))
    shot("disclosure")
    step("agree", lambda: tap("Agree and continue"))
    step("enable step shows", lambda: wait_for("Open accessibility settings"))
    shot("enable_step")
    step("later", lambda: tap("I'll do this later"))
    step("home shows", lambda: wait_for("Open floating panel"))
    shot("home_service_off")
    if os.environ.get("EMU_RUN_ONLY") == "1":
        run_tests()
        return
    if os.environ.get("EMU_SERVICE_ONLY") == "1":
        service_tests()
        return
    if os.environ.get("EMU_PICKER_ONLY") == "1":
        file_picker_test()
        return
    if os.environ.get("EMU_ITEMS_ONLY") == "1":
        editor_items_test()
        return
    if os.environ.get("EMU_LOOK_ONLY") == "1":
        look_test()
        return
    if os.environ.get("EMU_TYPING_ONLY") == "1":
        typing_test()
        return
    # The Simple editor: a new script with a tap and a wait, saved, then found on Home.
    step("new script row", lambda: tap("New script"))
    step("editor shows", lambda: wait_for("Add a step"))
    shot("editor_empty")
    step("add step 1", lambda: tap("Add a step"))
    step("kind sheet", lambda: wait_for("What should it do?"))
    shot("kind_sheet")
    step("pick tap", lambda: tap("Tap"))
    step("tap step listed", lambda: wait_for("Tap at", contains=True))
    step("add step 2", lambda: tap("Add a step"))
    step("kind sheet again", lambda: wait_for("What should it do?"))
    step("pick wait", lambda: tap("Wait"))
    step("wait step listed", lambda: wait_for("Wait 1 s"))
    shot("editor_two_steps")
    step("open the start-in sheet", lambda: tap("Start in"))
    step("start-in sheet shows", lambda: wait_for("Start now"))
    shot("start_in_sheet")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    step("save", lambda: tap("Save"))
    step("saved banner", lambda: wait_for("Saved"))
    shot("editor_saved_banner")
    shot("editor_saved")
    step("back to home", lambda: tap("Back"))
    step("script listed on home", lambda: wait_for("2 steps", contains=True))
    shot("home_with_script")
    verify_simple()

    # The Smart editor: one event with a timer condition and a stop action, saved, then found on Home.
    step("new smart row", lambda: tap("New Smart script"))
    step("smart editor shows", lambda: wait_for("Add an event"))
    shot("smart_empty")
    step("add event", lambda: tap("Add an event"))
    step("event sheet shows", lambda: wait_for("Add a condition"))
    shot("event_sheet_empty")
    step("add condition", lambda: tap("Add a condition"))
    step("condition kinds", lambda: wait_for("What should it look for?"))
    shot("condition_kinds")
    step("pick timer", lambda: tap("Timer"))
    step("timer form shows", lambda: wait_for("Time since"))
    shot("condition_timer_form")
    step("condition done", lambda: tap("Done", last=True))
    step("event sheet with condition", lambda: wait_for("Time >= 1 s", contains=True))
    step("add action", lambda: tap("Add an action", scroll=True))
    step("action kinds", lambda: wait_for("What should it do?"))
    shot("action_kinds")
    step("pick stop", lambda: tap("Stop the run"))
    step("action done", lambda: tap("Done", last=True))
    shot("event_sheet_filled")
    step("event done", lambda: tap("Done", scroll=True, last=True))
    step("event listed", lambda: wait_for("2 conditions", contains=True))
    shot("smart_one_event")
    step("smart save", lambda: tap("Save"))
    step("smart saved banner", lambda: wait_for("Saved"))
    step("smart back to home", lambda: tap("Back"))
    step("smart listed on home", lambda: wait_for("1 event", contains=True))
    shot("home_with_smart")
    verify_smart()

    # Import by pasting text, then export the pasted script.
    pasted = (
        '{"schema":1,"name":"Pasted","mode":"simple","screen":{"w":1080,"h":2400,"density":420},'
        '"steps":[{"type":"tap","x":10,"y":20}]}'
    )
    step("open import sheet", lambda: tap("Import a script"))
    step("import sheet shows", lambda: wait_for("Import pasted text"))
    shot("import_sheet")
    step("focus paste field", lambda: tap("Paste the JSON of a script") or tap("Or paste script text"))
    time.sleep(1)
    for start in range(0, len(pasted), 10):
        adb("shell", "input", "text", "'" + pasted[start : start + 10] + "'")
        time.sleep(0.4)
    time.sleep(1)
    shot("import_sheet_typed")
    step("import pasted text", lambda: tap("Import pasted text"))
    step("pasted import banner", lambda: wait_for("Imported Pasted", contains=True) or wait_for("Pasted", contains=True))
    shot("home_after_paste")
    verify_pasted()
    step("open pasted script", lambda: tap("Pasted"))
    step("pasted editor shows", lambda: wait_for("Name"))
    step("tap export", lambda: tap("Export", scroll=True))
    step("share sheet shows", lambda: wait_for("Pasted.json", contains=True))
    shot("share_sheet")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(2)
    step("back from pasted editor", lambda: tap("Back"))
    step("home again", lambda: wait_for("Quick scenario"))

    # A saved Smart script opens again from Home.
    step("open smart script", lambda: tap("1 event", contains=True))
    step("smart script reopens", lambda: wait_for("Event 1"))
    shot("smart_reopened")
    step("back from smart script", lambda: tap("Back"))
    step("home after smart", lambda: wait_for("Quick scenario"))

    # The Quick Scenario wizard, with the text scenario, which needs no accessibility service.
    step("open wizard", lambda: tap("Quick scenario"))
    step("wizard choices", lambda: wait_for("What should it do?"))
    shot("wizard_choices")
    step("choose text scenario", lambda: tap("Tap when this text appears"))
    step("text step shows", lambda: wait_for("Text to look for"))
    step("focus text field", lambda: tap("The words as they appear on screen"))
    time.sleep(1)
    adb("shell", "input", "text", "Collect")
    time.sleep(1)
    shot("wizard_text")
    step("save scenario", lambda: tap("Save scenario"))
    step("scenario saved", lambda: wait_for("Scenario saved"))
    shot("wizard_saved")
    step("wizard done", lambda: tap("Done"))
    step("scenario on home", lambda: wait_for("Tap when text appears"))
    shot("home_with_scenario")
    verify_wizard_text()
    controls()
    fixture_edit_test()
    forms_stage_one()
    simple_edit_test()
    gesture_forms_test()
    smart_forms_test()
    import_export_test()
    file_picker_test()
    if os.environ.get("EMU_EDITOR_ONLY") == "1":
        log("editor-only run: stopping before the lab")
        return
    for _ in range(6):
        scroll_up()
    step("open lab", lambda: tap("Detection lab", scroll=True))
    step("lab shows", lambda: wait_for("Capture reference image"))
    shot("lab_service_off")

    # Switch the service on. From here on uiautomator is not used, because it would suspend the service.
    log(adb("shell", "settings", "put", "secure", "enabled_accessibility_services", SERVICE).strip())
    adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
    time.sleep(8)
    bound = [line.strip() for line in adb("shell", "dumpsys", "accessibility").splitlines() if "zdmgold" in line]
    log("accessibility dump lines mentioning the app: " + repr(bound[:6]))
    shot("lab_service_on")
    if os.environ.get("EMU_RECORD_ONLY") == "1":
        bcast("nega.PANEL")
        time.sleep(3)
        record_test()
        return

    # Detection lab, headless. The reference is the title bar, which does not move.
    lab_command(
        "reference region", "nega.LAB_REFERENCE_BOX", "done: Capture reference region", 60,
        "--ei", "l", "100", "--ei", "t", "120", "--ei", "r", "700", "--ei", "b", "300",
    )
    lab_command("test frame", "nega.LAB_FRAME", "done: Capture test frame", 60)
    lab_command("match", "nega.LAB_MATCH", "done: Match", 90)
    lab_command("leak probe 1", "nega.LAB_LEAK", "done: Leak probe", 120)
    shot("lab_after_match")
    lab_command("rate probe", "nega.LAB_RATE", "done: Capture rate probe", 300)
    lab_command("repeat test", "nega.LAB_REPEAT", "done: Repeat test", 900)
    lab_command("leak probe 2", "nega.LAB_LEAK", "done: Leak probe", 120)
    shot("lab_after_repeat")

    # The quick test on a screen that stays still (Android Settings): no crop, the lab picks its own patch.
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(4)
    lab_command("quick test on Settings", "nega.LAB_QUICK", "done: Quick test", 300)

    # The floating panel and a real run over another app (Android Settings).
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(4)
    shot("settings_before")
    bcast("nega.PANEL")
    time.sleep(3)
    log("panel: " + "; ".join(line for line in lab_lines().splitlines() if "panel:" in line)[-300:])
    shot("panel_over_settings")
    bcast("nega.RUN", "--es", "json", "'" + TAP_SCRIPT + "'")
    time.sleep(4)
    log("run: " + "; ".join(line for line in lab_lines().splitlines() if "run:" in line)[-300:])
    shot("after_run_tap")
    record_test()

    # The crop overlay: opened by the lab, dragged over part of Home, confirmed with the check button at the bottom
    # right (56 dp wide, 24 dp from the right edge, 48 dp from the bottom, at 2.625 px per dp), then the same
    # screen is captured and matched. The reference must be found where it was cut.
    adb("shell", "am", "start", "-n", MAIN)
    time.sleep(4)
    shot("home_before_crop")
    before = lab_lines()
    bcast("nega.LAB_CROP")
    time.sleep(2)
    tap_capture("lab")
    time.sleep(4)
    shot("crop_overlay")
    adb("shell", "input", "swipe", "150", "700", "650", "1100", "600")
    time.sleep(1)
    shot("crop_after_drag")
    adb("shell", "input", "tap", "943", "2200")
    time.sleep(3)
    shot("crop_after_confirm")
    finished = wait_log("done: Capture reference |", 30, before.count("done: Capture reference |"))
    log(f"{'PASS' if finished else 'FAIL'}  crop confirmed")
    after = lab_lines()
    log("\n".join(line.split("NegaLab:")[-1].strip() for line in after[len(before):].splitlines() if "NegaLab" in line))
    lab_command("test frame after crop", "nega.LAB_FRAME", "done: Capture test frame", 60)
    lab_command("match after crop", "nega.LAB_MATCH", "done: Match", 90)

    with open(os.path.join(OUT, "logcat.txt"), "w", encoding="utf-8") as handle:
        handle.write(adb("logcat", "-d", "-b", "all", "-v", "time", "*:W"))
    crashes = [line for line in adb("logcat", "-d", "-b", "all", "*:E").splitlines() if "FATAL" in line or PKG in line or "Lab" in line]
    log(f"fatal or app error lines: {len(crashes)}")
    for line in crashes[:30]:
        log(line)


if __name__ == "__main__":
    try:
        main()
    except Exception:  # noqa: BLE001 - keep the error in the published results
        import traceback

        log("HARNESS ERROR\n" + traceback.format_exc())
        sys.exit(1)
