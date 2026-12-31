#!/usr/bin/env bash
# A real session on a GitHub ubuntu machine: the released Sunshine for Linux, a
# moving picture on a virtual display, and the app in an Android emulator.
# Needs KVM and a started emulator with root (google_apis image).
set -euo pipefail

VARIANT=${1:?debug or release required}
APP_APK=${2:?app APK required}
TEST_APK=${3:?instrumented test APK required}
export PACKAGE=io.github.leopck.seconddesk
[[ $VARIANT == release ]] || PACKAGE+=.debug
SCRIPT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
E2E_DIR=${RUNNER_TEMP:-/tmp}/seconddesk-e2e
export ARTIFACTS="$E2E_DIR/artifacts"
export DISPLAY=:99
USER_NAME=e2e
PASSWORD=e2e-only-password
SUNSHINE_AUTH=$(printf '%s:%s' "$USER_NAME" "$PASSWORD" | base64)
export SUNSHINE_AUTH
SUNSHINE_LOG="$ARTIFACTS/sunshine.log"
INPUT_LOG="$ARTIFACTS/input.log"
mkdir -p "$ARTIFACTS"

PIDS=()
cleanup() {
  local status=$?
  adb exec-out screencap -p >"$ARTIFACTS/last-screen.png" 2>/dev/null || true
  adb logcat -d >"$ARTIFACTS/logcat.txt" 2>/dev/null || true
  for pid in "${PIDS[@]}"; do
    sudo kill "$pid" 2>/dev/null || true
  done
  exit "$status"
}
trap cleanup EXIT

wait_for() { # wait_for <seconds> <description> <command...>
  local limit=$1 what=$2 start=$SECONDS
  shift 2
  until "$@"; do
    if ((SECONDS - start > limit)); then
      echo "FAILED: $what (waited $limit s)"
      exit 1
    fi
    sleep 1
  done
  echo "ok: $what after $((SECONDS - start)) s"
}

