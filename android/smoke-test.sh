#!/bin/bash
# Installs the APK on the CI emulator and checks that the server and dashboard come up.
set -u
adb install android/app/build/outputs/apk/x86_64/debug/app-x86_64-debug.apk || exit 1
adb shell pm grant com.tiliskitip.freellmapi android.permission.POST_NOTIFICATIONS
adb shell am start -n com.tiliskitip.freellmapi/.MainActivity
adb forward tcp:3001 tcp:3001
ok=1
for _ in $(seq 90); do
  if curl -fs http://127.0.0.1:3001/api/ping; then ok=0; break; fi
  sleep 2
done
curl -fs http://127.0.0.1:3001/ | grep -qi '<div id="root"' || ok=1
sleep 45
mkdir -p out
adb exec-out screencap -p > out/screenshot.png
adb logcat -d -s freellmapi:* AndroidRuntime:E > out/logcat.txt
cat out/logcat.txt
exit $ok
