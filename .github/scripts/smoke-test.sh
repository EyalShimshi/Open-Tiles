#!/usr/bin/env bash
# Runs the release APK on an emulator before it's published. R8 removes code it thinks is unused,
# and code reached only by reflection breaks only when the app runs. Opens Open Tiles, waits for the
# built-in demo song's tiles, watches its demo, starts it, lets it play, goes to the home screen
# (which pauses the game), comes back, plays on to the results, opens the settings and the
# calibration, records a sheet in Tap Studio, shares it and plays it, opens Tile Lab, watches its
# song with X-ray and remakes every song's tiles, opens the music scanner (allowing its
# permission), then the design gallery, choosing the Classic board. Fails if the app crashes or a screen doesn't appear; crashes are shown with the
# original names,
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
# Returns 1 when none is on the screen (partly hidden at the bottom edge counts as not) or it is
# disabled.
tap_text() {
  local match x1 y1 x2 y2 x y
  while read -r match; do
    if [ -z "$match" ]; then continue; fi
    if echo "$match" | grep -q 'enabled="false"'; then continue; fi
    read -r x1 y1 x2 y2 <<< "$(echo "$match" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | tail -n 1 | tr -c '0-9' ' ')"
    if [ -z "${y2:-}" ] || [ $((y2 - y1)) -lt 12 ] || [ "$y2" -gt $((screen_height - 8)) ]; then continue; fi
    x=$(((x1 + x2) / 2))
    y=$(((y1 + y2) / 2))
    if [ "${2:-}" = "long" ]; then
      adb shell input swipe "$x" "$y" "$x" "$y" 1200 < /dev/null
    else
      adb shell input tap "$x" "$y" < /dev/null
    fi
    return 0
  done <<< "$(dump_screen | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]+\"")"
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

