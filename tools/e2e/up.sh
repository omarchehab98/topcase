#!/bin/bash
# A phone with a monitor, on this computer: an Android emulator with a virtual display in desktop mode, Topcase turned on,
# and a small app with one text field. Run it again after a change to install the new build. `up.sh down` ends it.
# Needs in the SDK: emulator, platform-tools, and the image below (sdkmanager --install).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$here/../.." && pwd)
sdk=${ANDROID_HOME:?set ANDROID_HOME}
image=${E2E_IMAGE:-system-images;android-36.1;google_apis;x86_64} # not a Play one: those have no root, which /dev/uinput needs
avd=${E2E_AVD:-topcase-e2e}
port=${E2E_PORT:-5580}
monitor=${E2E_MONITOR:-1920x1080/160,trusted,should_show_system_decorations} # as a monitor in desktop mode: a status bar, and the keyboard there
out=$repo/build/e2e; mkdir -p "$out"
export PATH=$sdk/platform-tools:$sdk/emulator:$PATH ANDROID_SERIAL=emulator-$port

gone() { for _ in $(seq 30); do pgrep -f "avd $avd " >/dev/null || return 0; sleep 1; done; }
if [ "${1:-}" = down ]; then adb emu kill; gone; exit; fi

if ! adb get-state >/dev/null 2>&1; then
  [ -d "$sdk/${image//;//}" ] || { echo "Missing: sdkmanager --install \"emulator\" \"$image\""; exit 1; }
  if ! emulator -list-avds | grep -qx "$avd"; then
    echo no | "$sdk/cmdline-tools/latest/bin/avdmanager" create avd -n "$avd" -k "$image" -d pixel_7 >/dev/null
    ini=${ANDROID_AVD_HOME:-$HOME/.android/avd}/$avd.avd/config.ini
    grep -vE '^(disk.dataPartition.size|hw.sdCard)' "$ini" >"$out/config.ini" # 800 MB by default, full after the first start
    printf 'disk.dataPartition.size=6G\nhw.sdCard=no\n' | cat "$out/config.ini" - >"$ini"
  fi
  # Without Minigbm SurfaceFlinger aborts whenever it reads the screen back, and takes Android with it (36.1 on an Intel Mac).
  nohup emulator -avd "$avd" -port "$port" -no-window -no-audio -no-boot-anim -no-snapshot -memory 4096 -cores 4 \
    -feature Minigbm -gpu "${E2E_GPU:-host}" >"$out/emulator.log" 2>&1 &
  echo "Starting Android, log in $out/emulator.log"
fi
# The first start takes two minutes, later ones one. A snapshot would be quicker, but saving one breaks the graphics.
settled() { [ "$(adb shell 'getprop sys.boot_completed; pm path android >/dev/null 2>&1 && settings get global device_provisioned' 2>/dev/null | tr -d '\r\n')" = 11 ]; }
calm=0
for _ in $(seq 200); do if settled; then calm=$((calm + 1)); [ $calm = 3 ] && break; else calm=0; fi; sleep 1; done
[ $calm = 3 ] || { echo "It didn't start"; tail "$out/emulator.log"; exit 1; }
for _ in $(seq 20); do [ "$(adb shell id -u 2>/dev/null | tr -d '\r')" = 0 ] && break; adb root >/dev/null 2>&1 || true; sleep 1; done

# The field, built without Gradle: it is one file.
field=$out/field; apk=$field/field.apk
if [ ! -f "$apk" ] || [ -n "$(find "$here/field" -newer "$apk" -type f)" ]; then
  rm -rf "$field"; mkdir -p "$field/classes"
  tools=$(ls -d "$sdk"/build-tools/35* | tail -1); android=$sdk/platforms/android-35/android.jar
  "$tools/aapt2" link -I "$android" --manifest "$here/field/AndroidManifest.xml" -o "$field/raw.apk"
  javac -nowarn --release 17 -cp "$android" -d "$field/classes" "$here"/field/src/*.java
  "$tools/d8" --lib "$android" --min-api 30 --output "$field" $(find "$field/classes" -name '*.class')
  (cd "$field" && zip -q raw.apk classes.dex)
  "$tools/zipalign" -f 4 "$field/raw.apk" "$apk"
  "$tools/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android "$apk"
fi
adb install -r -t "$apk" >/dev/null
adb install -r -t "${E2E_APK:-$repo/app/build/outputs/apk/debug/app-debug.apk}" >/dev/null

adb shell "
  settings put secure immersive_mode_confirmations confirmed
  settings put global hide_error_dialogs 1; am crash com.google.android.apps.nexuslauncher 2>/dev/null # slow enough here to be reported
  settings put global force_desktop_mode_on_external_displays 1
  settings put global enable_freeform_support 1
  settings put global window_animation_scale 0; settings put global transition_animation_scale 0
  settings put system screen_off_timeout 2147483647; svc power stayon true; input keyevent WAKEUP; wm dismiss-keyguard
  settings put global overlay_display_devices '$monitor'
  settings put secure enabled_accessibility_services com.omarchehab.topcase/.TopcaseService; settings put secure accessibility_enabled 1"
for _ in $(seq 30); do adb shell dumpsys display | grep -q 'mDisplayId=[1-9]' && break; sleep 0.5; done
adb shell dumpsys display | grep -oE 'mDisplayId=[0-9]+' | sort -u | tr '\n' ' '; echo
