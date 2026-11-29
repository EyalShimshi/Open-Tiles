#!/usr/bin/env bash
# Runs the release APK on an emulator before it's published. R8 removes code it thinks is unused,
# and code reached only by reflection breaks only when the app runs. Opens Open Tiles, waits for the
# built-in demo song's tiles, watches its demo, starts it, lets it play, goes to the home screen
# (which pauses the game), comes back, plays on to the results, then opens the settings and the
# calibration. Fails if the app crashes or a screen doesn't appear; crashes are shown with the original names,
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

# Taps the element whose text or description is exactly $1 (a long press when $2 is "long").
# Returns 1 when none is on the screen (partly hidden at the bottom edge counts as not).
tap_text() {
  local match x1 y1 x2 y2 x y
  while read -r match; do
    if [ -z "$match" ]; then continue; fi
    read -r x1 y1 x2 y2 <<< "$(echo "$match" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]$' | tr -c '0-9' ' ')"
    if [ -z "${y2:-}" ] || [ $((y2 - y1)) -lt 12 ] || [ "$y2" -gt $((screen_height - 8)) ]; then continue; fi
    x=$(((x1 + x2) / 2))
    y=$(((y1 + y2) / 2))
    if [ "${2:-}" = "long" ]; then
      adb shell input swipe "$x" "$y" "$x" "$y" 1200 < /dev/null
    else
      adb shell input tap "$x" "$y" < /dev/null
    fi
    return 0
  done <<< "$(dump_screen | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]+\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]')"
  return 1
}

# Waits up to $2 seconds for the element $1 and taps it; fails the test with $3 if it never shows.
tap_when_shown() {
  local deadline=$((SECONDS + $2))
  until tap_text "$1"; do
    check_no_crash "while waiting for \"$1\""
    if [ "$SECONDS" -ge "$deadline" ]; then
      collect_diagnostics
      fail "$3" decoded.txt
    fi
    sleep 2
  done
}

# Waits up to $2 seconds for the text $1; fails the test with $3 if it never shows.
wait_for_text() {
  local deadline=$((SECONDS + $2))
  until dump_screen | grep -q "text=\"$1\""; do
    check_no_crash "while waiting for \"$1\""
    if [ "$SECONDS" -ge "$deadline" ]; then
      collect_diagnostics
      fail "$3" decoded.txt
    fi
    sleep 2
  done
}

# Taps the element $1 on a screen that scrolls, scrolling down until it's in view; fails the test
# with $2 if it never is. (The emulator's screen is small: 320 x 640.)
tap_scrolling_to() {
  local attempt
  for attempt in 1 2 3 4 5 6; do
    if tap_text "$1"; then return 0; fi
    check_no_crash "while looking for \"$1\""
    adb shell input swipe $((screen_width / 2)) $((screen_height * 7 / 10)) $((screen_width / 2)) $((screen_height * 3 / 10)) 600
    sleep 1
  done
  collect_diagnostics
  fail "$2" decoded.txt
}

adb install -r "$apk" || fail "The APK didn't install"
adb logcat -c || true
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -n 1)
screen_width=${size%x*}
screen_height=${size#*x}
if [ -z "$size" ]; then
  screen_width=1080
  screen_height=1920
fi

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

echo "Watching the demo song play itself"
tap_text "Ode to Joy" long || { collect_diagnostics; fail "There is no \"Ode to Joy\" row to long-press" decoded.txt; }
sleep 2
screenshot song-dialog
tap_when_shown "WATCH DEMO" 10 "The song dialog showed no Watch demo button"
sleep 8
check_no_crash "while the demo played"
screenshot demo
adb shell input keyevent KEYCODE_BACK
sleep 3
check_no_crash "after leaving the demo"

echo "Playing the demo song"
tap_when_shown "Ode to Joy" 10 "There is no \"Ode to Joy\" row to tap after the demo"
tap_when_shown "START" 30 "The game showed no Start tile within 30 seconds"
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

echo "Playing on to the results"
tap_when_shown "RESUME" 10 "The paused game showed no Resume button"
wait_for_text "SCORE" 75 "The results didn't show within 75 seconds of resuming"
sleep 2
screenshot results
tap_scrolling_to "CHOOSE ANOTHER SONG" "The results showed no Choose another song button"
sleep 2

echo "Opening the settings and the calibration"
tap_when_shown "Settings" 10 "The home screen showed no Settings button"
sleep 2
screenshot settings
tap_scrolling_to "CALIBRATE TIMING" "The settings showed no Calibrate timing button"
sleep 2
tap_scrolling_to "START" "The calibration showed no Start button"
sleep 4
check_no_crash "while calibrating"
screenshot calibration
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_BACK
sleep 2
check_no_crash "after the settings"

echo "Smoke test passed: Open Tiles made the demo song's tiles, played it by itself, played it to the results, paused in the background, and opened the settings and the calibration."
echo "Smoke test passed: Open Tiles made the demo song's tiles, played it by itself, played it to the results, paused in the background, and opened the settings and the calibration." >> "$summary"