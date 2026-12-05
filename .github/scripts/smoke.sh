#!/usr/bin/env bash
set -euo pipefail
adb install -r app-x86_64-debug.apk
adb logcat -c

check_home() {
  adb shell am start -W -n dev.capcap.mobile/.StudioActivity
  sleep 8
  adb shell pidof dev.capcap.mobile
  adb shell uiautomator dump /sdcard/capcap-window.xml
  adb pull /sdcard/capcap-window.xml /tmp/capcap-window.xml
  # A fresh install shows the title, the empty-state action and the settings button.
  grep -F 'text="Capcut Free"' /tmp/capcap-window.xml
  grep -F 'text="Dự án mới"' /tmp/capcap-window.xml
  grep -F 'Cài đặt' /tmp/capcap-window.xml
}

check_home
# Exercise a cold restart and verify the app remains responsive.
adb shell am force-stop dev.capcap.mobile
check_home

adb logcat -d -s AndroidRuntime:E > /tmp/capcap-runtime.log
cat /tmp/capcap-runtime.log
if grep -F 'FATAL EXCEPTION' /tmp/capcap-runtime.log; then exit 1; fi