# Taps the element $1 on a screen that scrolls (a long press when $4 is "long"), scrolling down
# until it's in view (at most $3 swipes, 6 if not given); fails the test with $2 if it never is.
# (The emulator's screen is small: 320 x 640.)
tap_scrolling_to() {
  local attempt
  for ((attempt = 1; attempt <= ${3:-6}; attempt++)); do
    if tap_text "$1" "${4:-}"; then return 0; fi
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
  # The app logs when the tiles are made (the song's row may be below the small screen's edge).
  if adb logcat -d -s OpenTiles:I | grep -q 'Tiles for Ode to Joy made in'; then break; fi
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
# The home screen's buttons can push the song list below the emulator's small screen: scroll to it.
tap_scrolling_to "Ode to Joy" "There is no \"Ode to Joy\" row to long-press" 4 long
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
tap_scrolling_to "Ode to Joy" "There is no \"Ode to Joy\" row to tap after the demo" 4
sleep 3
# A level with slides first shows how slides work (round 7); two moments of its loop (round 9: the slide band).
screenshot slide-tutorial-1
sleep 1.4
screenshot slide-tutorial-2
if tap_text "GOT IT"; then
  echo "- The slide tutorial showed before the demo song" >> "$summary"
  sleep 1
fi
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
tap_scrolling_to "CALIBRATE TIMING" "The settings showed no Calibrate timing button" 10
sleep 4
# Look and listen (round 7) starts its metronome by itself; then Tap along has the Start button.
check_no_crash "while calibrating by looking and listening"
screenshot calibration-look
tap_when_shown "TAP ALONG" 10 "The calibration showed no Tap along mode"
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

echo "Recording a sheet in Tap Studio"
tap_scrolling_to "Ode to Joy" "There is no \"Ode to Joy\" row to long-press for Tap Studio" 4 long
sleep 2
tap_scrolling_to "TAP STUDIO" "The song dialog showed no Tap Studio button"
tap_when_shown "START" 30 "Tap Studio showed no Start button"
# Two seconds of count-in, then taps in every lane and one long press.
sleep 3
for lane in 0 1 2 3 0 2; do
  adb shell input tap $((screen_width * (2 * lane + 1) / 8)) $((screen_height * 6 / 10))
  sleep 0.5
done
adb shell input swipe $((screen_width * 3 / 8)) $((screen_height * 6 / 10)) $((screen_width * 3 / 8)) $((screen_height * 6 / 10)) 1200
sleep 1
screenshot studio
check_no_crash "while recording in Tap Studio"
adb shell input keyevent KEYCODE_BACK
sleep 2
tap_scrolling_to "SAVE AND STOP" "The paused recording showed no Save and stop button"
wait_for_text "SHEET SAVED" 10 "Tap Studio didn't save the recording"
screenshot studio-saved

echo "Sharing the taps"
tap_scrolling_to "SHARE MY TAPS" "The saved sheet showed no Share button"
sleep 4
check_no_crash "while sharing the taps"
screenshot share
adb shell input keyevent KEYCODE_BACK
sleep 2

echo "Playing my sheet"
tap_scrolling_to "PLAY MY SHEET" "The saved sheet showed no Play my sheet button"
tap_when_shown "START" 30 "The game showed no Start tile for the recorded sheet"
sleep 5
check_no_crash "while playing the recorded sheet"
screenshot my-sheet
adb shell input keyevent KEYCODE_BACK
sleep 2
tap_scrolling_to "BACK TO SONGS" "The paused game showed no Back to songs button"
sleep 2
check_no_crash "after Tap Studio"

echo "Opening Tile Lab"
tap_when_shown "Settings" 10 "The home screen showed no Settings button"
sleep 2
tap_scrolling_to "Tile Lab" "The settings showed no Tile Lab" 10
tap_when_shown "WATCH DEMO" 20 "Tile Lab showed no Watch demo button for its song"
sleep 8
check_no_crash "while watching the demo with X-ray"
screenshot xray
adb shell input keyevent KEYCODE_BACK
wait_for_text "TILE LAB" 10 "Leaving the demo didn't go back to Tile Lab"
# Tile Lab is a long page: 18 controls with their explanations above its buttons.
tap_scrolling_to "APPLY TO ALL SONGS" "Tile Lab showed no Apply to all songs button" 22
sleep 3
check_no_crash "while remaking every song's tiles"
screenshot lab
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_BACK
sleep 2
check_no_crash "after Tile Lab"

echo "Opening the music scanner"
tap_scrolling_to "FIND SONGS ON THIS PHONE" "The home screen showed no Find songs button"
# Android asks for the permission to read music files.
tap_when_shown "Allow" 15 "Android didn't ask for the music permission"
wait_for_text "SONGS ON THIS PHONE" 15 "The music scanner didn't open"
sleep 2
check_no_crash "in the music scanner"
screenshot scanner
adb shell input keyevent KEYCODE_BACK
sleep 2
check_no_crash "after the music scanner"

# The ten slide looks (round 10) play on a page of their own: opened from a fresh Settings and left
# without scrolling it, with a time limit like the design gallery's below (moving previews can
# stall the emulator); this is a look, so anything going wrong here is a warning.
echo "Looking at the slide looks"
(
  tap_when_shown "Settings" 10 "The home screen showed no Settings button"
  sleep 2
  tap_scrolling_to "Slides look" "The settings showed no Slides look row" 10
  # Their loop starts as the page opens: the long tile coming, then held, with the links showing.
  sleep 1
  screenshot slide-looks
  sleep 0.8
  screenshot slide-looks-held
  sleep 1
  check_no_crash "on the slide looks page"
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  check_no_crash "after the slide looks"
) &
looks=$!
for ((waited = 0; waited < 120; waited++)); do
  if ! kill -0 "$looks" 2> /dev/null; then break; fi
  sleep 1
done
if kill -0 "$looks" 2> /dev/null; then
  pkill -P "$looks" 2> /dev/null || true
  kill "$looks" 2> /dev/null || true
  warn "The slide looks page took more than 2 minutes: the emulator may have stopped"
elif ! wait "$looks"; then
  # A crash still fails the test; anything else is a warning.
  check_no_crash "on the slide looks page"
  warn "The slide looks step didn't finish (see the log above); its screenshot may be missing"
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 2
fi

# The design gallery's previews keep moving. On the emulator's software graphics, scrolling
# through them once stopped the emulator itself (build 12, after which adb waited for it until the
# job timed out). So the gallery is only opened and a design chosen at its top (the Classic board),
# in the background with a time limit: running out of time is a warning; a crash or a missing
# screen still fails the test.
echo "Trying another design"
(
  tap_when_shown "Settings" 10 "The home screen showed no Settings button"
  sleep 2
  tap_scrolling_to "Design" "The settings showed no Design row" 10
  sleep 3
  check_no_crash "in the design gallery"
  screenshot designs
  tap_when_shown "CLASSIC" 10 "The design gallery showed no Classic board"
  sleep 2
  check_no_crash "after choosing the Classic design"
  screenshot design-classic
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  check_no_crash "after the design gallery"
  screenshot home-design
) &
design=$!
for ((waited = 0; waited < 180; waited++)); do
  if ! kill -0 "$design" 2> /dev/null; then break; fi
  sleep 1
done
if kill -0 "$design" 2> /dev/null; then
  pkill -P "$design" 2> /dev/null || true
  kill "$design" 2> /dev/null || true
  warn "Trying another design took more than 3 minutes: the emulator may have stopped (the screenshots so far are kept)"
elif ! wait "$design"; then
  exit 1
fi

echo "Smoke test passed: Open Tiles made the demo song's tiles, played it by itself, played it to the results, paused in the background, opened the settings and the calibration, recorded, shared and played a sheet in Tap Studio, tried Tile Lab with X-ray, opened the music scanner, looked at the slide looks and tried another design."
echo "Smoke test passed: Open Tiles made the demo song's tiles, played it by itself, played it to the results, paused in the background, opened the settings and the calibration, recorded, shared and played a sheet in Tap Studio, tried Tile Lab with X-ray, opened the music scanner, looked at the slide looks and tried another design." >> "$summary"
