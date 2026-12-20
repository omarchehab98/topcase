#!/bin/bash
# Draws Topcase's screens on this computer, taps through them and checks the result. No phone needed.
# Uses a copy of the project, so Robolectric stays out of the app's own build.
# Usage: tools/uicheck/run.sh [folder for the PNGs] [names of checks, if not all]
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
work=$repo/build/uicheck
export UICHECK_OUT=${1:-$repo/build/uicheck-screens}
mkdir -p "$work" "$UICHECK_OUT"
rsync -a --delete --exclude /build --exclude /app/build --exclude .gradle --exclude .kotlin --exclude .git "$repo/" "$work/"
# Much of a check is waiting for an animation, so they run in four parts side by side.
python3 - "$repo/tools/uicheck/UiCheck.kt" "$work/app/src/test/java/com/omarchehab/topcase" <<'EOF'
import re, sys
text = open(sys.argv[1]).read()
tests = re.findall(r"@Test[^\n]*? fun (\w+)\(", text)
assert len(tests) == len(re.findall(r"@Test\b", text)), "a check was missed"
cost = {'waveLandscape': 28, 'searchPortrait': 28, 'hintsPortrait': 24, 'searchLandscape': 20, 'sideSmall': 11, 'clipsLandscape': 10, 'landscape': 10, 'dockLandscape': 9, 'portrait': 9, 'dockPortrait': 8, 'searchDay': 8, 'menuPortrait': 6, 'morphTouchLandscape': 6, 'menuLandscape': 6, 'menuDay': 6, 'dockWhileReading': 5, 'padPortrait': 5, 'morphLandscape': 5, 'fanDay': 5, 'morphDay': 5, 'touchRules': 4, 'hintsDay': 4, 'gearsPortrait': 8, 'gearsLandscape': 8, 'draftPortrait': 4, 'sideLandscape': 4, 'searchesAreTextFields': 4, 'dockClipsPortrait': 4, 'clipsPortrait': 4, 'morphPortrait': 4, 'morphTouchPortrait': 3, 'padLandscape': 3, 'siblingsLandscape': 3, 'clipsDay': 3, 'wavePortrait': 3, 'fanPortrait': 3} # seconds, where it is more than a few
parts = [[], [], [], []]
for name in sorted(tests, key=lambda n: cost.get(n, 1), reverse=True):
    min(parts, key=lambda p: sum(cost.get(n, 1) for n in p)).append(name)
for i, mine in enumerate(parts, 1):
    part = re.sub(r"@Test([^\n]*? fun (\w+)\()", lambda m: m.group(0) if m.group(2) in mine else m.group(1), text)
    open(f"{sys.argv[2]}/UiCheck{i}.kt", "w").write(re.sub(r"\bUiCheck\b", f"UiCheck{i}", part))
EOF
cat >> "$work/app/build.gradle.kts" <<'EOF'

android { testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all { it.maxParallelForks = 4 } } }
dependencies { testImplementation("org.robolectric:robolectric:4.14.1") }
EOF
cd "$work"
only=(); for name in "${@:2}"; do only+=(--tests "*UiCheck*.$name"); done
[ ${#only[@]} -gt 0 ] || only=(--tests '*UiCheck*')
./gradlew :app:testDebugUnitTest "${only[@]}" --console=plain
echo "Screens: $UICHECK_OUT"
