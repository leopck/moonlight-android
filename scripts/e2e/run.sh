#!/usr/bin/env bash
# Runs only on an ubuntu CI runner with KVM and a booted API 35 emulator.
set -euo pipefail

APP_APK=${1:?nonRoot debug APK required}
TEST_APK=${2:?nonRoot debug androidTest APK required}
SCRIPT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
E2E_DIR=${RUNNER_TEMP:-/tmp}/seconddesk-e2e
ARTIFACTS="$E2E_DIR/artifacts"
DISPLAY_NUMBER=:99
SUNSHINE_USER=e2e
SUNSHINE_PASSWORD=e2e-only-password
mkdir -p "$ARTIFACTS"
SUNSHINE_PID=
CURL_AUTH=()
if [[ -n "${GITHUB_TOKEN:-}" ]]; then
  CURL_AUTH=(-H "Authorization: Bearer ${GITHUB_TOKEN}")
fi
XVFB_PID=
PATTERN_PID=
INPUT_PID=
NETWORK_BLOCKED=0

cleanup() {
  if [[ "$NETWORK_BLOCKED" == 1 ]]; then
    adb shell su 0 iptables -D OUTPUT -j DROP >/dev/null 2>&1 || true
    adb shell su 0 ip6tables -D OUTPUT -j DROP >/dev/null 2>&1 || true
  fi
  for pid in "$INPUT_PID" "$PATTERN_PID" "$SUNSHINE_PID" "$XVFB_PID"; do
    if [[ -n "$pid" ]]; then
      kill "$pid" >/dev/null 2>&1 || true
    fi
  done
}
trap cleanup EXIT

sudo apt-get update
sudo apt-get install -y xvfb ffmpeg xinput x11-utils curl ca-certificates openssl python3 python3-pil

RELEASE_JSON="$E2E_DIR/release.json"
curl -fsSL "${CURL_AUTH[@]}" \
  https://api.github.com/repos/LizardByte/Sunshine/releases/latest -o "$RELEASE_JSON"
PACKAGE_URL=$(python3 - "$RELEASE_JSON" <<'PY'
import json, sys
release = json.load(open(sys.argv[1]))
assets = [a["browser_download_url"] for a in release["assets"]]
matches = [u for u in assets if u.endswith("amd64.deb") and "ubuntu" in u]
if not matches:
    matches = [u for u in assets if u.endswith("amd64.deb")]
if not matches:
    raise SystemExit("No upstream Linux amd64 .deb in latest Sunshine release")
preferred = [u for u in matches if "24.04" in u]
print((preferred or sorted(matches))[0])
PY
)
curl -fsSL "$PACKAGE_URL" -o "$E2E_DIR/sunshine.deb"
sudo apt-get install -y "$E2E_DIR/sunshine.deb"

Xvfb "$DISPLAY_NUMBER" -screen 0 1280x720x24 +extension GLX >"$E2E_DIR/xvfb.log" 2>&1 &
XVFB_PID=$!
export DISPLAY="$DISPLAY_NUMBER"
sleep 2
ffplay -loglevel error -fs -autoexit -an -f lavfi \
  -i 'testsrc2=size=1280x720:rate=30' >"$E2E_DIR/pattern.log" 2>&1 &
PATTERN_PID=$!
xinput test-xi2 --root >"$ARTIFACTS/xinput.log" 2>&1 &
INPUT_PID=$!

CONFIG="$E2E_DIR/sunshine.conf"
cat >"$CONFIG" <<'EOF'
sunshine_name = fixture
capture = x11
encoder = software
min_log_level = info
EOF
(cd "$E2E_DIR" && sunshine --creds "$SUNSHINE_USER" "$SUNSHINE_PASSWORD") >"$E2E_DIR/credentials.log" 2>&1 || true
(cd "$E2E_DIR" && sunshine "$CONFIG") >"$E2E_DIR/sunshine.log" 2>&1 &
SUNSHINE_PID=$!
for attempt in $(seq 1 60); do
  if curl -fsSk -u "$SUNSHINE_USER:$SUNSHINE_PASSWORD" https://127.0.0.1:47990/api/config >/dev/null; then
    break
  fi
  if [[ "$attempt" == 60 ]]; then
    cat "$E2E_DIR/sunshine.log"
    exit 1
  fi
  sleep 1
done

adb wait-for-device
adb install -r "$APP_APK"
adb install -r "$TEST_APK"
adb logcat -c
adb shell am instrument -w io.github.leopck.seconddesk.debug.test/androidx.test.runner.AndroidJUnitRunner
python3 "$SCRIPT_DIR/adb_ui.py" add-pair-stream

adb exec-out screencap -p >"$ARTIFACTS/stream-1.png"
sleep 3
adb exec-out screencap -p >"$ARTIFACTS/stream-2.png"
python3 "$SCRIPT_DIR/verify_pattern.py" "$ARTIFACTS/stream-1.png" "$ARTIFACTS/stream-2.png"

BEFORE_INPUT=$(wc -l <"$ARTIFACTS/xinput.log")
adb shell input tap 500 400
adb shell input keyevent KEYCODE_A
sleep 3
AFTER_INPUT=$(wc -l <"$ARTIFACTS/xinput.log")
if [[ "$AFTER_INPUT" -le "$BEFORE_INPUT" ]] || ! grep -Eq 'ButtonPress|key press' "$ARTIFACTS/xinput.log"; then
  echo "No host tap/key event reached the X display"
  exit 1
fi

adb root >/dev/null
adb wait-for-device
RESUMES_BEFORE=$(grep -ci resume "$E2E_DIR/sunshine.log" || true)
adb shell su 0 iptables -I OUTPUT -j DROP
adb shell su 0 ip6tables -I OUTPUT -j DROP || true
NETWORK_BLOCKED=1
sleep 10
adb shell su 0 iptables -D OUTPUT -j DROP
adb shell su 0 ip6tables -D OUTPUT -j DROP || true
NETWORK_BLOCKED=0
for attempt in $(seq 1 75); do
  sleep 2
  adb exec-out screencap -p >"$ARTIFACTS/reconnect-$attempt.png"
  if [[ $(stat -c %s "$ARTIFACTS/reconnect-$attempt.png") -lt 20000 ]]; then
    continue
  fi
  sleep 3
  adb exec-out screencap -p >"$ARTIFACTS/reconnected.png"
  if python3 "$SCRIPT_DIR/verify_pattern.py" "$ARTIFACTS/reconnect-$attempt.png" "$ARTIFACTS/reconnected.png" >/dev/null 2>&1; then
    RESUMES_AFTER=$(grep -ci resume "$E2E_DIR/sunshine.log" || true)
    if [[ "$RESUMES_AFTER" -le "$RESUMES_BEFORE" ]]; then
      echo "Picture returned without a host /resume"
      exit 1
    fi
    mv "$ARTIFACTS/reconnect-$attempt.png" "$ARTIFACTS/recovered-first.png"
    python3 "$SCRIPT_DIR/verify_pattern.py" "$ARTIFACTS/recovered-first.png" "$ARTIFACTS/reconnected.png"
    echo "real Sunshine pair, picture, host input, 10-second network cut and automatic /resume: PASS"
    exit 0
  fi
  rm -f "$ARTIFACTS/reconnect-$attempt.png"
done
cat "$E2E_DIR/sunshine.log"
echo "Stream did not automatically resume"
exit 1
