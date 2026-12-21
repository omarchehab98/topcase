# End to end

Topcase on an Android emulator with a monitor, a Bluetooth keyboard and a mouse, all on this computer.

```bash
export ANDROID_HOME=/path/to/android-sdk
sdkmanager --install "emulator" "system-images;android-36.1;google_apis;x86_64"
./gradlew :app:assembleDebug
tools/e2e/up.sh                       # starts it, or installs the new build; `up.sh down` ends it
tools/e2e/desk.py check               # what a person does with a real keyboard and mouse; `check mouse` for those stories
tools/e2e/desk.py play keyboard open:topcase tap type:hello state   # one step at a time
tools/e2e/desk.py shot build/e2e/now  # the phone and the monitor, as PNGs
tools/e2e/desk.py play mouse looks     # what the phone keeps beside it
```

- **Monitor**: an overlay display, trusted and with system decorations, in desktop mode.
- **Keyboard and mouse**: made in `/dev/uinput` on the Bluetooth bus, so Android sees external devices and their keys take
  the same path as real ones, through the system keyboard and input focus. `adb shell input` takes neither.
- **Field**: `field/`, a one-file app on the monitor that logs what reaches it, before and after the system keyboard.

Known limits: Android doesn't let a mouse cross to an overlay display, so `click` injects the click there while the uinput
mouse stays connected. Saving a snapshot breaks the graphics, so every start boots, in about a minute. A key event sent to the
phone's display while Topcase yields focus makes an ANR, so `home` goes there the way the gesture does. The phone is read from
`dumpsys activity top`: `uiautomator` would take Topcase's accessibility service away while it looks. A window button
doesn't move a window here: confirm that on a phone.
