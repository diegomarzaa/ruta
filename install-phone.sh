#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SERIAL="${1:-}"
ADB=(adb)
if [ -n "$SERIAL" ]; then
  ADB=(adb -s "$SERIAL")
fi

"$ROOT/build-phone.sh"
"${ADB[@]}" install -r "$ROOT/ruta.apk"
"${ADB[@]}" shell pm grant com.diego.bandnav android.permission.ACCESS_FINE_LOCATION || true
"${ADB[@]}" shell pm grant com.diego.bandnav android.permission.ACCESS_COARSE_LOCATION || true
"${ADB[@]}" shell pm grant com.diego.bandnav android.permission.ACCESS_BACKGROUND_LOCATION || true
"${ADB[@]}" shell pm grant com.diego.bandnav android.permission.POST_NOTIFICATIONS || true
"${ADB[@]}" shell dumpsys deviceidle whitelist +com.diego.bandnav >/dev/null || true
sleep 1
"${ADB[@]}" shell cmd appops set com.diego.bandnav 10008 allow || true
"${ADB[@]}" shell cmd appops set com.diego.bandnav RUN_ANY_IN_BACKGROUND allow || true
"${ADB[@]}" shell cmd appops get com.diego.bandnav 10008
echo "Installed. Open Ruta on the phone."
