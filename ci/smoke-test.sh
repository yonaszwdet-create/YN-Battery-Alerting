#!/usr/bin/env bash
# End-to-end check on an emulator. Usage: ci/smoke-test.sh path/to.apk
set -euo pipefail
APP=com.yn.batteryalerting

fail() {
  echo "FAIL: $1"
  echo "--- battery"; adb shell dumpsys battery || true
  echo "--- alert state"; adb shell run-as $APP cat shared_prefs/alert_state.xml || true
  echo "--- settings"; adb shell run-as $APP cat shared_prefs/settings.xml || true
  echo "--- app notification text"
  adb shell dumpsys notification --noredact | grep -A40 "pkg=$APP" | grep -E "android.(title|text)" || true
  echo "--- log"
  adb logcat -d | grep -E "AndroidRuntime|BatteryMonitor|Speaker|$APP" | tail -80 || true
  exit 1
}

# wait_for "description" command...  (retries for up to 120 seconds)
wait_for() {
  local what=$1
  shift
  for _ in $(seq 60); do
    if "$@"; then
      echo "PASS: $what"
      return 0
    fi
    sleep 2
  done
  fail "$what"
}

# Output is captured first: with pipefail, "grep -q" closing a pipe early counts as a failure.
contains() { local out; out=$("${@:2}" 2>/dev/null) || true; grep -q -- "$1" <<<"$out"; }
lacks() { ! contains "$@"; }
service() { adb shell dumpsys activity services $APP; }
notifications() { adb shell dumpsys notification --noredact; }
state() { adb shell run-as $APP cat shared_prefs/alert_state.xml; }
alerted_at() { state | grep 'name="alertedAt"' | sed 's/.*value="\([0-9]*\)".*/\1/'; }

adb install -r -g "$1"
adb shell dumpsys deviceidle whitelist +$APP

# Normal repeat stays at 5 minutes, so a quick repeat proves the emergency interval.
printf '<?xml version="1.0" encoding="utf-8"?>\n<map><int name="repeatMinutes" value="5" /><string name="message_LOW">My own warning {percent}</string></map>\n' >settings.xml
adb push settings.xml /data/local/tmp/settings.xml
adb shell run-as $APP mkdir -p shared_prefs
adb shell run-as $APP cp /data/local/tmp/settings.xml shared_prefs/settings.xml

adb logcat -c
adb shell am start -W -n $APP/.ui.MainActivity
wait_for "foreground service is running" contains "isForeground=true" service

adb shell dumpsys battery unplug
adb shell dumpsys battery set status 3
adb shell dumpsys battery set level 25
wait_for "custom message is used at 25%" contains "My own warning 25" notifications

adb shell dumpsys battery set level 8
wait_for "critical alert at 8%" contains "Your battery is at 8 percent" notifications

adb shell dumpsys battery set level 3
wait_for "emergency alert at 3%" contains "Your battery is at 3 percent" notifications

adb shell input keyevent KEYCODE_HOME
adb shell input keyevent KEYCODE_SLEEP
first=$(alerted_at)
repeated() { [ "$(alerted_at)" != "$first" ]; }
wait_for "emergency alert repeats within 2 minutes, screen off" repeated

adb shell dumpsys battery set ac 1
adb shell dumpsys battery set status 2
wait_for "charging clears the alert history" lacks 'name="severity"' state
wait_for "charging removes the alert" lacks "Your battery is at 3 percent" notifications

adb reboot
adb wait-for-device || true # the boot check below retries
booted() { [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }
wait_for "emulator rebooted" booted
wait_for "service restarts after reboot" contains "isForeground=true" service

if contains "AndroidRuntime.*$APP" adb logcat -d; then fail "the app crashed"; fi
echo "Speech log (informational):"
adb logcat -d -s Speaker || true
echo "All smoke tests passed."
