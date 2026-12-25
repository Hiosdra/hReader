#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
logs="${RUNNER_TEMP:-/tmp}"
image="system-images;android-35;google_apis;x86_64"
sdkmanager="$(find "$ANDROID_HOME/cmdline-tools" -name sdkmanager | sort -V | tail -1)"
avdmanager="$(dirname "$sdkmanager")/avdmanager"

export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"

if [ ! -w /dev/kvm ]; then
  sudo chmod 666 /dev/kvm
fi

yes 2> /dev/null | "$sdkmanager" "emulator" "$image" > /dev/null || true
echo no | "$avdmanager" create avd --force --name hreader --package "$image" --device pixel_6 > /dev/null

nohup "$ANDROID_HOME/emulator/emulator" -avd hreader -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 4096 -cores 4 > "$logs/emulator.log" 2>&1 &
nohup python3 "$root/tools/mock_miniflux_server.py" > "$logs/mock_server.log" 2>&1 &

timeout 60 adb wait-for-device || { tail -50 "$logs/emulator.log"; exit 1; }
timeout 300 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'

for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$setting" 0
done
adb shell settings put global hide_error_dialogs 1
adb shell wm dismiss-keyguard
adb reverse tcp:8765 tcp:8765

adb shell settings put global captive_portal_mode 0
adb shell cmd connectivity airplane-mode enable
sleep 2
adb shell cmd connectivity airplane-mode disable
network_is_validated='until dumpsys connectivity | grep -q "NetworkAgentInfo.*&VALIDATED"; do sleep 1; done'
timeout 90 adb shell "$network_is_validated" || {
  adb shell dumpsys connectivity | grep NetworkAgentInfo || true
  exit 1
}
