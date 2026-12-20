#!/bin/bash
# Draws Topcase's screens on this computer, taps through them and checks the result. No phone needed.
# Uses a copy of the project, so Robolectric stays out of the app's own build.
# Usage: tools/uicheck/run.sh [folder for the PNGs]
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
work=$repo/build/uicheck
export UICHECK_OUT=${1:-$repo/build/uicheck-screens}
mkdir -p "$work" "$UICHECK_OUT"
rsync -a --delete --exclude /build --exclude /app/build --exclude .gradle --exclude .kotlin --exclude .git "$repo/" "$work/"
# Much of a check is waiting for an animation, so they run in three parts side by side.
python3 - "$repo/tools/uicheck/UiCheck.kt" "$work/app/src/test/java/com/omarchehab/topcase" <<'EOF'
import re, sys
text = open(sys.argv[1]).read()
tests = re.findall(r"@Test[^\n]*? fun (\w+)\(", text)
assert len(tests) == len(re.findall(r"@Test\b", text)), "a check was missed"
cost = lambda n: 20 if n in ("touchRules", "searchPortrait") else 12 if n.startswith("search") else 6 if re.match("dock|menu|portrait|landscape", n) else 1
parts = [[], [], []]
for name in sorted(tests, key=cost, reverse=True):
    min(parts, key=lambda p: sum(map(cost, p))).append(name)
for i, mine in enumerate(parts, 1):
    part = re.sub(r"@Test([^\n]*? fun (\w+)\()", lambda m: m.group(0) if m.group(2) in mine else m.group(1), text)
    open(f"{sys.argv[2]}/UiCheck{i}.kt", "w").write(re.sub(r"\bUiCheck\b", f"UiCheck{i}", part))
EOF
cat >> "$work/app/build.gradle.kts" <<'EOF'

android { testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all { it.maxParallelForks = 3 } } }
dependencies { testImplementation("org.robolectric:robolectric:4.14.1") }
EOF
cd "$work"
./gradlew :app:testDebugUnitTest --tests '*UiCheck*' --console=plain
echo "Screens: $UICHECK_OUT"
