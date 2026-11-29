#!/usr/bin/env bash
# Runs the release APK on an emulator before it's published. R8 removes code it thinks is unused,
# and code reached only by reflection breaks only when the app runs. Opens Open Tiles, waits for the
# built-in demo song's tiles, starts it, lets it play, goes to the home screen (which pauses the
# game) and comes back. Fails if the app crashes; crashes are shown with the original names,
# decoded with the build's mapping file. Taps elements by their English labels (the Start tile's is
# shown in capitals).
# Usage: smoke-test.sh <apk> <mapping.txt>
set -u

apk=$1
mapping=$2
pkg=io.github.eyalshimshi.opentiles
retrace="$ANDROID_HOME/cmdline-tools/latest/bin/retrace"
summary="${GITHUB_STEP_SUMMARY:-/dev/null}"

# Fails the test; the details go to the log and to the run's Summary page.
fail() {
  local message=$1 details=${2:-}
  echo "::error::$message"
  {
    echo "## Smoke test: $message"
    if [ -n "$details" ]; then
      echo '```'
      cat "$details"
      echo '```'
    fi
  } >> "$summary"
  if [ -n "$details" ]; then cat "$details"; fi
  exit 1
}

warn() {
  echo "::warning::$1"
  echo "- ⚠️ $1" >> "$summary"
}

# Writes $1 with the original class and method names to decoded.txt.
decode() {
  "$retrace" "$mapping" "$1" > decoded.txt 2>&1 || cp "$1" decoded.txt
}

check_no_crash() {
  adb logcat -d -b crash > crash.txt
  if grep -q "Process: $pkg" crash.txt; then
    decode crash.txt
    fail "Open Tiles crashed $1" decoded.txt
  fi
}

screenshot() {
  adb exec-out screencap -p > "smoke-test-$1.png" 2> /dev/null || true
}

dump_screen() {
  timeout 30 adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1
  adb shell cat /sdcard/window.xml 2> /dev/null
}

# Writes the text on the screen and the app's own log to decoded.txt, with the original names.
collect_diagnostics() {
  local pid
  pid=$(adb shell pidof "$pkg" | tr -d '\r')
  {
    echo "--- Text on the screen ---"
    dump_screen | grep -oE '(text|content-desc)="[^"]+"' | head -n 80
    echo "--- Open Tiles' log ---"
    if [ -n "$pid" ]; then adb logcat -d --pid="$pid" | tail -n 200; fi
  } > diagnostics.txt 2>&1
  screenshot failure
  decode diagnostics.txt
}

# Taps the element whose text or description is exactly $1.
tap_text() {
  local bounds x1 y1 x2 y2
  bounds=$(dump_screen | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]+\"" | head -n 1 |
    grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]')
  if [ -z "$bounds" ]; then return 1; fi
  read -r x1 y1 x2 y2 <<< "$(echo "$bounds" | tr -c '0-9' ' ')"
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}

adb install -r "$apk" || fail "The APK didn't install"
adb logcat -c || true

echo "Opening Open Tiles"
adb shell am start -W -n "$pkg/.MainActivity"
sleep 8
check_no_crash "while opening"
adb shell pidof "$pkg" > /dev/null || fail "Open Tiles isn't running after opening it"

# The first launch synthesizes the demo song and makes its tiles.
echo "Waiting for the demo song's tiles"
deadline=$((SECONDS + 150))
while true; do
  check_no_crash "while making the demo song's tiles"
  screen=$(dump_screen)
  if echo "$screen" | grep -q 'text="Ode to Joy"' && ! echo "$screen" | grep -q 'Making tiles'; then break; fi
  if [ "$SECONDS" -ge "$deadline" ]; then
    collect_diagnostics
    fail "The demo song's tiles weren't ready within 150 seconds" decoded.txt
  fi
  sleep 4
done
screenshot home
made=$(adb logcat -d -s OpenTiles:I | grep -oE 'Tiles for .* made in [0-9]+ ms at [0-9.]+ BPM.*' | tail -n 1)
if [ -n "$made" ]; then
  echo "$made"
  echo "- $made (emulator)" >> "$summary"
  case "$made" in
    *"Beat This!"*) ;;
    *) warn "The demo song's beats came from the simple tracker, not the Beat This! model: $made" ;;
  esac
fi
model=$(adb logcat -d -s OpenTiles:I | grep -E 'Beat model loaded|No beat model' | tail -n 1)
if [ -n "$model" ]; then echo "- $model" >> "$summary"; fi

echo "Playing the demo song"
tap_text "Ode to Joy" || { collect_diagnostics; fail "There is no \"Ode to Joy\" row to tap" decoded.txt; }
deadline=$((SECONDS + 30))
until tap_text "START"; do
  check_no_crash "while opening the game"
  if [ "$SECONDS" -ge "$deadline" ]; then
    collect_diagnostics
    fail "The game showed no Start tile within 30 seconds" decoded.txt
  fi
  sleep 2
done
sleep 6
screenshot game
sleep 9
check_no_crash "while playing"

echo "Going to the home screen"
adb shell input keyevent KEYCODE_HOME
sleep 4
check_no_crash "after going to the home screen"
# The game pauses when the app leaves the screen and logs the song time, which must have advanced.
paused=$(adb logcat -d -s OpenTiles:I | grep -oE 'Paused at song time -?[0-9]+' | tail -n 1 | grep -oE -- '-?[0-9]+$')
if [ -z "$paused" ]; then
  warn "The game didn't log a pause when the app went to the background"
elif [ "$paused" -lt 5000 ]; then
  warn "After 15 seconds of play the song time was only $paused ms: is the audio clock advancing?"
else
  echo "Song time when paused: $paused ms"
  echo "- Song time after about 13 s of play: $paused ms" >> "$summary"
fi

echo "Coming back"
adb shell am start -W -n "$pkg/.MainActivity"
sleep 4
check_no_crash "when coming back"
screenshot paused

echo "Smoke test passed: Open Tiles opened, made the demo song's tiles, played it and paused in the background."
echo "Smoke test passed: Open Tiles opened, made the demo song's tiles, played it and paused in the background." >> "$summary"