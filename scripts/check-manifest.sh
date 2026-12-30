#!/usr/bin/env bash
# Privacy gate (PRD §21.1): fails if the built APK requests INTERNET, SMS or notification-listener access.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; source "$ROOT/scripts/env.sh"
AAPT2="$(ls -d "$ANDROID_HOME"/build-tools/*/aapt2 | sort -V | tail -1)"
# The APKs named on the command line, or every release APK (there is one per kind of processor).
if [ $# -eq 0 ]; then set -- "$ROOT"/android/app/build/outputs/apk/release/*.apk; fi
for APK in "$@"; do
  PERMS="$("$AAPT2" dump permissions "$APK")" || { echo "FAIL: cannot read $APK" >&2; exit 1; }
  echo "$PERMS"
  if echo "$PERMS" | grep -Eq 'INTERNET|ACCESS_NETWORK_STATE|READ_SMS|RECEIVE_SMS|SEND_SMS|BIND_NOTIFICATION_LISTENER_SERVICE|RECORD_AUDIO'; then
    echo "FAIL: forbidden permission present in $APK" >&2; exit 1
  fi
  echo "OK: no INTERNET/SMS/notification-listener/microphone permission in $(basename "$APK")"
done
