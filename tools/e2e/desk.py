#!/usr/bin/env python3
"""A hand on the emulator that up.sh started: a Bluetooth keyboard, a mouse and a finger on the phone.

    tools/e2e/desk.py play keyboard open:field open:topcase tap type:hello press:ctrl+a state
    tools/e2e/desk.py shot /tmp/desk        the phone and the monitor, as PNGs
    tools/e2e/desk.py check [words]         what a person does with a real keyboard and mouse, checked; exits 1 on a failure

Steps: keyboard, mouse, unplug:keyboard, on (Topcase's service), open:field|topcase, stop:field|topcase, home, dock,
tap[:x,y] (a finger on the phone), button:switch|left|center|right (Topcase's), touch:x,y and click:x,y (on the monitor),
type:text, press:ctrl+a, phone:keycode, sh:command, wait:seconds, clear (the field's log), shot:path, looks (what Topcase
shows), field (where its window is), state (where keys go, and what reached the field).

The keyboard and the mouse are made in /dev/uinput, so they come in where real ones do, through the system keyboard and
input focus. `adb shell input` does not: it picks a display itself.
"""
import json, os, re, subprocess, sys, time

ADB = [os.path.join(os.environ["ANDROID_HOME"], "platform-tools/adb"), "-s", f"emulator-{os.environ.get('E2E_PORT', '5580')}"]
TOPCASE, FIELD = "com.omarchehab.topcase", "com.omarchehab.topcase.field"
LETTERS = {c: f"KEY_{c.upper()}" for c in "abcdefghijklmnopqrstuvwxyz0123456789"} | {" ": "KEY_SPACE"}
SIDE = {"ctrl": "leftctrl", "alt": "leftalt", "shift": "leftshift", "meta": "leftmeta"}
NAMED = ["KEY_ESC", "KEY_ENTER", "KEY_TAB", "KEY_BACKSPACE", "KEY_LEFTCTRL", "KEY_LEFTALT", "KEY_LEFTSHIFT", "KEY_LEFTMETA",
         "KEY_UP", "KEY_DOWN", "KEY_LEFT", "KEY_RIGHT", "KEY_DOT", "KEY_COMMA", "KEY_MINUS", "KEY_SLASH"]


def sh(command, check=False):  # dumpsys and logcat may say 1 though they worked
    return subprocess.run(ADB + ["shell", command], capture_output=True, text=True, check=check, timeout=30).stdout