host_answers() { curl -fsSk -m 3 -H "Authorization: Basic $SUNSHINE_AUTH" https://127.0.0.1:47990/api/config >/dev/null 2>&1; }

moving_picture() {
  adb exec-out screencap -p >"$ARTIFACTS/$1-1.png"
  sleep 1
  adb exec-out screencap -p >"$ARTIFACTS/$1-2.png"
  python3 "$SCRIPT_DIR/verify_pattern.py" "$ARTIFACTS/$1-1.png" "$ARTIFACTS/$1-2.png"
}

connections() { grep -c 'CLIENT CONNECTED' "$SUNSHINE_LOG" || true; }
connected_more_than() { (($(connections) > $1)); }
pressed() { grep -q "press $1" "$INPUT_LOG"; }
# Only the first four events count: the keyboard library of Sunshine for Linux (inputtino)
# repeats held keys in a thread without a lock, and sometimes presses one again just after
# its release. Sunshine for Windows does not use it.
ctrl_was_for_one_key() {
  [[ $(grep -E 'KEY_(LEFTCTRL|B)$' "$INPUT_LOG" | tr '\n' ',') == \
    "press KEY_LEFTCTRL,press KEY_B,release KEY_B,release KEY_LEFTCTRL,"* ]]
}

echo "::group::Install the host"
sudo apt-get update -q
sudo apt-get install -yq xvfb ffmpeg curl python3-pil
curl -fsSL -H "Authorization: Bearer ${GITHUB_TOKEN:?}" \
  https://api.github.com/repos/LizardByte/Sunshine/releases/latest -o "$E2E_DIR/release.json"
PACKAGE_URL=$(jq -r '[.assets[].browser_download_url | select(test("ubuntu.*24.04.*amd64.*[.]deb$"))][0]' "$E2E_DIR/release.json")
echo "host package: $PACKAGE_URL"
curl -fsSL "$PACKAGE_URL" -o "$E2E_DIR/sunshine.deb"
sudo apt-get install -yq "$E2E_DIR/sunshine.deb"
sudo modprobe uinput || true
sudo chmod 666 /dev/uinput || true
echo "::endgroup::"

Xvfb "$DISPLAY" -screen 0 1280x720x24 >"$ARTIFACTS/xvfb.log" 2>&1 &
PIDS+=($!)
sleep 2
ffplay -loglevel error -fs -an -f lavfi -i 'testsrc2=size=1280x720:rate=30' >"$ARTIFACTS/pattern.log" 2>&1 &
PIDS+=($!)
sudo python3 "$SCRIPT_DIR/watch_input.py" >"$INPUT_LOG" 2>&1 &
PIDS+=($!)

cat >"$E2E_DIR/sunshine.conf" <<EOF
sunshine_name = fixture
capture = x11
encoder = software
system_tray = disabled
file_state = $E2E_DIR/state.json
credentials_file = $E2E_DIR/state.json
log_path = $E2E_DIR/sunshine-file.log
EOF
sunshine "$E2E_DIR/sunshine.conf" --creds "$USER_NAME" "$PASSWORD" >/dev/null 2>&1 || true
sunshine "$E2E_DIR/sunshine.conf" >"$SUNSHINE_LOG" 2>&1 &
PIDS+=($!)
wait_for 60 "the host answers" host_answers

adb root >/dev/null
sleep 2
adb wait-for-device
# The build machine is slow. Without this, Android covers the app with "Pixel
# Launcher isn't responding", and a large screen makes everything slower.
adb shell settings put global hide_error_dialogs 1
# Android's own "Viewing full screen" tip would take the first tap.
adb shell settings put secure immersive_mode_confirmations confirmed
# Show the on-screen keyboard although the emulator also has a hardware one.
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell wm size 720x1520
adb shell wm density 280
adb install -r -g "$APP_APK"
adb logcat -c
if [[ $VARIANT == debug ]]; then
  adb install -r "$TEST_APK"
  adb shell am instrument -w "$PACKAGE.test/androidx.test.runner.AndroidJUnitRunner" \
    | tee "$ARTIFACTS/instrumented.txt"
  grep -q '^OK (' "$ARTIFACTS/instrumented.txt" || { echo "FAILED: tests on the device"; exit 1; }
fi

python3 "$SCRIPT_DIR/adb_ui.py"
wait_for 60 "the app connected" connected_more_than 0
wait_for 40 "the app shows the moving picture" moving_picture stream

adb shell input tap 640 360
wait_for 10 "a tap clicks on the host" pressed BTN_LEFT
adb shell input keyevent KEYCODE_A
wait_for 10 "a key arrives on the host" pressed KEY_A

# Ctrl on our key bar, then a letter on the phone's keyboard: Ctrl+B, and nothing stays
# held down on the host.
python3 "$SCRIPT_DIR/adb_ui.py" key-bar
wait_for 10 "Ctrl on the key bar arrives on the host" pressed KEY_LEFTCTRL
adb shell input keyevent KEYCODE_B
wait_for 10 "Ctrl is released after one letter" ctrl_was_for_one_key
adb shell input keyevent KEYCODE_BACK

# Lose the network for longer than the stream survives.
BEFORE=$(connections)
adb shell iptables -I OUTPUT ! -o lo -j DROP
adb shell iptables -I INPUT ! -i lo -j DROP
sleep 25
adb exec-out screencap -p >"$ARTIFACTS/offline.png"
adb shell iptables -D OUTPUT ! -o lo -j DROP
adb shell iptables -D INPUT ! -i lo -j DROP
wait_for 60 "the app reconnected by itself" connected_more_than "$BEFORE"
wait_for 40 "the picture is back" moving_picture resumed

# Leave the app and come back.
BEFORE=$(connections)
adb shell input keyevent KEYCODE_HOME
sleep 5
python3 "$SCRIPT_DIR/adb_ui.py" open
wait_for 60 "the session continues after leaving the app" connected_more_than "$BEFORE"
wait_for 40 "the picture is back after leaving the app" moving_picture returned

echo "All session checks passed."
