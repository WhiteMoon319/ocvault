#!/usr/bin/env bash
# Use only disposable CI AVDs. Never install into the default adb target.
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted ]]
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
mkdir -p device-results
pkg=com.whitemoon319.ocvault.dbg
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
peer=com.whitemoon319.ocvault.data.time.PeerRelayRoomTest
west=emulator-5554
east=emulator-5556
adb start-server
trap 'for serial in "$west" "$east"; do adb -s "$serial" emu kill >/dev/null 2>&1 || true; done' EXIT
boot() {
  local serial=$1 name=$2
  # A runner can recreate /dev/kvm after the first emulator exits or reboots.
  sudo setfacl -m u:"$USER":rw /dev/kvm
  test -w /dev/kvm
  emulator -avd "$name" -port "${serial#emulator-}" -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect -memory 2048 -cores 2 >"device-results/$name.log" 2>&1 &
  local process=$!
  for _ in {1..90}; do
    if ! kill -0 "$process" 2>/dev/null; then tail -40 "device-results/$name.log"; return 1; fi
    if adb -s "$serial" get-state 2>/dev/null | grep -q '^device'; then break; fi
    sleep 2
  done
  timeout 20 adb -s "$serial" wait-for-device
  ready "$serial"
  if [[ $(adb -s "$serial" shell getprop persist.sys.locale | tr -d '\r') != zh-CN ]]; then
    adb -s "$serial" root
    timeout 60 adb -s "$serial" wait-for-device
    adb -s "$serial" shell 'stop; setprop sys.boot_completed 0; setprop persist.sys.locale zh-CN; start'
    ready "$serial"
  fi
  adb -s "$serial" shell input keyevent 82
  adb -s "$serial" shell settings put secure show_ime_with_hard_keyboard 0
  for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb -s "$serial" shell settings put global "$setting" 0
  done
  adb -s "$serial" install -r -t app/build/outputs/apk/debug/app-debug.apk
  adb -s "$serial" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
}
ready() {
  for _ in {1..120}; do
    if [[ $(adb -s "$1" shell getprop sys.boot_completed | tr -d '\r') == 1 ]]; then return 0; fi
    sleep 2
  done
  return 1
}
run() {
  local serial=$1 log=device-results/$2.log
  shift 2
  timeout 1000 adb -s "$serial" shell am instrument -w "$@" "$runner" | tr -d '\r' | tee "$log" || return 1
  grep -Eq '^OK \([1-9][0-9]* tests?\)' "$log"
}
relay() {
  local file=$1 src=$2 dest=$3
  adb -s "$dest" shell run-as "$pkg" mkdir -p files/relay
  adb -s "$src" exec-out run-as "$pkg" cat files/relay/"$file" > "$RUNNER_TEMP/$file.json"
  test -s "$RUNNER_TEMP/$file.json"
  adb -s "$dest" shell -T "run-as $pkg sh -c 'cat >files/relay/$file'" < "$RUNNER_TEMP/$file.json"
  adb -s "$dest" exec-out run-as "$pkg" cat files/relay/"$file" | cmp - "$RUNNER_TEMP/$file.json"
}
boot "$west" west
boot "$east" east
run "$west" west-create -e class "$peer" -e relay west
relay seed "$west" "$east"
run "$east" east-create -e class "$peer" -e relay east
relay west "$west" "$east"
relay east "$east" "$west"
run "$east" east-resolve -e class "$peer" -e relay accept-east
run "$west" west-resolve -e class "$peer" -e relay accept-west
adb -s "$east" emu kill
# Keep the large history workload in a separate process from the Compose suite.
run "$west" data -e package com.whitemoon319.ocvault.data
# Give the studio its own activity process. The focus of a closing dialog must not carry
# over into the trial editor or the next suite. Keep every class in exactly one run.
studio=com.whitemoon319.ocvault.ui.time.StudioJourneyTest
run "$west" interface -e package com.whitemoon319.ocvault.ui -e notClass "$studio"
run "$west" studio -e studioJourney 1 -e class "$studio"
run "$west" studio-dark -e studioJourney 1 -e studioTheme dark -e class "$studio"
