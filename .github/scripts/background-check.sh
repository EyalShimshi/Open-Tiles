#!/usr/bin/env bash
# GitHub #16: makes tiles with Open Tiles in the background on this emulator and reports whether it
# kept going: the tile service, its notification, the process's priority and memory, and the songs
# made, first with the screen on, then with the screen off and the phone in Doze (and why Android
# refused the service, if it did: until round 13 it got the type "none" on Android 15+). Android 15 and
# newer run the service as media processing, Android 14 (the smoke test) as data sync. Fails if
# Open Tiles was closed, or the service wasn't in the foreground, while songs were still waiting.
# Usage: background-check.sh <apk>
set -u

apk=$1
pkg=io.github.eyalshimshi.opentiles
summary="${GITHUB_STEP_SUMMARY:-/dev/null}"
failed=0

made_count() { adb logcat -d -s OpenTiles:I | grep -c 'Tiles for .* made in'; }

# Writes what Android says about Open Tiles now, under the heading $1, to the log and the Summary page.
report() {
  local pid services notifications memory
  pid=$(adb shell pidof "$pkg" | tr -d '\r')
  services=$(adb shell dumpsys activity services "$pkg" 2>&1)
  notifications=$(adb shell dumpsys notification --noredact 2>&1 | grep -c "pkg=$pkg")
  memory=$(adb shell dumpsys meminfo "$pkg" 2>&1 | grep -E 'TOTAL PSS|TOTAL RSS' | head -n 1 | tr -s ' ')
  {
    echo "### $1"
    echo '```'
    echo "running: ${pid:-no}"
    echo "$services" | grep -E 'ServiceRecord|isForeground' | sed 's/foregroundNoti=.*//' | head -n 4
    echo "notifications from Open Tiles: $notifications"
    if [ -n "$pid" ]; then echo "oom_score_adj: $(adb shell cat /proc/"$pid"/oom_score_adj | tr -d '\r')"; fi
    echo "memory: ${memory:-?}"
    echo "songs made: $(made_count) of 10"
    adb logcat -d -s OpenTiles:* | grep -iE 'background|tile service|Tiles for|time limit' | tail -n 6
    # Why the service couldn't go to the foreground: the exception, and what Android logged about it.
    adb logcat -d -s OpenTiles:W | grep -vE 'Tiles for' | grep -A 6 "Can't keep making tiles" | head -n 14
    adb logcat -d | grep -iE 'ActivityManager|ActiveServices' | grep -iE 'opentiles|fgs|foreground' | grep -iE 'not allowed|denied|exception|time limit|type' | tail -n 8
    echo '```'
  } | tee -a "$summary"
  if [ "$(made_count)" -ge 10 ]; then return 0; fi
  if [ -z "$pid" ]; then
    echo "::error::Open Tiles was closed while tiles were being made in the background ($1)"
    failed=1
  elif ! echo "$services" | grep -q 'isForeground=true'; then
    echo "::error::The tile service wasn't in the foreground while tiles were being made ($1)"
    failed=1
  fi
}

adb install -r "$apk" || { echo "::error::The APK didn't install"; exit 1; }
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS 2> /dev/null || true
adb logcat -c || true
echo "## Making tiles in the background on Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))" >> "$summary"

adb shell am start -W -n "$pkg/.MainActivity"
# The first launch makes the tiles of the demo song and the nine starter songs.
for _ in $(seq 1 30); do
  if adb logcat -d -s OpenTiles:I | grep -q 'Making tiles in the background'; then break; fi
  sleep 2
done
sleep 10
report "On screen, 10 s after the tile service started"

adb shell input keyevent KEYCODE_HOME
sleep 60
report "60 s in the background"

# The screen off and the phone idle (Doze): the wake lock and the foreground service keep it going.
adb shell dumpsys battery unplug
adb shell input keyevent KEYCODE_SLEEP
sleep 2
adb shell dumpsys deviceidle force-idle
sleep 90
report "90 s more with the screen off, in Doze"
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset

adb logcat -d -b crash > crash.txt
if grep -q "Process: $pkg" crash.txt; then
  echo "::error::Open Tiles crashed"
  cat crash.txt
  { echo '### Crash'; echo '```'; cat crash.txt; echo '```'; } >> "$summary"
  failed=1
fi
exit "$failed"
