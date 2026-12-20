#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SRC="$ROOT/phone/src/com/diego/bandnav"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Geo.java" "$SRC/Step.java" "$SRC/RouteProgress.java" "$SRC/Profile.java" \
  "$SRC/ManeuverText.java" "$SRC/BandPlanner.java" "$ROOT/test/DesktopTest.java"
java -cp "$OUT" com.diego.bandnav.DesktopTest