class Device:
    """Something connected over Bluetooth. It is gone when [close] is called or the program ends."""

    def __init__(self, n, name, setup):
        self.n = n
        self.p = subprocess.Popen(ADB + ["shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, text=True)
        self.send(command="register", name=name, vid=0x1209, pid=0x7000 + n, bus="bluetooth",
                  configuration=[{"type": t, "data": d} for t, d in setup])
        until(lambda: name in sh("dumpsys input"), f"{name} to be seen")
        time.sleep(1.5)  # Topcase looks a second after the last one came

    def send(self, **what):
        self.p.stdin.write(json.dumps({"id": self.n, **what}) + "\n"); self.p.stdin.flush()

    def events(self, *events):
        flat = [x for e in events for x in (*e, "EV_SYN", "SYN_REPORT", 0)]
        self.send(command="inject", events=flat)

    def close(self):
        self.p.stdin.close(); self.p.wait(10)


class Keyboard(Device):
    def __init__(self):
        super().__init__(1, "E2E Keyboard", [("UI_SET_EVBIT", ["EV_KEY"]), ("UI_SET_KEYBIT", [*LETTERS.values(), *NAMED])])

    def press(self, *keys):
        self.events(*[("EV_KEY", k, 1) for k in keys], *[("EV_KEY", k, 0) for k in reversed(keys)])
        time.sleep(0.06)

    def type(self, text):
        for c in text: self.press(LETTERS[c])


class Mouse(Device):
    def __init__(self):
        super().__init__(2, "E2E Mouse", [("UI_SET_EVBIT", ["EV_KEY", "EV_REL"]), ("UI_SET_KEYBIT", ["BTN_LEFT", "BTN_RIGHT"]),
                                          ("UI_SET_RELBIT", ["REL_X", "REL_Y", "REL_WHEEL"])])

    def click(self, x, y):
        """Clicks on the monitor. Android doesn't let a mouse cross to an overlay display, so the click is injected, as
        from a mouse: this one is there for Topcase to see."""
        sh(f"input mouse -d {monitor()} tap {x} {y}"); time.sleep(0.8)


def until(what, name, seconds=10):
    end = time.time() + seconds
    while time.time() < end:
        got = what()
        if got: return got
        time.sleep(0.2)
    raise AssertionError(f"waited {seconds} s for {name}")


def monitor():
    return int(until(lambda: re.findall(r"mDisplayId=([1-9]\d*)", sh("dumpsys display")), "a monitor")[0])


def log(clear=False):
    """What the field has said since it was last cleared."""
    out = [l.split("TopcaseField: ", 1)[1] for l in sh("logcat -d -v brief -s TopcaseField").replace("): ", "): TopcaseField: ").splitlines() if "TopcaseField: " in l]
    if clear: sh("logcat -c")
    return out


def text():
    return next((l[5:] for l in reversed(log()) if l.startswith("text=")), "")


def settled(quiet=2.0, most=12):
    """Waits until the field has said nothing new for a while. The first keys after a start take half a second each."""
    was, since, end = log(), time.time(), time.time() + most
    while time.time() - since < quiet and time.time() < end:
        time.sleep(0.2); now = log()
        if now != was: was, since = now, time.time()


def focus():
    """Which display gets the keys, and which window."""
    w = sh("dumpsys window")
    display = re.search(r"mTopFocusedDisplayId=(\d+)", w)
    return {"display": display and int(display[1]),
            "windows": re.findall(r"mCurrentFocus=(.*)", w)}


def calm():
    """Waits until none of Android's own dialogs has the keys, or what is typed says nothing about Topcase."""
    until(lambda: not re.search(r"mCurrentFocus=.*(Not Responding|ImmersiveMode|not responding)", sh("dumpsys window")), "Android's dialogs to go", 30)


def agree():
    """As if "Agree" was tapped on Topcase's consent card: Topcase uses the service only then."""
    d = f"/data/data/{TOPCASE}/shared_prefs"; p = f"{d}/MainActivity.xml"
    agreed = lambda: 'name="agreed" value="true"' in sh(f"cat {p} 2>/dev/null")
    for _ in range(3):
        if agreed(): return
        sh(f"mkdir -p {d}; [ -f {p} ] || echo '<map></map>' > {p}; sed -i 's#<map */>#<map></map>#; s#</map>#<boolean name=\"agreed\" value=\"true\" /></map>#' {p}; "
           f"u=$(stat -c %u {d}/..); chown -R $u:$u {d}; restorecon -R {d}")
        # Android may have started its service again already, with what was saved before, and that would write it over
        sh(f"am force-stop {TOPCASE}"); time.sleep(1)
    raise AssertionError("Topcase doesn't keep the agreement")


def turn_on():
    """Turns the service on in the settings and agrees to it, as it is after installing. A force stop turns it off."""
    agree()
    name = f"{TOPCASE}/.TopcaseService"
    a = sh("dumpsys accessibility")
    if "label=Topcase" in "".join(re.findall("Bound services:.*", a)) and "Topcase" not in "".join(re.findall("Crashed services:.*", a)): return
    sh(f"settings put secure enabled_accessibility_services ''; sleep 1; settings put secure enabled_accessibility_services {name}; settings put secure accessibility_enabled 1")
    until(lambda: "label=Topcase" in "".join(re.findall("Bound services:.*", sh("dumpsys accessibility"))), "the service")


def start(app, display=0):
    name = f"{TOPCASE}/.MainActivity" if app == "topcase" else f"{FIELD}/.FieldActivity"
    mode = " --windowingMode 1" if display else ""
    # A clear task: a tap on "Tap to turn on" while the service was off left Settings on top of Topcase's, through force stops. New and clear task
    sh(f"am start -W -f 0x10008000 --display {display}{mode} -n {name}"); time.sleep(1); calm()


def tap(x=540, y=900):
    """A finger on the phone. On the trackpad that is a click at Topcase's pointer, which starts in the middle."""
    sh(f"input -d 0 tap {x} {y}"); time.sleep(0.8)


def views():
    """Topcase's views on the phone, as Android lists them: class, visibility (V, I or G), where on the screen and
    the path of classes to them. Reading what they say would take Topcase's accessibility service away for a while."""
    out, at = [], []  # at: the left and top of each ancestor
    lines = sh("dumpsys activity top").split(f"ACTIVITY {TOPCASE}/")[-1].splitlines()
    for line in lines:
        m = re.match(r"( *)([\w.$]+)\{\w+ ([VIG])\S* \S+ (-?\d+),(-?\d+)-(-?\d+),(-?\d+)", line)
        if not m: continue
        depth = len(m[1]); l, t, r, b = map(int, m.groups()[3:])
        while at and at[-1][0] >= depth: at.pop()
        x, y = (at[-1][1], at[-1][2]) if at else (0, 0)
        shown = m[3] if not at or at[-1][3] == "V" else at[-1][3]
        out.append({"cls": m[2].split(".")[-1], "vis": shown, "box": (x + l, y + t, x + r, y + b), "path": [a[4] for a in at]})
        at.append((depth, x + l, y + t, shown, m[2].split(".")[-1]))
    return out


def looks():
    """What the gear left on the phone: the panel, the switch, and where the window buttons are."""
    v = views()
    shown = lambda c: [w for w in v if w["cls"] == c and w["vis"] == "V"]
    panel = "Dock" if shown("DockPanel") else "keyboard" if shown("KeyboardPanel") else "none"
    switch = len([w for w in shown("ImageButton") if w["path"][-1:] == ["MainActivity$Header"]]) == 3
    places = "trackpad" if any(w["path"][-1:] == ["LivingSurface"] for w in shown("WindowButtons")) else "Dock" if shown("WindowButtons") else "none"
    pad = bool(shown("Plate"))
    return {"panel": panel, "switch": switch, "window buttons": places, "trackpad": pad}


def button(name):
    """A finger on one of Topcase's buttons: the switch, or Left, Center or Right where the window buttons are."""
    v = [w for w in views() if w["vis"] == "V" and w["cls"] == "ImageButton"]
    if name == "switch": w = [w for w in v if w["path"][-1:] == ["MainActivity$Header"]][1]
    else: w = [w for w in v if w["path"][-1:] == ["WindowButtons"]][["left", "center", "right"].index(name)]
    l, t, r, b = w["box"]
    sh(f"input -d 0 tap {(l + r) // 2} {(t + b) // 2}"); time.sleep(0.8)


def field():
    """Where the field's window is on the monitor: left and right."""
    m = re.search(r"FieldActivity.*?mBounds=Rect\((-?\d+), -?\d+ - (-?\d+)", sh("dumpsys activity activities"), re.S)
    return m and (int(m[1]), int(m[2]))


def shot(where):
    ids = re.findall(r"Display (\d+) \(", sh("dumpsys SurfaceFlinger --display-id"))
    for i, n in enumerate(ids):
        with open(f"{where}-{i}.png", "wb") as f: f.write(subprocess.run(ADB + ["exec-out", "screencap", "-p", "-d", n], capture_output=True).stdout)
    print(f"{where}-*.png", ids)


def play(steps, then=lambda: None):
    """Plays [steps], then [then] while what was plugged in still is. Returns what [then] does."""
    kept = {}
    for s in steps:
        what, _, arg = s.partition(":")
        if what == "keyboard": kept[what] = Keyboard()
        elif what == "mouse": kept[what] = Mouse()
        elif what == "unplug": kept.pop(arg).close()
        elif what == "open": start(arg, monitor() if arg == "field" else 0)
        elif what == "on": turn_on()
        elif what == "stop": sh(f"am force-stop {TOPCASE if arg == 'topcase' else FIELD}")
        elif what == "tap": tap(*map(int, arg.split(",")) if arg else ())
        elif what == "touch": sh(f"input -d {monitor()} tap {arg.replace(',', ' ')}"); time.sleep(0.8)
        elif what == "type": kept["keyboard"].type(arg)
        elif what == "press": kept["keyboard"].press(*(f"KEY_{SIDE.get(k, k).upper()}" for k in arg.split("+")))
        elif what == "click": kept["mouse"].click(*map(int, arg.split(",")))
        elif what == "button": button(arg)
        elif what == "dock":  # Topcase remembers the panel
            if looks()["panel"] != "Dock": button("switch")
        elif what == "looks": print("  phone:", looks())
        elif what == "field": print("  field window:", field())
        elif what == "home": sh("am start -W --display 0 -a android.intent.action.MAIN -c android.intent.category.HOME"); time.sleep(0.5)  # as the gesture does: no key event
        elif what == "phone": sh(f"input -d 0 keyevent {arg.upper()}")
        elif what == "sh": sh(arg)
        elif what == "wait": time.sleep(float(arg))
        elif what == "clear": log(clear=True)
        elif what == "shot": shot(arg)
        elif what == "state": settled(); f = focus(); print("  keys go to", f["display"], [w.split(" ")[-1].strip("}") for w in f["windows"]]); print("  field:", *log(), sep="  ")
        else: sys.exit(f"no step {what}")
    try: return then()
    finally:
        for d in kept.values(): d.close()


def anrs():
    return [l.split("Reason: ")[-1] for l in sh("logcat -d -s WindowManager:I").splitlines() if "ANR in" in l and "topcase" in l]


def typed(steps, want):
    """Plays [steps] on a fresh field. Returns what went wrong, or nothing."""
    sh("logcat -c")
    play(["stop:topcase", "on", "stop:field", "open:field", *steps])  # nothing left from the story before
    try: until(lambda: text() == want, f"the field to say {want!r}", 8)
    except AssertionError: return f"the field says {text()!r}"
    finally: time.sleep(1)
    return "; ".join(anrs())  # Android takes five seconds to call one


# What a person does with a real keyboard: (story, steps, what the field says then). Each starts with Topcase open on the phone.
CHECKS = [
    ("Click a field, then type", ["open:topcase", "tap", "keyboard", "type:abc", "press:esc"], "abc"),
    ("Connect the keyboard, then click and type", ["keyboard", "open:topcase", "tap", "type:abc"], "abc"),
    ("Type before clicking: the draft takes it, the click brings it", ["open:topcase", "keyboard", "type:abc", "wait:1", "tap", "wait:2", "type:d"], "abcd"),
    ("Leave Topcase and come back", ["open:topcase", "tap", "keyboard", "type:ab", "wait:1", "home", "wait:1", "open:topcase", "tap", "type:c"], "abc"),
    ("Come back and type at once", ["open:topcase", "tap", "keyboard", "type:ab", "wait:1", "home", "wait:1", "open:topcase", "type:c"], "abc"),
    ("Unplug and plug in again", ["open:topcase", "keyboard", "unplug:keyboard", "keyboard", "tap", "type:abc"], "abc"),
    ("A mouse clicks, the keyboard types", ["open:topcase", "keyboard", "mouse", "click:960,540", "type:abc"], "abc"),
    ("Without Topcase, as Android has it", ["stop:topcase", "keyboard", "touch:960,540", "type:abc"], "abc"),
]


# What the phone keeps beside what: (story, steps, what it shows then). Each starts with Topcase open on the phone, nothing
# beside it and the Dock up. A keyboard takes Topcase's keyboard and the switch to it, a mouse the trackpad: the window
# buttons take its place. What leaves gives it back.
PHONE = lambda panel, switch, buttons, pad: {"panel": panel, "switch": switch, "window buttons": buttons, "trackpad": pad}
GEAR = [
    ("Nothing beside it", [], PHONE("Dock", True, "Dock", True)),
    ("A keyboard: the Dock, and no switch", ["keyboard"], PHONE("Dock", False, "Dock", True)),
    ("A keyboard comes while Topcase's is up", ["button:switch", "keyboard"], PHONE("Dock", False, "Dock", True)),
    ("A mouse: the window buttons in the trackpad's place", ["mouse"], PHONE("Dock", True, "trackpad", False)),
    ("A mouse while Topcase's keyboard is up", ["button:switch", "mouse"], PHONE("keyboard", True, "trackpad", False)),
    ("Both", ["keyboard", "mouse"], PHONE("Dock", False, "trackpad", False)),
    ("Both, then the keyboard leaves", ["keyboard", "mouse", "wait:2", "unplug:keyboard"], PHONE("Dock", True, "trackpad", False)),
    ("Both, then the mouse leaves", ["keyboard", "mouse", "wait:2", "unplug:mouse"], PHONE("Dock", False, "Dock", True)),
    ("Both leave", ["keyboard", "mouse", "wait:2", "unplug:keyboard", "unplug:mouse"], PHONE("Dock", True, "Dock", True)),
]


def shows(steps, want):
    """Plays [steps] on a fresh Topcase. Returns what the phone shows if it isn't [want]."""
    def seen():
        try: until(lambda: looks() == want, "the phone to show it", 8); return ""
        except AssertionError: return str(looks())
    return play(["stop:topcase", "on", "open:topcase", "wait:1", "dock", *steps], seen)


def check(only=""):
    failed = 0
    for story, steps, want in (c for c in CHECKS if only.lower() in c[0].lower()):
        wrong = typed(["clear", *steps, "wait:5"], want)
        print("FAIL" if wrong else "ok  ", story, wrong and f"-> {wrong}", flush=True)
        failed += bool(wrong)
    for story, steps, want in (c for c in GEAR if only.lower() in c[0].lower()):
        wrong = shows(steps, want)
        print("FAIL" if wrong else "ok  ", story, wrong and f"-> {wrong}", flush=True)
        failed += bool(wrong)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "play": play(sys.argv[2:])
    elif sys.argv[1:2] == ["check"]: check(" ".join(sys.argv[2:]))
    elif len(sys.argv) > 2 and sys.argv[1] == "shot": shot(sys.argv[2])
    else: sys.exit(__doc__)
