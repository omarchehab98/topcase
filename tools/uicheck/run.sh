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
cp "$repo/tools/uicheck/UiCheck.kt" "$work/app/src/test/java/com/omarchehab/topcase/"
cat >> "$work/app/build.gradle.kts" <<'EOF'

android { testOptions { unitTests.isIncludeAndroidResources = true } }
dependencies { testImplementation("org.robolectric:robolectric:4.14.1") }
EOF
cd "$work"
./gradlew :app:testDebugUnitTest --tests '*UiCheck*' --console=plain
echo "Screens: $UICHECK_OUT"
