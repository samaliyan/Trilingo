#!/usr/bin/env bash
# Drives the app on a running emulator (with internet) via adb, saves screenshots + UI dumps to tests/ui/out
# and fails if a step cannot be done, if texts overlap, or if the app crashed.
set -uo pipefail
API="${1:-0}"
# What to run: "all" (the default: every part, one after another), a shard of the parallel run (s1 … s7, see
# SHARDS below), or part names ("class,import"): each run starts with the introduction of a fresh install.
SPEC="${2:-all}"
cd "$(dirname "$0")"
OUT="$PWD/out"; rm -rf "$OUT"; mkdir -p "$OUT"
PKG=io.github.samaliyan.trilingo
# Every adb call with a time limit: an emulator that hangs (it does not stop, it stops answering) kept a call
# waiting until the job's limit of an hour. (Calls already under "timeout N adb" run adb itself.)
ADB_BIN=$(type -P adb) || { echo "adb not found"; exit 1; }
adb() {
  case "${1:-}" in
    install|uninstall) timeout 300 "$ADB_BIN" "$@" ;;
    *) timeout 120 "$ADB_BIN" "$@" ;;
  esac
}
APK=../../app/build/outputs/apk/release/app-release.apk
FAILS=0
log() { echo "[ui] $*" | tee -a "$OUT/report.txt"; }
# after many failures the screen is not where the script thinks: each step only waits, for an hour in all, and says nothing new
fail() {
  log "FAIL: $*"; FAILS=$((FAILS+1))
  [ "$FAILS" -lt 12 ] || { log "stopped: $FAILS failures"; exit 1; }
}
[ -n "${RETRY:-}" ] && log "second try: the first emulator stopped by itself"
# The emulator itself sometimes stops (Android 14 on the test machines: "device offline", then no device). Every
# step after that would only wait and fail (adb logcat even waits for ever), so the run ends at once and leaves
# out/emulator_gone: the workflow then runs the part once more on a new emulator.
# dump runs inside $(nfind …), a subshell: its exit would end only that, so it stops the script itself ($$ is the
# script's own number in a subshell too), whose trap then ends it once the subshell is over.
emulator_gone() {
  local k
  for k in 1 2 3; do [ "$(timeout 10 adb get-state 2>/dev/null)" = device ] && return 0; sleep 5; done
  log "FAIL: the emulator stopped (no device): the rest of this part is not run" >&2
  tail -n 300 "$OUT/logcat_live.txt" > "$OUT/logcat_last.txt" 2>/dev/null
  touch "$OUT/emulator_gone"
  kill -TERM $$ 2>/dev/null
  exit 3
}
trap 'exit 3' TERM

dump() {
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; timeout 15 adb exec-out cat /sdcard/ui.xml > "$OUT/.ui.xml"
  [ -s "$OUT/.ui.xml" ] || emulator_gone
  # a slow emulator sometimes shows "<system app> isn't responding": wait for it (not part of the app)
  if grep -q "t responding" "$OUT/.ui.xml" 2>/dev/null; then
    local w; w=$(python3 find_node.py "$OUT/.ui.xml" "Wait")
    [ -n "$w" ] && { echo "[ui] (closed a system 'not responding' dialog)" >> "$OUT/report.txt"; adb shell input tap $w; sleep 2; }
    timeout 30 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; timeout 15 adb exec-out cat /sdcard/ui.xml > "$OUT/.ui.xml"
  fi
}
shot() {      # shot NAME [wait] → screenshot, UI dump and overlap check
  sleep "${2:-1.2}"
  dump
  adb exec-out screencap -p > "$OUT/$1.png"
  dump; cp "$OUT/.ui.xml" "$OUT/$1.xml"
  python3 check_layout.py "$OUT/$1.xml" "$PKG" >> "$OUT/report.txt" || fail "layout problem on $1"
  log "shot $1"
}
nfind() { dump; python3 find_node.py "$OUT/.ui.xml" "$1" "${2:-}"; }
# heard LABEL [REGEX] → true when a screen reader finds it (the plain dump also lists what is hidden from one)
heard() {
  timeout 30 adb shell uiautomator dump --compressed /sdcard/ui.xml > /dev/null 2>&1
  timeout 15 adb exec-out cat /sdcard/ui.xml > "$OUT/.heard.xml"
  [ -s "$OUT/.heard.xml" ] || emulator_gone
  [ -n "$(python3 find_node.py "$OUT/.heard.xml" "$1" "${2:-}")" ]
}
tap() {
  local p; p=$(nfind "$1" "${2:-}")
  if [ -z "$p" ]; then fail "cannot find '$1'"; return 1; fi
  adb shell input tap $p; sleep 0.8; return 0
}
tap_any() { for l in "$@"; do p=$(nfind "$l"); if [ -n "$p" ]; then adb shell input tap $p; sleep 1; return 0; fi; done; fail "none of: $*"; return 1; }
longpress() { local p; p=$(nfind "$1" "${2:-}"); [ -n "$p" ] || { fail "cannot find '$1'"; return 1; }; set -- $p; adb shell input swipe $1 $2 $1 $2 900; sleep 0.8; }
expect() { [ -n "$(nfind "$1" "${2:-}")" ] && log "ok: sees '$1'" || fail "expected '$1' on screen"; }
expect_not() { [ -z "$(nfind "$1" "${2:-}")" ] && log "ok: no '$1'" || fail "did not expect '$1'"; }
# wait_for LABEL [REGEX] [seconds] → waits until it appears (translation answers come from the internet)
wait_for() {
  local t="${3:-15}" r i
  for r in 0 1 2; do
    for i in $(seq 1 "$t"); do [ -n "$(nfind "$1" "${2:-}")" ] && { log "ok: sees '$1'"; return 0; }; sleep 1; done
    # the translation service sometimes refuses a test machine that asks very often: wait and press Try again (twice at most)
    [ "$r" -lt 2 ] && [ -n "$(nfind "service did not answer" "^The translation service (did not answer|asks for a short break)\.$")" ] || break
    log "the translation service did not answer: Try again ($((r + 1)))"; sleep 10; tap "Try again" "^Try again$" > /dev/null
  done
  fail "expected '$1' within ${t}s"; return 1
}
# A corrected word: "Did you mean", "Showing results for", or (1.94) the dictionary's closest word when the service had no answer
CORRECTED="^(Did you mean|Showing results for|The translation service (did not answer|has nothing for this)\. The closest word in the built-in dictionary:)$"
back() { adb shell input keyevent KEYCODE_BACK; sleep 0.8; }
open_app() { adb shell am start -a io.github.samaliyan.trilingo.OPEN -f 0x14000000 -n "$PKG/.MainActivity" > /dev/null; sleep 2.5; }
# type_text TEXT (spaces as %s) → types into the focused field, then reads the field back: the emulator
# keyboard sometimes drops or swaps letters (Calss for Class). A wrong field is emptied and typed again.
type_text() {
  local want="${1//%s/ }" got n before c typed now="${1//%s/ }" send try
  dump; before=$(python3 focused_text.py "$OUT/.ui.xml")
  for try in 1 2 3 4 5 6; do
    # spaces as %s and the whole text in single quotes for the phone's shell: a bare space ends the text
    # ("Hallo Karim, …" typed only "Hallo"), and ? or * would be file patterns there
    send="${now// /%s}"
    send="${send//\'/\'\\\'\'}"
    adb shell "input text '$send'"
    # a slow emulator may still be typing: read the field until it shows the text or stops changing
    local prev="" k
    for k in 1 2 3 4 5 6 7 8; do
      sleep 0.3
      dump
      got=$(python3 focused_text.py "$OUT/.ui.xml")
      [ "$got" = "__NONE__" ] && return 0                  # no text field focused (nothing to check)
      case "$got" in *"$want"*) return 0 ;; esac
      [ "$k" -gt 2 ] && [ "$got" = "$prev" ] && break      # stable and still wrong
      prev="$got"
    done
    # a slow emulator drops the end of a long text (Android 14 drawing for itself): type only what is missing
    typed="${got#"$before"}"
    if [ -n "$typed" ] && [ "${want#"$typed"}" != "$want" ]; then
      log "typed '$want' but the field shows '$got' — typing the rest"
      adb shell input keyevent KEYCODE_MOVE_END
      now="${want#"$typed"}"
      continue
    fi
    now="$want"
    log "typed '$want' but the field shows '$got' — typing it again"
    # nothing typed reached the field (it still shows what it showed before): the keyboard lost its link to
    # the field (a tap on a button next to it); a tap on the field links it again
    if [ "$got" = "$before" ]; then
      c=$(python3 focused_text.py "$OUT/.ui.xml" --center)
      [ "$c" != "__NONE__" ] && adb shell input tap $c && sleep 0.5
    fi
    n=${#got}
    adb shell input keyevent KEYCODE_MOVE_END
    [ "$n" -gt 0 ] && adb shell input keyevent $(for i in $(seq 1 "$n"); do printf 'KEYCODE_DEL '; done)
    sleep 0.3
    dump; before=$(python3 focused_text.py "$OUT/.ui.xml")
  done
  fail "could not type '$want' (the field shows '$got')"
}
# no internet, and back
net_off() { adb shell cmd connectivity airplane-mode enable 2>/dev/null || { adb shell settings put global airplane_mode_on 1; adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true; }; adb shell svc wifi disable; adb shell svc data disable; sleep 4; }
net_on() { adb shell cmd connectivity airplane-mode disable 2>/dev/null || { adb shell settings put global airplane_mode_on 0; adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false; }; adb shell svc wifi enable; adb shell svc data enable; sleep 8; }
# turn 1 → sideways, turn 0 → upright; waits until the screen has turned and fails when it does not. Said again every three
# seconds: reading the screen while a turn is still to come puts the old direction back (Android 14)
turn() {
  local i wh
  for i in 1 2 3 4 5; do
    adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"
    [ "$API" -ge 31 ] && adb shell wm user-rotation lock "$1" > /dev/null 2>&1
    sleep 3; dump
    # (how far the page reaches: an open panel's window need not start at 0,0)
    wh=$(python3 -c 'import re,sys; b=[tuple(map(int,m)) for m in re.findall(r"\]\[(\d+),(\d+)\]", open(sys.argv[1]).read())]; print(*(max(c) for c in zip(*b)) if b else "")' "$OUT/.ui.xml")
    set -- "$1" $wh
    [ "$1" = 1 ] && [ "${2:-0}" -gt "${3:-0}" ] && { sleep 1; return 0; }
    [ "$1" = 0 ] && [ "${2:-0}" -lt "${3:-0}" ] && { sleep 1; return 0; }
  done
  fail "the screen did not turn ($1: $wh)"
  adb shell dumpsys window displays | grep -i "rotation" | head -12 | sed 's/^/[turn] /' >> "$OUT/report.txt"
  return 1
}
# connected, but no server answers (a blocked service, a very bad network): what the phone sends to a web server is thrown
# away. (A proxy that is not there does not do it: Android then connects without one.)
DEAD=""
net_dead() {
  local t p
  for t in iptables ip6tables; do for p in tcp udp; do adb shell "su 0 $t -I OUTPUT -p $p --dport 443 -j DROP" > /dev/null 2>&1; done; done
  if adb shell "su 0 iptables -S OUTPUT" 2>/dev/null | grep -q "dport 443 -j DROP"; then DEAD=1; else fail "the servers could not be made silent"; fi
}
net_alive() {
  local t p
  for t in iptables ip6tables; do for p in tcp udp; do adb shell "su 0 $t -D OUTPUT -p $p --dport 443 -j DROP" > /dev/null 2>&1; done; done
  DEAD=""; sleep 2
}
# 2.10: Back in a round with an answer given: it asks, and Stop leaves
stop_round() {
  back
  expect "asked before the round is left" "^Stop this round\? (Your answers so far are kept|Next time it starts again from the first question)\.$"
  tap "Stop" "(?i)^stop$"
}
clear_field() { tap "Clear" > /dev/null || true; }
# pass_intro → past the introduction with its questions as they are (German, A1, Persian): Next on the questions (more
# than once where they do not fit on one screen), then Skip. Builds before 2.09 have Skip on their first page; without an
# introduction on the screen nothing is tapped. A new install starts slowly: its first page is waited for.
pass_intro() {
  local i
  wait_for "the first page of a new install" "^(Next|Skip|Type a word)$" 20 || return 1
  for i in 1 2 3 4; do
    [ -n "$(nfind "Skip" "^Skip$")" ] && { tap "Skip" "^Skip$"; sleep 2; break; }
    [ -n "$(nfind "Next" "^Next$")" ] || break
    tap "Next" "^Next$"; sleep 1
  done
  expect_not "the introduction still open" "^(Next|Skip)$"
}
# choose ROW OPTION → a row of Settings with a list of choices (once more when a page still moving took the first tap)
choose() {
  scroll_to "$1" "^$1$"; sleep 0.5; tap "$1" "^$1$"; sleep 0.5
  if [ -z "$(nfind "$2" "^$2$")" ]; then
    sleep 1.5; [ -n "$(nfind "$2" "^$2$")" ] || { tap "$1" "^$1$"; sleep 1; }
  fi
  tap "$2" "^$2$"; sleep 1.5
}
# scroll_to LABEL [REGEX] → scrolls the screen down in small steps until it is visible (fails if never)
scroll_to() {
  local i
  for i in $(seq 1 24); do
    [ -n "$(nfind "$1" "${2:-}")" ] && return 0
    # small swipes in the upper half: the keyboard may cover the lower half
    if [ "$i" -le 12 ]; then adb shell input swipe 540 1100 540 650 400; else adb shell input swipe 540 650 540 1100 400; fi
    sleep 0.6
  done
  [ "${3:-}" = quiet ] || fail "could not scroll to '$1'"; return 1
}
# scroll_down_to LABEL [REGEX] → down a long list (up to 30 swipes), for a row far below the first screen
scroll_down_to() {
  local i
  for i in $(seq 1 30); do
    [ -n "$(nfind "$1" "${2:-}")" ] && return 0
    adb shell input swipe 540 1500 540 700 400; sleep 0.6
  done
  fail "could not scroll down to '$1'"; return 1
}
# scroll_top → back to the top of the screen
scroll_top() { local i; for i in 1 2 3 4 5 6; do adb shell input swipe 540 650 540 1500 300; sleep 0.4; done; }
# scroll_side_to LABEL REGEX ROW_REGEX → a row that moves sideways (the kinds of My class): swipes it to the left,
# at the height of a node of the row (ROW_REGEX), until LABEL is on screen
scroll_side_to() {
  local i p
  for i in $(seq 1 8); do
    [ -n "$(nfind "$1" "$2")" ] && return 0
    p=$(python3 find_node.py "$OUT/.ui.xml" "row" "$3")
    [ -n "$p" ] || { fail "no row to move for '$1'"; return 1; }
    adb shell input swipe 900 "${p#* }" 250 "${p#* }" 400; sleep 0.6
  done
  fail "could not move the row to '$1'"; return 1
}
# into_reach LABEL → moves the row up if it sits at the bottom edge of the screen: a swipe that starts
# there is taken by the system's gesture bar (Android 10+) and never reaches the list
into_reach() {
  local label="$1" p h i
  h=$(adb shell wm size | tr -d '\r' | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f2)
  for i in 1 2 3; do
    p=$(nfind "$label"); [ -n "$p" ] || return 1
    [ "${p#* }" -lt $((h - 350)) ] && return 0
    adb shell input swipe 540 1100 540 800 400; sleep 0.6
  done
  return 0
}
# keyboard_up [seconds] → true once the keyboard is shown (a slow emulator needs a few seconds)
keyboard_up() {
  # its own counter (a shared "i" made tab() skip opening the app again after a Back had left it)
  local i
  for i in $(seq 1 "${1:-8}"); do
    [ "$(adb shell dumpsys input_method | grep -c "mInputShown=true")" -gt 0 ] && return 0
    sleep 1
  done
  return 1
}
# tab NAME → taps a tab of the bottom bar (Translate, Learn, Practice, Me). On Translate the bar makes room
# for the keyboard, so an open keyboard is closed first.
tab() {
  # the keyboard covers the tab bar (and on a slow phone it may come up again a moment later); a Back on an
  # empty Translate home leaves the app: then the app is opened again
  local i
  for i in 1 2 3 4; do
    [ -n "$(nfind "$1 tab" "^$1\$")" ] && break
    if keyboard_up 1; then back; sleep 0.5
    elif [ "$i" -ge 2 ]; then open_app
    fi
  done
  [ -z "$(nfind "$1 tab" "^$1\$")" ] && shot "zz_no_tab_$1" 0.2
  tap "$1 tab" "^$1\$"
  sleep 0.7
}

# wait_result [seconds] → waits for any translation card (1.94: the learned language's card comes first, so the
# other card may be under the keyboard)
wait_result() { wait_for "a translation" "^(ENGLISH|GERMAN|PERSIAN)$" "${1:-20}"; }
# meaning_first [on|off] → sets Settings › Meaning first (1.94: no switch on the result itself), back on Translate;
# without a state it is turned over. Set to a state: a step missed once must not leave it on for the rest of the run.
meaning_first() {
  open_app; back; tab Me; scroll_to "Settings" "^Settings$"; tap "Settings" "^Settings$"; sleep 1
  scroll_to "Meaning first" "^Meaning first$"
  local now; now=$(python3 switch_state.py "$OUT/.ui.xml" "Meaning first")
  if [ -z "${1:-}" ] || { [ "$1" = on ] && [ "$now" != true ]; } || { [ "$1" = off ] && [ "$now" != false ]; }; then
    tap "Meaning first" "^Meaning first$"; sleep 0.5
  fi
  back; open_app
}

# ------------------------------------------------------------------ parts and shards
# The test in parts, in the order of this file. Each part is one block below ("if part NAME"); the parallel run
# gives each shard a few parts, about 20 minutes each on the slower emulator.
ALL_PARTS="words grammar placement saved drills learn textwords lookups recent settings widgets screen import classdrills class dayword update"
declare -A SHARDS=(
  [s1]="grammar placement"            # one chain: the lesson's states, then the level found
  [s2]="words lookups screen"
  [s3]="saved textwords learn"        # the word saved and the folder made are used by Words from a text
  [s4]="drills recent dayword"        # dayword clears the app's data: last
  [s5]="settings widgets"
  [s6]="import classdrills update"              # the self-update uninstalls the app: last of all
  [s7]="class"
)
case "$SPEC" in
  all) PARTS="$ALL_PARTS" ;;
  s[0-9]*) PARTS="${SHARDS[$SPEC]:-}"; [ -n "$PARTS" ] || { echo "no shard $SPEC"; exit 2; } ;;
  *) PARTS="${SPEC//,/ }"
     for p in $PARTS; do case " $ALL_PARTS " in *" $p "*) ;; *) echo "no part '$p' (parts: $ALL_PARTS)"; exit 2 ;; esac; done ;;
esac
RAN="" PREV=""
# part NAME → true when this run has that part (it is then counted as run)
part() { case " $PARTS " in *" $1 "*) log "== part $1"; PREV="${RAN##* }"; RAN="$RAN $1"; return 0 ;; esac; return 1; }
# ran NAME → the part has run in this run; after NAME (in a part's first lines) → it is the part run just before
ran() { case " $RAN " in *" $1 "*) return 0 ;; esac; return 1; }
after() { [ "$PREV" = "$1" ]; }
# What a part finds when the parts before it ran: made here when they did not (a shard or a partial run).
# seed_saved: Tisch saved and the folder Class (as the part "saved" leaves them)
SEEDED_SAVED=""
seed_saved() {
  { ran saved || [ -n "$SEEDED_SAVED" ]; } && return 0
  SEEDED_SAVED=1; log "(seed: Tisch saved, the folder Class)"
  open_app; type_text "Tisch"; wait_result 25
  keyboard_up 1 && back
  scroll_to "Save word" "^Save word$" && tap "Save word" "^Save word$"
  expect "seed: Tisch saved" "^Remove from saved words$"
  open_app; back; tab Me; tap "Saved words"; sleep 1
  tap "+ New folder"; type_text "Class"; tap_any "OK" "Ok"; sleep 1
  back; [ -n "$(nfind "Search saved words")" ] && back
  open_app
}
# voice_lost: Google's own voice engine on the test machine lost its German voice: it downloads it twice at once, and the second
# installation may delete the files of the first (its log: app_voices…/pipeline, No such file). Only with that proof its data
# is cleared, so that it gets the voice anew, and the step is done again; any other failure of the voice stays a failure.
VOICE_LOST=0
voice_lost() {
  local n
  [ -n "$(nfind "voice stopped" "^The phone's voice stopped working$")" ] || return 1
  n=$(grep -c "FileNotFoundException.*com.google.android.tts/app_voices" "$OUT/logcat_live.txt" 2>/dev/null)
  [ "${n:-0}" -gt "$VOICE_LOST" ] || return 1
  VOICE_LOST=$n; log "(the test machine's voice engine lost its German voice: its data is cleared, the step is done again)"
  tap_any "Close" "CLOSE"; adb shell pm clear com.google.android.tts > /dev/null; adb shell am force-stop "$PKG"; sleep 2
}
seed_lookup() { open_app; type_text "$1"; wait_result 25; keyboard_up 1 && back; }
# seed_recent: the words of Recent the part "recent" looks for (house and the misspelt hous, fernsehen, Gift)
seed_recent() {
  ran words || {
    log "(seed: house and hous looked up)"
    seed_lookup house
    open_app; type_text "hous"; wait_for "a correction" "$CORRECTED" 20
    [ -n "$(nfind "Did you mean" "^Did you mean$")" ] && tap "Did you mean house? Tap to translate it"
    sleep 2
  }
  ran grammar || { log "(seed: fernsehen looked up)"; seed_lookup fernsehen; }
  ran lookups || { log "(seed: Gift looked up)"; seed_lookup Gift; }
}
# seed_explanations_english: the grammar lessons explained in English (as the part "grammar" leaves them)
seed_explanations_english() {
  log "(seed: grammar explanations in English)"
  open_app; back; tab Practice
  scroll_to "Grammar reference"; tap "Grammar reference"; sleep 1.5
  tap "Explanations in Persian. Change"; tap "English" "^English$"; sleep 1
  back
}

log "API $API · $SPEC: $PARTS"
adb install -r "$APK" || { echo "install failed"; exit 1; }
timeout 30 adb logcat -c
# the phone's log as it goes, kept in out/: when the emulator stops by itself, its last lines say what it was doing
"$ADB_BIN" logcat -v time > "$OUT/logcat_live.txt" 2>&1 &
LOGCAT_PID=$!
# the app drawn with OpenGL (the workflow also starts the emulator without Vulkan)
[ "$API" -ge 29 ] && adb shell setprop debug.hwui.renderer skiagl
# The emulator's own launcher or Google services can hang while it starts, and their "isn't responding" then comes back over
# the app every few seconds: no such dialogs. The app itself hanging is looked for in the log, at the end.
adb shell settings put global hide_error_dialogs 1
adb shell settings put global window_animation_scale 0

# 1. First start: the introduction (its questions, then three pages), then the main screen, keyboard down
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null; sleep 3
shot 00_intro_1
# 2.09: the learning profile is asked first, all of it on the first screen (German, A1 and Persian unless changed),
# each question in Persian too; nothing to skip here
expect "Your languages"
expect_not "Skip" "^Skip$"
expect_not "More below" "^More below$"
expect "the language in Persian" "^کدام زبان را یاد می‌گیرید؟$"
expect "learning: German" "^I'm learning: German$"
# 2.03: the level is asked too (A1 for a new learner); the parts below use A2
expect "level A1" "^My level: A1$"
expect "what A1 means" "^New to the language, or a few words$"
expect "test for who is not sure" "^Not sure\? Take a short test$"
expect "explanations: Persian" "^Explanations in: Persian$"
# left with Back before it is answered: asked again at the next start
back
# (a slow emulator is still closing it: waited for)
for i in $(seq 1 12); do [ -z "$(nfind "Your languages")" ] && break; sleep 1; done
expect_not "Your languages"
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null; sleep 3
expect "Your languages"
tap "level A2" "^My level: A2$"
expect "what A2 means" "^Simple sentences about everyday things$"
tap "Next" "^Next$"; shot 00_intro_2 0.6
expect "Translate in a moment"
expect "Skip" "^Skip$"
tap "Where your texts go" "^Where your texts go$"; sleep 1
expect "what is sent" "^Text you translate → Google or MyMemory$"
back
# swipe to the next page
adb shell input swipe 900 1000 150 1000 200; sleep 1
if [ -n "$(nfind "Translate in a moment")" ]; then      # a busy emulator loses a swipe now and then: once more
  log "the swipe did not arrive: again"; adb shell input swipe 900 1000 150 1000 300; sleep 1.5
fi
shot 00_intro_3 0.6
expect "Keep what you learn"
tap "Next" "^Next$"; shot 00_intro_4 0.6
expect "Learn from real texts"
tap "Get started"
sleep 2.5
shot 01_first_start
# 1.43+: from the app icon the keyboard stays down, so the tab bar is seen; a tap on the field brings it up
if keyboard_up 3; then fail "keyboard open on first start (it hides the tab bar)"; back; sleep 1
else log "ok: keyboard down on first start"; fi
expect "Learn tab" "^Learn$"
expect "Me tab" "^Me$"
tap "search field" "^Type a word$" > /dev/null || true
if keyboard_up 10; then log "ok: keyboard up after a tap on the field"; back; sleep 1
else fail "keyboard not up after a tap on the field"; fi
# (waited for: a slow emulator may still be hiding the keyboard)
wait_for "English · German · Persian" "" 15
expect "Type a word"

if part words; then
# 2. English word → Persian + German, with meanings
open_app
type_text "house"
wait_result 20
shot 02_english_house 1.5
expect "From English · detected"
back
expect "GERMAN"
expect "Haus" "Haus"
if [ -n "$(nfind "Translated by MyMemory")" ]; then log "Google did not answer (MyMemory used): meaning groups not checked"; else expect "Noun" "^Noun$"; fi

# 2a. Suggestions while typing, German articles, umlauts typed without dots
clear_field
type_text "dicti"
wait_for "Translate dictionary" "" 8
shot 02a_suggestions 0.5
tap "Translate dictionary"
wait_for "GERMAN" "" 20
shot 02a2_dictionary_result 1
expect "das Wörterbuch" "das Wörterbuch"
open_app
type_text "Haus"
wait_for "German noun: das Haus" "^German noun: das Haus" 20
back
shot 02a3_german_noun 1
expect "die Häuser" "die Häuser"
open_app
type_text "mude"
wait_for "a correction" "$CORRECTED" 20
back
shot 02a4_umlaut_fixed 1
expect "müde" "^müde$"
expect "tired" "(?i)tired"

# 2a5. Phrasal verbs (English) and prefix verbs (German); examples also for the English translation
open_app
type_text "give"
wait_result 20
back
if [ -n "$(nfind "Translated by MyMemory")" ]; then log "Google did not answer: phrasal verbs (need word types) skipped"; open_app; type_text "x"; else
scroll_to "Phrasal verbs"
tap "Phrasal verbs"
sleep 2
shot 02a5_phrasal_verbs 1
scroll_to "give up" "^give up$"        # 1.25: taller rows (48dp speaker buttons)
expect "give up" "^give up$"
scroll_to "stop trying; quit"
tap "give up" "^give up$"
wait_for "From English" "^From English" 20
shot 02a6_give_up_result 1
fi
open_app
type_text "kommen"
wait_result 20
back
scroll_to "Prefix verbs" "^(Phrasal verbs|Prefix verbs)$"      # 2.17: the Notebook style is a little taller
tap "Prefix verbs" "^(Phrasal verbs|Prefix verbs)$"
sleep 3
shot 02a7_prefix_verbs 1
expect "bekommen" "^bekommen$"
expect_not "gekommen" "^gekommen$"
expect "German has no phrasal verbs" "^German has no phrasal verbs"
back
open_app
type_text "Haus"
wait_result 20
back
scroll_to "Examples"; tap "Examples"
wait_for "English tab" "^English: " 10
tap "English tab" "^English: "
sleep 5
wait_for "example sentences" "([.!?]$)|^No examples found" 40
shot 02a8_examples_english_tab 1
expect "house" "(?i).*\\bhouse\\b.*"
back
clear_field
type_text "x"

# 2b. Misspelled word → "Did you mean", tap it
clear_field
type_text "hous"
# "Did you mean house" (tap it), or, when the service itself suggests house (be7b7ee), house shown at once
wait_for "a correction" "$CORRECTED" 20
shot 02b_did_you_mean 1
expect "house" "^house$"
if [ -n "$(nfind "Did you mean" "^Did you mean$")" ]; then
  tap "Did you mean house? Tap to translate it"
else
  log "ok: hous corrected at once (the service suggested house)"
fi
wait_for "Haus" "Haus" 10
expect_not "Did you mean"
clear_field
type_text "Schmeterling"
# Unknown misspelled word: the corrected word is translated right away
wait_for "a correction" "$CORRECTED" 25
shot 02c_corrected_german 1
expect "Schmetterling" "^Schmetterling$"
scroll_to "butterfly" "(?i)butterfly"   # 1.25: the word group row and taller rows push it down
expect "butterfly" "(?i)butterfly"
# 2.01: a word in no dictionary is not translated: the words it may be, the service's guess only when asked
clear_field
type_text "kumm"
# (2.10: MyMemory does not say whether it knows a word: its answer is shown as the guess it is, with the same words offered)
GUESS_NOTE="^Not in a dictionary: this is only the translation service’s guess\.$"
wait_for "not a word" "(^“kumm” is not a word we know$|$GUESS_NOTE)" 20
expect "komm offered" "^komm$"
if [ -n "$(nfind "MyMemory's guess" "$GUESS_NOTE")" ]; then log "Google did not answer: MyMemory's guess is marked as one"; else expect_not "no made-up meaning" ".*(تقدیر|کوم).*"; fi
shot 02d_unknown_word 0.5
tap "komm" "^komm$"
wait_for "komm read as German" "^From German.*" 20
shot 02d2_komm 1
scroll_to "komm translated" "(?i)^come.*" && log "ok: sees 'komm translated'"     # under the keyboard on a small screen
scroll_top
# 1.9: two mistakes and sound-alike letters are understood; more spellings to choose from
clear_field
type_text "Kuehlschrank"
wait_for "two mistakes" "$CORRECTED" 25
expect "Kühlschrank" "^Kühlschrank$"
shot 02c2_two_mistakes 1
clear_field
type_text "Termien"
wait_for "Termin" "$CORRECTED" 25
wait_for "other spellings" "^Other spellings$" 10
shot 02c3_other_spellings 1

# 3. German word → English + Persian
clear_field
type_text "Schmetterling"
wait_for "From German · detected" "" 20
shot 03_german_word 1.5
scroll_to "butterfly" "(?i)butterfly"   # 1.31: the word-kind chip row pushes it down
expect "butterfly" "(?i)butterfly"
scroll_top

# 3b. Examples (Tatoeba) and conjugation (built in)
back        # keyboard
scroll_to "Examples"; tap "Examples"
wait_for "example sentences" "([.!?]$)|^No examples found" 40
shot 03b_examples_german 1
expect "butterfly|Butterfly" "(?i)butterfly"
back
open_app
type_text "habe"
wait_result 20
back        # keyboard
shot 03c_habe_result 1
scroll_to "Conjugation"; tap "Conjugation"      # 1.94: the actions under the translations
sleep 1
shot 03d_conjugation_german 1
expect "hast" "^hast$"
expect "Präsens"
tap "English: have"
shot 03e_conjugation_english 1
expect "has" "^has$"
wait_for "Persian tab" "^Persian: " 15
tap "Persian tab" "^Persian: "
shot 03f_conjugation_persian 1
expect "دارم" "^دارم$"
adb shell input swipe 540 1700 540 500 300; sleep 0.8
shot 03g_conjugation_persian_scrolled 1
back
# 2.09: two Persian words for one German word (die Bank): the second meaning comes to the same card, and goes alone
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'بانک' -n $PKG/.MainActivity" > /dev/null
wait_for "From Persian" "^From Persian" 20
tap "Save word" "^Save word$"; sleep 1
expect "Bank saved" "^Remove from saved words$"
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'نیمکت' -n $PKG/.MainActivity" > /dev/null
wait_for "not saved with this meaning" "^Save word$" 20
tap "Save word" "^Save word$"; sleep 1
expect "saved with it too" "^Remove from saved words$"
# (the card has بانک too: the star asks what to take off)
tap "Remove from saved words" "^Remove from saved words$"; sleep 1
expect "asked first" "^Remove die Bank\?$"; shot 03g2_star_question 1
expect "or the word" "^The whole word$"
tap "Only this meaning" "^Only this meaning: "; sleep 1
expect "only this meaning" "^Meaning removed. die Bank stays saved.$"
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'بانک' -n $PKG/.MainActivity" > /dev/null
wait_for "still saved" "^Remove from saved words$" 20
tap "Remove from saved words" "^Remove from saved words$"; sleep 1
expect "the word removed" "^Removed from saved words$"
# 2.10: a Persian word with two meanings (در: in, door): the other one is a tap away and changes the whole page
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'در' -n $PKG/.MainActivity" > /dev/null
wait_for "From Persian" "^From Persian" 20
wait_for "in is the meaning shown" "^in \(داخل\), the meaning shown$" 15; shot 03g4_meanings_in 1
tap "door" "^Show the meaning door · die Tür$"
wait_for "die Tür" "^(die )?Tür$" 15
expect "door is the meaning shown" "^door · die Tür, the meaning shown$"; shot 03g5_meanings_door 1
# 2.11: the words of "in" (at, to, about) are not open under "door": one tap shows them
if scroll_to "Other words" "^Other words, (English|German)$" quiet; then
  expect_not "the kind of the other meaning" "^Preposition$"
  shot 03g5b_other_meanings 0.5
  tap "Other words" "^Other words, (English|German)$"
  expect "the words of the other meaning" "^Preposition$"
  scroll_top
elif [ -n "$(nfind "Translated by MyMemory")" ]; then log "(MyMemory answered: no words by kind)"
else fail "the other meaning's words are not behind a tap"; fi
# … and is remembered; from the word group ("The house · see all") the word opens with the meaning it has there
scroll_to "in" "^Show the meaning in \(داخل\)$"; tap "in" "^Show the meaning in \(داخل\)$"
wait_for "in again" "^in \(داخل\), the meaning shown$" 15
scroll_to "the word group" "^.* · see all [0-9]+$"; tap "the word group" "^.* · see all [0-9]+$"; sleep 1
scroll_down_to "door in the group" ".*die Tür.*"; shot 03g6_group_door 0.5
tap "door in the group" ".*die Tür.*"
wait_for "opened as door" "^door · die Tür, the meaning shown$" 20; shot 03g7_opened_as_door 1
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'رفتن' -n $PKG/.MainActivity" > /dev/null
wait_for "its answer" "^gehen$" 20
wait_for "From Persian" "^From Persian" 20
# 2.09: the star of a Persian word saves the German one (gehen), and takes it out again
expect "the star of a Persian word" "^Save word$"; tap "Save word" "^Save word$"; sleep 1
expect "saved" "^Remove from saved words$"
tap "Remove from saved words" "^Remove from saved words$"; sleep 1
expect "not saved any more" "^Save word$"
# the Undo bar stands over the page's foot for 8 seconds, on top of the button when the service's answer is long
for i in $(seq 1 15); do [ -z "$(nfind "Undo bar" "^Undo$")" ] && break; sleep 1; done
scroll_to "Conjugation"; tap "Conjugation"
sleep 1
shot 03h_conjugation_from_persian 1
expect "می‌روم" "^می.روم$"
tap "English: go"
expect "went" "^went$"
# 1.10: example sentences of one tense (the first tense card's Examples button)
tap "tense examples" "^Example sentences in the .* of go$"
wait_for "tense examples" "^(Listen in English\..*|No sentences found with this tense yet\.)$" 30
shot 03h2_tense_examples 1
expect "tense sentences" "^Listen in English\."
back
back
scroll_to "Examples"; tap "Examples"
# 1.21: the speaker buttons make the cards taller; the source line may be below the screen
wait_for "examples result" "^(Sentences from Tatoeba|No examples found|Read aloud in English)" 25
shot 03i_examples_persian 1
back
open_app
type_text "house"
wait_result 20
back
scroll_to "Examples"          # 1.21: the word group row ("At home · see all") sits above it
expect "Examples"
expect_not "Conjugation"      # "house" is mainly a noun

# 3j. German examples for a word typed in lower case (Tatoeba needs "Tisch", not "tisch")
open_app
type_text "tisch"
wait_result 20
back
scroll_to "Examples"; tap "Examples"
wait_for "example sentences" "([.!?]$)|^No examples found" 40
shot 03j_examples_tisch 1
expect "a sentence with Tisch" "(?i).*\\btisch.*[.!?]$"
expect_not "No examples found"
back

# 3j2. Word family: one closed line below the translations ("Word family  Freundschaft, freundlich ›"); tapped, a
# row per word with its kind and Persian meaning; a word tapped is translated; the card stays open for the next word
open_app
type_text "Freund"
wait_result 20
back        # keyboard
scroll_to "closed word family" "^Word family: .*freundlich.*Collapsed"
# (the card may show only its upper edge at the bottom of the screen: scrolled until its words are seen)
scroll_to "the family's words" "^Freundschaft, .*freundlich" && log "ok: sees 'the family's words'"
expect_not "no rows while closed" "^freundlich$"
shot 03j2_family_closed 0.5
tap "closed word family" "^Word family: .*Collapsed"
scroll_to "freundlich row" "^freundlich$"
expect "open word family" "^Word family: .*Expanded"
expect "freundlich's Persian meaning" "^مهربان$"
expect "the word itself" "^this word$"
shot 03j3_family_open 0.5
tap "freundlich row" "^freundlich$"
wait_for "freundlich translated" "^From German" 20
expect "the word looked up" "^freundlich$"
scroll_to "still open for the next word" "^Word family: .*Expanded"
scroll_to "Freund in freundlich's family" "^Freund$"
shot 03j4_family_next_word 0.5
scroll_to "open word family again" "^Word family: .*Expanded"
tap "open word family" "^Word family: .*Expanded"        # closed again: the default for the steps below
expect "closed again" "^Word family: .*Collapsed"
scroll_top
fi  # part words

if part grammar; then
# 3k. Grammar: the Grammar button of a word (fernsehen → separable verbs), the lesson, the Grammar screen and its search
open_app
type_text "fernsehen"
wait_result 20
back
# 1.94: the main forms under the language line; the actions under the translations, family and word groups
expect "fernsehen's forms" "^sieht fern · sah fern · hat ferngesehen$"
scroll_to "Grammar" "^Grammar$"
shot 03k_fernsehen_actions 1
tap "Grammar" "^Grammar$"
sleep 1
shot 03l_grammar_for_word 1
expect "Grammar for this word"
expect "separable verbs lesson" ".*fernsehen.*anrufen.*"
tap "separable verbs lesson" "^فعل.*جداشدنی.*"
sleep 1.5
shot 03m_guess_first 1
# 1.87: the lesson starts with a question to guess (not counted); "Teach me first" goes on to the explanation
expect "guess first" "^اول حدس بزنید، بعد دلیلش را ببینید$"
tap "Teach me first" "^اول درس را ببینم$"
sleep 1
shot 03m_lesson_persian 1
expect "Persian explanation" ".*fern.*(ته|آخر|پایان) جمله.*"
# down in small steps, card by card, until the first example is on screen
for i in $(seq 1 24); do
  [ -n "$(nfind "ex" "^Ich sehe jeden Abend fern\\.$")" ] && break
  if [ $((i % 4)) -eq 0 ]; then p=$(nfind next "^(Next|Skip)$"); [ -n "$p" ] && adb shell input tap $p; sleep 1
  else adb shell input swipe 540 1500 540 1000 600; sleep 0.5; fi
done
shot 03n_lesson_scrolled 1
expect "example sentence" "^Ich sehe jeden Abend fern\\.$"
# back to the first card (Back on each card)
for i in $(seq 1 8); do [ -n "$(nfind c1 "^Card 1 of \d+$")" ] && break; p=$(nfind back "^Back$"); [ -n "$p" ] && adb shell input tap $p; sleep 0.8; done
shot 03o_lesson_end 1
tap "Explanations in Persian. Change"
tap "English" "^English$"
sleep 1
for i in 1 2 3 4 5; do adb shell input swipe 540 500 540 1800 200; done; sleep 0.8
shot 03p_lesson_english 1
expect "Separable verbs (like fernsehen, anrufen)"
# 1.27: the lesson as cards — Next / Back, a question answered, the last card, the whole lesson on one page
expect "progress of the cards" "^Card 1 of \d+$"
tap "Next" "^Next$"
sleep 1
shot 03p1_lesson_card2 1
expect "card 2" "^Card 2 of \d+$"
tap "Back" "^Back$"
sleep 1
expect "card 1 again" "^Card 1 of \d+$"
# past the guess card (a question too, but not counted) to the first counted question
tap "Next" "^Next$"
sleep 1
for i in $(seq 1 14); do [ -n "$(nfind q "^(Answer|Word): .*")" ] && break; p=$(nfind next "^(Next|Skip)$"); [ -n "$p" ] && adb shell input tap $p; sleep 1; done
shot 03p2_lesson_question 1
expect "a question card" "^(Answer|Word): .*"
for i in $(seq 1 14); do
  [ -n "$(nfind fb "^(Correct!|Richtig!|Not quite\.)$")" ] && break
  p=$(nfind a "^(Answer|Word): .*"); [ -z "$p" ] && p=$(nfind next "^(Next|Skip)$"); [ -n "$p" ] && adb shell input tap $p; sleep 0.7
done
shot 03p3_lesson_answered 1
expect "answer checked" "^(Correct!|Richtig!|Not quite\.)$"
# 1.96: a question not answered has Skip (not Next); a lesson is done with at least half right, else "Almost there"
expect "Next after an answer" "^Next$"
for i in $(seq 1 30); do [ -n "$(nfind d "^(Lesson done!|Almost there)$")" ] && break; p=$(nfind next "^(Next|Skip)$"); [ -n "$p" ] && adb shell input tap $p; sleep 1; done
shot 03p4_lesson_done 1
expect "lesson result" "^(Lesson done!|Almost there)$"
expect "score" "^\d+ of \d+ right .*"
expect "Back to path"
expect "Next lesson, or the questions again" "^(Next lesson|Try again)$"
LESSON_PASSED=""; [ -n "$(nfind d "^Lesson done!$")" ] && LESSON_PASSED=1
[ -z "$LESSON_PASSED" ] && expect "what finishes it" "^Get at least half of the questions right to finish the lesson\.$"
# 1.31: the lesson in short — its own card right before the result, opened again from the result card
scroll_to "Summary button" "^Summary$"
tap "Summary" "^Summary$"
sleep 1.2
shot 03p4b_lesson_summary 1
expect "summary card" "^In short$"
expect "summary line" "^• .*"
tap "Next" "^Next$"
sleep 1
expect "the result again after the summary" "^(Lesson done!|Almost there)$"
scroll_to "related lessons" "(?i)^related lessons$"
shot 03p5_lesson_related 1
scroll_to "Whole lesson" "^Whole lesson$"
tap "Whole lesson" "^Whole lesson$"
sleep 1.5
shot 03p6_whole_lesson 1
expect "whole lesson: the summary at the top" "^In short$"
# 1.31: the summary comes first, so the explanation may start below the screen
scroll_to "whole lesson: explanation" "^When the verb does not split:$" && log "ok: whole lesson: explanation"
# (long swipes: on the guest-drawing Android 14 emulator a small swipe moves less, and eight of them fell short)
scroll_down_to "example on the whole page" "^Ich sehe jeden Abend fern\\.$"
# 1.30: the whole lesson is much longer now (more paragraphs, 10 examples): long swipes to its end first
for i in $(seq 1 14); do [ -n "$(nfind "Practice this lesson")" ] && break; adb shell input swipe 540 1400 540 400 250; sleep 0.4; done
scroll_to "Practice this lesson"
tap "Practice this lesson"
wait_for "lesson practice" "^Question 1$" 10
shot 03p7_practice_lesson 1
# 1.31: more kinds of question — type the answer (no autocorrect), checked with Enter; a sentence to listen to
typedq=""
for i in $(seq 1 6); do
  if scroll_to "answer field" "^Your answer$" quiet; then typedq=1; break; fi
  scroll_to "5 new questions" "^5 new questions$" quiet && tap "5 new questions" "^5 new questions$"
  sleep 1; scroll_top
done
if [ -n "$typedq" ]; then
  into_reach "Your answer"
  tap "answer field" "^Your answer$"
  type_text "qqq"
  adb shell input keyevent KEYCODE_ENTER; sleep 1
  shot 03p7b_practice_typed 1
  expect "typed answer checked" "^Not quite\..*"
  keyboard_up 1 && back  # the keyboard, if it stayed
else
  fail "no typed question in six sets of lesson practice"
fi
scroll_top
for i in $(seq 1 6); do
  [ -n "$(nfind play "^Play the sentence$")" ] && { log "ok: a listening question"; break; }
  adb shell input swipe 540 1100 540 650 400; sleep 0.5
done
stop_round               # practice
scroll_to "related lessons" "(?i)^related lessons$"
back                     # whole lesson
tap "Back to path"
sleep 1.5
shot 03p8_back_to_path 1
expect "German grammar"
if [ -n "$LESSON_PASSED" ]; then
  scroll_to "lesson done on the path" "^Lesson \d+, (done|mastered).*: Separable verbs \(like fernsehen, anrufen\), A1.*" && log "ok: lesson done on the path"
else
  # skipped questions: under half right, so the lesson is not done yet (1.96)
  scroll_to "lesson on the path" "^Lesson \d+, .*: Separable verbs \(like fernsehen, anrufen\), A1.*"
  expect_not "not done with under half right" "^Lesson \d+, (done|mastered).*: Separable verbs \(like fernsehen, anrufen\), A1.*"
fi
shot 03p9_path_done 1
back                     # grammar screen
back                     # panel
tab Practice             # the Grammar reference is in the Practice tab
scroll_to "Grammar reference"
tap "Grammar reference"
sleep 1.5
shot 03q_grammar_screen 1
# --- one course begin: the reference has no Continue card, no streak and no Find my level banner (they are in Learn)
expect "reference title" "^Grammar reference$"
expect "German grammar"
scroll_to "first German lesson" "^Personal pronouns, sein and haben$"
# 2.06: the level chips go to a level (B1 was about eighty rows down)
scroll_top
tap "to B1" "^Go to B1$"
sleep 1.5
expect "the B1 lessons" "^B1 · .*"
# 2.09: the levels stay above the list
expect "the levels still in sight" "^Go to A2$"
shot 03q0_level_jump 0.5
scroll_top
expect_not "no Continue card on the reference" "^(Start|Continue)$"
expect_not "no streak on the reference" "^Streak: .*"
back                     # reference → Practice
# the grammar lessons of the level are on Learn's path: the next one is a step of today; started, then closed,
# its row says how far it got, and tapped again it goes on at that card
tab Learn
wait_for "Learn: today's lesson" "^Today's lesson$" 20
scroll_top
expect "streak in Learn (words or grammar)" "^Streak: 1 day in a row\. .*"
expect "today: the grammar lesson" "^Grammar: .*, to do$"
scroll_to "Find my level in Learn" "^Find my level$" && log "ok: Find my level in Learn"
scroll_to "grammar lesson on Learn's path" "^Grammar lesson: .*\. Not started$"
tap "grammar lesson on Learn's path" "^Grammar lesson: .*\. Not started$"
sleep 1.5
expect "the lesson from Learn" "^Card 1 of \d+$"
tap "Next" "^Next$"
sleep 1
tap "Close lesson"
sleep 1.5
shot 03q1_continue_card 1
expect "closed: back on Learn" "^Today's lesson$|^Grammar lesson: .*"
scroll_to "cards done" "^Grammar lesson: .*\. In progress · 1 of \d+ cards$" && log "ok: lesson in progress on Learn's path"
tap "lesson in progress" "^Grammar lesson: .*\. In progress · 1 of \d+ cards$"
sleep 1.5
expect "continued at card 2" "^Card 2 of \d+$"
tap "Close lesson"
sleep 1
# 1.32: the reference's circles say their state; My mistakes and the menu are there too
tab Practice
scroll_to "Grammar reference"
tap "Grammar reference"
sleep 1.5
scroll_top
shot 03q2_path_states 1
if [ -n "$LESSON_PASSED" ]; then
  scroll_to "a done lesson's circle" "^Lesson \d+, (done|mastered).*" && log "ok: a done lesson's circle says so"
else
  # 1.96: the lesson above ended under half right, so no lesson is done yet
  scroll_to "a lesson's circle not started" "^Lesson \d+, not started: .*" && log "ok: a lesson's circle says not started"
fi
scroll_top                # the done lesson may sit far below the next one
scroll_top
[ -z "$LESSON_PASSED" ] && expect_not "no lesson done yet" "^Lesson \d+, (done|mastered).*"
# the lesson to go on with: the one in progress (Learn's A2 lesson, opened above), far below the 55 of A1
scroll_down_to "the next lesson's circle" "^Lesson \d+, your next lesson: .*" && log "ok: the next lesson's circle says so"
back                     # reference → Practice
fi  # part grammar
if part placement; then
# not after the grammar lesson: the explanations in English first, as that part leaves them
if ! after grammar; then ran grammar || seed_explanations_english; open_app; back; fi
# Find my level is in Me › Level (and in Learn while little is done); its result is the learner's level
tab Me
tap "Level row" "^Level: .*\. Change$"
sleep 1
expect "level dialog: Find my level" "(?i)^find my level$"
tap "Find my level" "(?i)^find my level$"
sleep 1.5
# --- one course end
shot 03q3_placement_intro 1
expect "placement test start" "^Start the test$"
tap "Start the test"
sleep 1
expect "first placement question" "^Question 1$"
expect "not known: I don't know yet" "^I don't know yet$"
shot 03q4_placement_question 1
# 2.07: Back in the test is no end of it: it goes on at the same question
tap "I don't know yet" "^I don't know yet$"       # goes on to the next question by itself
sleep 1
expect "second placement question" "^Question 2$"
stop_round
sleep 1
expect "the test can go on" "^Continue the test$"
expect "or start again" "^Start again$"
shot 03q4b_placement_continue 1
tap "Continue the test"
sleep 1
expect "it goes on at its question" "^Question 2$"
for i in $(seq 1 90); do
  [ -n "$(nfind r "^Suggested starting point$")" ] && break
  p=$(nfind n "^Next$"); if [ -n "$p" ]; then adb shell input tap $p; sleep 1; continue; fi
  p=$(nfind a "^(Answer|Word): .*"); [ -n "$p" ] && adb shell input tap $p
  sleep 0.6
  # the Next button may be just below the screen on a small phone
  [ -z "$(nfind n "^Next$")" ] && [ -n "$(nfind ok "^(Correct!|Not quite\.)$")" ] && { adb shell input swipe 540 1400 540 700 300; sleep 0.5; }
done
shot 03q5_placement_result 1
expect "placement result" "^Suggested starting point$"
expect "suggested level" "^Suggested starting point (A1|A2|B1|B2|C1)$"
# 2.04: one main button at a time: the lesson to start at is offered once the level is chosen
if [ -n "$(nfind "Make it my level" "^Make (A1|A2|B1|B2|C1) my level$")" ]; then expect_not "no lesson before the level" ".*Start at “.*"; fi
# --- one course begin
# 1.99: another level than the learner's is asked first ("Make B1 my level" / "Keep A1"); the same one is not
if [ -n "$(nfind "Make it my level" "^Make (A1|A2|B1|B2|C1) my level$")" ]; then
  expect "keep my level" "^Keep (A1|A2|B1|B2|C1)$"
  shot 03q5a_placement_choose 1
  tap "Make it my level" "^Make (A1|A2|B1|B2|C1) my level$"
  sleep 1
fi
expect "the result is the learner's level" "^Your German level is now (A1|A2|B1|B2|C1): .*"
scroll_to "the lesson to start at" ".*Start at “.*" && log "ok: sees 'the lesson to start at'"
scroll_to "Take the test again" && log "ok: sees 'Take the test again'"
back                     # placement result → Me
sleep 1
expect "Me shows the level found" "^Level: (A1|A2|B1|B2|C1) · .*\. Change$"
tab Practice
scroll_to "Grammar reference"
tap "Grammar reference"
sleep 1.5
# 1.71: Cheat sheets — the list, then one sheet with its tables and its full lessons
scroll_to "Cheat sheets row" "^Cheat sheets$"
tap "Cheat sheets" "^Cheat sheets$"
wait_for "cheat sheet list" "^[A-C][12].* tables?$" 10
shot 03q5b_cheat_sheets 1
p=$(nfind "first sheet" "^[A-C][12].* tables?$"); [ -n "$p" ] && { adb shell input tap $p; sleep 1.5; }
wait_for "a sheet" "^(A1|A2|B1|B2|C1).* · (German|English)$" 10
shot 03q5c_cheat_sheet 1
scroll_to "full lessons" "(?i)^Full lessons$"
back
back
# --- one course end
scroll_to "My mistakes row" "^My mistakes$"
tap "My mistakes" "^My mistakes$"
sleep 1.5
shot 03q6_my_mistakes 1
# --- phase34 begin: My mistakes has two parts, Words (Learn's weak words) and Grammar; the title counts both
expect "My mistakes title" "^My mistakes( · \d+)?$"
expect "Words part" "^Words$"
expect "words: practise or none yet" "^(Practise words|No word mistakes yet)$"
scroll_to "Grammar part" "^Grammar$"
# --- phase34 end
if [ -n "$(nfind p "^Practice these$")" ]; then
  tap "Practice these"
  sleep 1
  for i in $(seq 1 90); do
    [ -n "$(nfind r "^Back to my mistakes$")" ] && break
    p=$(nfind n "^(Next|Finish)$"); if [ -n "$p" ]; then adb shell input tap $p; sleep 1; continue; fi
    p=$(nfind a "^(Answer|Word): .*")      # an answer, or the next word of a "Put the words in order" question
    if [ -n "$p" ]; then adb shell input tap $p
    else c=$(nfind c "^Check$"); f=$(nfind f "^Type the answer$"); [ -n "$f" ] && adb shell input tap $f; [ -n "$c" ] && { adb shell input text "x"; sleep 0.5; adb shell input tap $c; }   # a typing card
    fi
    sleep 0.6
    [ -z "$(nfind n "^(Next|Finish)$")" ] && [ -n "$(nfind ok "^(Correct!|Not quite\.)$")" ] && { adb shell input swipe 540 1400 540 700 300; sleep 0.5; }
  done
  shot 03q7_mistakes_practiced 1
  expect "practice result" "^Back to my mistakes$"
else
  # --- phase34 begin: the Grammar part's own empty state
  expect "no grammar mistakes yet" "^No grammar mistakes yet$"
  # --- phase34 end
fi
back                     # my mistakes → path
sleep 1
tap "More"
sleep 1
shot 03q8_grammar_menu 1
expect "menu: Find my level" "^Find my level$"
back                     # menu
scroll_top
tap "English grammar"
sleep 1
shot 03r_grammar_english_list 1
expect "first English lesson" "^The verb to be: am, is, are$"
tap "Search a topic or a word"
type_text "fernsehen"
sleep 1.5
shot 03s_search_word 1
expect "Separable verbs (like fernsehen, anrufen)"
tap "Clear"
type_text "passive"
sleep 1.5
shot 03t_search_topic 1
expect "The passive: is made, was built, has been done"
tap "Clear"
type_text "trennbar"
sleep 1.5
expect "Separable verbs (like fernsehen, anrufen)"
tap "Clear"
# 1.31: two words asked about together ("فرق wenn و als" without the Persian question words): the time clauses lesson
type_text "wenn%sals"
sleep 1.5
shot 03t2_search_two_words 1
expect "time clauses lesson" "^Time clauses: als, wenn.*"
tap "Clear"
type_text "qqqzzz"
sleep 1
shot 03u_search_nothing 1
expect "No lessons found"
tap "Explanations in English. Change"
tap "Persian" "^Persian$"
back; back
open_app
type_text "x"            # the next step starts with clear_field (an empty field would hit "Clear" history instead)
fi  # part placement

if part saved; then
# 3v. Meaning in the word's own language, with a picture, level, pronunciation; save the word
# (1.94: "Meaning first" is in Settings; the result has no switch of its own)
meaning_first on
type_text "Tisch"
wait_for "From German · detected" "" 20
back
wait_for "meaning header" "^MEANING IN GERMAN$" 25
# 1.21: the word group ("Zu Hause · see all") and the plural line push the meaning down
sleep 3
scroll_to "German meaning" ".*Möbelstück.*"
scroll_top
# 2.10: a picture has its place above the meaning from the start, however late it comes
sleep 6; scroll_to "picture" "^Picture: Tisch.*"
shot 03v_meaning_first 1
# 2.10: … and is still there after another page (it went below the meaning when it came late, and stood above it on the way back)
picture_above() {
  local p m; scroll_top; scroll_to "picture" "^Picture: Tisch.*"; adb shell input swipe 540 1100 540 800 400; sleep 0.6
  p=$(nfind "picture" "^Picture: Tisch.*"); m=$(nfind "meaning header" "^MEANING IN GERMAN$")
  if [ -n "$p" ] && [ -n "$m" ] && [ "${p#* }" -lt "${m#* }" ]; then log "ok: the picture is above the meaning ($1)"; else fail "the picture is not above the meaning ($1: $p / $m)"; fi
}
picture_above "first"
tab Learn; sleep 2; tab Translate; sleep 2
picture_above "after another page"; shot 03v1_picture_place 1
# 2.15: the picture is kept on the phone: there at once after the app was closed, without the internet
sleep 5                                       # (which picture the word has is written a few seconds later)
adb shell am force-stop "$PKG"; net_off; open_app
type_text "Tisch"; wait_for "From German · detected" "" 20; back; sleep 3
scroll_to "the picture, offline after a new start" "^Picture: Tisch.*"; shot 03v1_picture_offline 1
scroll_to "its meaning, offline too" ".*Möbelstück.*" && log "ok: the meaning is kept on the phone"       # 2.18
net_on; adb shell am force-stop "$PKG"; open_app
type_text "Tisch"; wait_for "From German · detected" "" 20; back
wait_for "meaning header" "^MEANING IN GERMAN$" 25; sleep 4
scroll_top; scroll_to "picture" "^Picture: Tisch.*"
# 2.10: enlarged, with who it is by; Back closes it
tap "the picture" "^Picture: Tisch.*"; sleep 2
expect "who the picture is by" "^(Picture|Photo|Drawing): .*"
shot 03v2_picture_large 1
back; sleep 1
# 2.16: also when the app was started a moment ago, with the keyboard
if keyboard_up 2; then fail "the keyboard came back when the large picture was closed"; back; else log "ok: no keyboard after the large picture"; fi
scroll_top
expect "Level A1, Beginner"
tap "Save word"
expect "Remove from saved words"
expect_not "ENGLISH" "^ENGLISH$"
scroll_to "Show translation"
tap "Show translation"
sleep 1
scroll_to "ENGLISH" "^ENGLISH$"
shot 03w_meaning_scrolled 1
meaning_first off         # off again: the translation first
type_text "Tisch"
wait_result 20
back
shot 03x_translation_first 1
# 1.94: removing a saved word offers Undo
tap "Remove from saved words"
wait_for "Undo bar" "^Undo$" 5
tap "Undo" "^Undo$"
expect "saved again" "Remove from saved words"
open_app
type_text "distinguish"
wait_for "a translation" "^(GERMAN|PERSIAN)$" 20
back
sleep 3
scroll_to "English meaning" "(?i)^1\. .*different.*"
shot 03y_english_meaning 1
# (one recording, or a British and an American one: as the dictionary's service has it that day)
scroll_top; scroll_to "a recording to listen to" "^Listen( to a recording in English|: (British|American) pronunciation)$"
scroll_to "Record yourself saying the word"; tap "Record yourself saying the word"
sleep 1
tap_any "While using the app" "WHILE USING THE APP" "Only this time" "ONLY THIS TIME" "Allow" "ALLOW" || true
sleep 1
if scroll_to "Stop recording" "" quiet; then
  shot 03z_recording 0.3
  p=$(nfind "Stop recording"); [ -n "$p" ] && adb shell input tap $p; log "ok: recording started (and stopped)"
else
  log "recording could not start on this emulator (no microphone) — the app shows a message"
fi
sleep 1
scroll_to "Play your recording"

# 3z2. Voice search opens (the recognizer itself cannot be driven here)
open_app
back
tap "Voice search"
sleep 1
shot 03z2_voice_language 0.5
if [ -n "$(nfind "Which language will you speak?")" ]; then
  tap "German" "^German$"
  sleep 3
  shot 03z3_voice_after 0.5
  back; sleep 1
else
  log "voice search: this emulator has no speech recognizer (the app shows a message) — ok"
fi
open_app

# 3z3b. The four tabs: Translate shows them; each tab opens its screen; Back from a tab returns to Translate
open_app
back
expect "Translate tab" "^Translate$"
expect "Learn tab" "^Learn$"
expect "Practice tab" "^Practice$"
expect "Me tab" "^Me$"
expect "tool: Scan text" "^Scan text$"
expect "tool: Words from a text" "^Words from a text$"
tab Learn
wait_for "Learn tab: today's lesson" "^Today's lesson$" 20
tab Practice
wait_for "Practice tab: Today" "^Today$" 8          # 1.95: Today on top, then My mistakes and the drills as tiles
shot 03z3b_practice_tab 1
expect "My mistakes row" "^My mistakes$"
expect "Words group" "^Words$"
tab Me
wait_for "Me tab: learning profile" "^Learning profile$" 8
expect "profile: German" "^I'm learning: German\. Change$"
shot 03z3c_me_tab 1
tab Translate
wait_for "Translate tab again" "^Type a word$" 8
tab Practice
wait_for "Practice tab again" "^Today$" 8
back
wait_for "Back from Practice: Translate" "^Type a word$" 8
expect_not "Practice screen gone" "^My mistakes$"

# 3z4. Home (Translate), then Me: saved words; Practice: review (flashcards)
open_app
back
shot 03z4_home_tiles 1
tab Me
tap "Saved words"
sleep 1
shot 03z5_saved_words 1
expect "Tisch with its article" "^der Tisch$"
expect "Import or export"
tap "+ New folder"
type_text "Class"
tap_any "OK" "Ok"
sleep 1
shot 03z6_folder 1
expect "folder chip" "^Class .*"
expect "rename and delete in sight" "^Folder options$"          # 2.03: not only behind a long press on the chip
back
[ -n "$(nfind "Search saved words")" ] && back      # a first Back may only close the keyboard
tab Practice
wait_for "Today: start" "^(Start review|Extra practice)$" 15     # 1.95: the Today card starts the review
tap "Start review" "^(Start review|Extra practice)$"
sleep 1
shot 03z7_review_front 1
# 1.96: the words and the way to review are in Review options (top bar, or the line above the first card)
expect "options line" "^.+ · .+ · Change$"
tap "Review options" "^Review options$"
wait_for "options sheet" "^Way to review$" 5
shot 03z7a_review_options 1
expect "Mixed is the default" "^Mixed \(recommended\)$"
if [ -n "$(nfind "All" "^All · [0-9]+$")" ]; then
  log "ok: review scope in the options"
  tap "review scope All" "^All · [0-9]+$"
  sleep 2
  tap "Review options" "^Review options$"
  wait_for "options sheet again" "^Way to review$" 5
fi
# 1.70: ways to review — type the word from its meaning, judged, with the answer after it
if [ -n "$(nfind "Type the word mode" "^Type the word$")" ]; then
  log "ok: review modes shown"
  tap "Type the word mode" "^Type the word$"
  sleep 1.5
  # a German noun asks for its article: "Type it with der, die or das"
  wait_for "type field" "^(Type the word|Type it with der, die or das)$" 10
  shot 03z7b_review_type 1
  type_text "qqzz"
  tap "Check" "^Check$"
  sleep 1
  wait_for "judged wrong" "^Not quite.*" 5
  expect "typed once more" "^Type it once, looking at the card – it sticks better\.$"
  shot 03z7c_review_typed 1
  tap "Skip the retyping" "^Skip$"
  sleep 1
  # 1.96: a judged answer has one Continue (its grade), and a line to change it
  # 2.02: extra practice (nothing due) has no date on its answers
  scroll_to "Continue (Again)" "^Continue(, .*)?$"
  expect "count it as right" "^Count it as right( · .*)?$"
  shot 03z7d_review_continue 1
  tap "Continue" "^Continue(, .*)?$"
  sleep 1
  # 2.02: the last answer can be taken back: the card is asked again, then answered as before
  wait_for "Undo the last answer" "^Undo the last answer$" 5
  tap "Undo the last answer" "^Undo the last answer$"
  sleep 1
  expect_not "Undo, after it was used" "^Undo the last answer$"
  shot 03z7e_review_undone 1
  wait_for "asked once more" "^(Type the word|Type it with der, die or das)$" 5
  # back to word → meaning cards (the choice is kept for next time)
  tap "Review options" "^Review options$"
  wait_for "options sheet, once more" "^Way to review$" 5
  tap "Word → meaning mode" "^Word → meaning$"
  sleep 1.5
else
  fail "no review modes"
fi
if [ -n "$(nfind "Show answer")" ]; then
  tap "Show answer"
  shot 03z8_review_back 1
  tap "Good" "^Good(, .*)?$"
  sleep 1
  log "ok: reviewed one card"
elif [ -n "$(nfind "article chip" "^der$")" ]; then
  # 1.96: a German noun's flashcard: the article chip answers at once; 2.02: the learner then says how well the
  # meaning was known (the article alone says nothing about it)
  tap "der chip" "^der$"
  shot 03z8_review_back 1
  expect "the meaning is asked for too" "^And the meaning – how well did you know it\?$"
  scroll_to "Good" "^Good(, .*)?$"
  tap "Good" "^Good(, .*)?$"
  sleep 1
  log "ok: reviewed one card (article)"
else
  fail "no card to review"
fi
back
fi  # part saved

if part drills; then
# 3z9. Grammar practice and Which is correct? (5 questions, then 5 new ones)
open_app
back
tab Practice
scroll_to "Which is correct" "^Which is correct\?$"
tap "Which is correct" "^Which is correct\?$"
wait_for "question" "^Which sentence is correct\?$" 10
expect "at the learner's level" "^German · up to A[12] · Change level$"
shot 03z9_find_mistake 1
expect "Question 1"
for i in $(seq 1 8); do [ -n "$(nfind "more" "^5 new questions$")" ] && break; adb shell input swipe 540 1600 540 500 300; sleep 0.6; done
tap "5 new questions" "^5 new questions$"
sleep 1
expect "Question 1"
back                     # Which is correct? → Practice tab
scroll_to "Grammar drills" "^Grammar drills$"
tap "Grammar drills" "^Grammar drills$"
# 1.95: the drills start at the learner's level (no question first); another level is chosen on the screen
wait_for "question" "^Question 1$" 10
shot 03z10_practice 1
tap "Change level" ".* · Change level$"
tap "level" "^up to A1.*"
wait_for "question again" "^Question 1$" 10
expect "level A1" "^German · up to A1 · Change level$"
back
open_app

# 3z10b. The reader (1.70): a pasted German text, its words coloured, how much of it is known
open_app
back
tab Practice
scroll_to "Reader" "^Reader$"
tap "Reader" "^Reader$"
wait_for "reader" "^Paste text$" 10
shot 03z10b_reader_home 1
tap "Paste text" "^Paste text$"
sleep 1
type_text "Sara%sruft%sden%sArzt%san.%sDer%sHund%sliegt%sim%sGarten.%sDie%sKatze%ssieht%sden%sVogel%sund%swartet%sgeduldig."
if keyboard_up 1; then back; fi
tap "Read" "^READ$|^Read$"
wait_for "known share" "^About [0-9]+% of the words are probably familiar$" 20
shot 03z10c_reader_text 1
# 2.11: how the share is worked out
tap "how it is estimated" "^How is this estimated\?$"
expect "by the level" "^[0-9]+%: easier words than your level \(.*"
expect "an estimate" "^This is an estimate to help you choose a text, not a test\..*"
shot 03z10c0_reader_how 0.5
back
if [ -n "$(nfind "all blue" "^I know (all [0-9]+ new words|the new word) here$")" ]; then
  tap "all blue" "^I know (all [0-9]+ new words|the new word) here$"
  t0=$SECONDS
  # 2.09: one slip is taken back. The bar is there for 8 seconds only: a slow emulator may miss it, so it is found and tapped with one look
  p=$(nfind "Undo" "^Undo$")
  if [ -n "$p" ]; then
    adb shell input tap $p
    if [ $((SECONDS - t0)) -lt 7 ]; then wait_for "the words are new again" "^I know (all [0-9]+ new words|the new word) here$" 5
    else log "(Undo was tapped too late to be sure of it)"; fi
  else log "(the Undo bar was gone before it was found)"; fi
  if [ -n "$(nfind "all blue" "^I know (all [0-9]+ new words|the new word) here$")" ]; then tap "all blue" "^I know (all [0-9]+ new words|the new word) here$"; sleep 1; fi
  wait_for "all known" "^About 100% of the words are probably familiar$" 5
fi
# 2.11: a word taken for known only because of the level ("Sara ruft den Arzt": Arzt is about 115 to 145 dp in): "Not known yet", and back
DPI=$(adb shell wm density | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
word_at() { dump; python3 find_node.py "$OUT/.ui.xml" "" "^Sara ruft den Arzt an\..*geduldig\.$" left:$(( $1 * ${DPI:-420} / 160 )) top:$(( 14 * ${DPI:-420} / 160 )); }
p=$(word_at 120)
if [ -n "$p" ]; then
  adb shell input tap $p; sleep 1.5
  wait_for "a word's sheet" "^Open in Translate$" 8
  scroll_down_to "not known yet" "^Not known yet$"; shot 03z10c0_not_known 0.5
  tap "not known yet" "^Not known yet$"; sleep 1
  wait_for "one new word" "^I know the new word here$" 5
  tap "it is known after all" "^I know the new word here$"; sleep 1
else fail "the text is not on the page"; fi
# 2.09: a tap on one part of a separated verb shows the whole verb ("Sara " is about 40 dp wide, "ruft" about 30)
DPI=$(adb shell wm density | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
p=$(dump; python3 find_node.py "$OUT/.ui.xml" "" "^Sara ruft den Arzt an\..*geduldig\.$" left:$(( 56 * ${DPI:-420} / 160 )) top:$(( 14 * ${DPI:-420} / 160 )))
if [ -n "$p" ]; then
  adb shell input tap $p; sleep 1.5
  wait_for "word sheet in the Reader" "^Open in Translate$" 8
  shot 03z10c1_reader_word 0.5
  [ -n "$(nfind "form" "^ruft … an → anrufen · German$")" ] && log "ok: ruft … an → anrufen" || log "note: the tap hit another word"
  back                   # the sheet closes
else fail "the text is not on the page"; fi
# 2.09: the language of a text can be corrected
tap "text options" "^Text options$"
expect "the other language" "^The text is in English$"
back
# 2.09: the page read aloud waits and goes on (the text is short: on a slow emulator it may be over before)
if [ -n "$(nfind "Listen" "^Listen$")" ]; then
  tap "Listen" "^Listen$"
  p=$(nfind "Pause" "^Pause$")          # found and tapped with one look: the text takes some seconds only
  if [ -n "$p" ]; then
    adb shell input tap $p; sleep 0.8
    if [ -n "$(nfind "Go on" "^Go on$")" ]; then
      log "ok: paused, can go on"
      shot 03z10c2_reader_aloud 0
      tap "stop" "^Stop reading aloud$"
    else log "(the text was over before Pause was tapped)"; fi
  else log "(no voice, or the text was read before Pause was found)"; fi
fi
back
wait_for "your texts" "^Your texts$" 5
back

# 3z10d. Shadowing (1.70): a sentence to say after the voice; the text can be hidden; on to the next
for k in 1 2 3; do
  open_app
  back
  tab Practice
  scroll_to "Shadowing" "^Shadowing$"
  tap "Shadowing" "^Shadowing$"
  sleep 6; voice_lost || break
done
wait_for "shadow task" "^Listen, then say the sentence just like the voice.*" 15
expect "say or note" "^(Say it|Speech recognition is not available.*)$"
expect "1 of 8" "^1 of [0-9]+$"
shot 03z10d_shadowing 1
tap "hide" "^Hide the text$"
wait_for "hidden" "^The text is hidden: listen and repeat what you hear\.$" 5
tap "show" "^Show the text$"
sleep 1
tap "skip" "^(Skip|Next)$"
wait_for "2 of 8" "^2 of [0-9]+$" 5
back

# 3z11. Check a sentence (LanguageTool)
open_app
back
tab Practice
scroll_to "Check a sentence"
tap "Check a sentence"
sleep 1
expect "where the text goes" ".*sent over the internet to LanguageTool.*"
tap "Write a sentence…"
type_text "Ich%shabe%sgestern%snach%sHause%sgegangen."
back
tap "Check" "^Check$"
wait_for "result" "^(\d+ possible mistakes?|No mistakes found\.|The checking service is busy.*|Could not check.*)$" 30
shot 03z11_check 1
expect "possible mistake" "^\d+ possible mistakes?$"
# 1.64: the app's own rules: haben → bin for gehen, explained in Persian; the fix taken, the sentence is right
expect "the app's fix" "^bin$"
scroll_to "explained in Persian" ".*Perfekt.{0,3}آن با .{0,2}«.{0,2}sein.{0,2}».{0,2} ساخته.*"
tap "the app's fix" "^bin$"
# (or the service cannot be reached from the test machine: the app says so, and its own rules find nothing more)
wait_for "right after the fix" "^(No mistakes found\.|The checking service is busy.*|Offline: only the app's own rules were checked.*)$" 30
back
# a verb cut short after a modal verb: the infinitive first (plain letters: adb cannot type umlauts)
scroll_to "Check a sentence"
tap "Check a sentence"
sleep 1
# the text is still there after Back; Clear empties the field, with Undo
expect "the text is kept" "^Ich bin gestern nach Hause gegangen\.$"
tap "Clear" "^Clear$"
expect "Undo" "^Undo$"
tap "Write a sentence…"
type_text "Ich%skann%sdich%snicht%sverstehe."
back
tap "Check" "^Check$"
wait_for "result" "^(\d+ possible mistakes?|No mistakes found\.|The checking service is busy.*|Could not check.*)$" 30
expect "the infinitive" "^verstehen$"
shot 03z11a_check_modal 1
# German checked as English: the other language is offered, one tap checks again
adb shell input swipe 540 650 540 1500 300; sleep 0.8
tap "Check English" "^Check English$"
wait_for "the other language" "^This looks like German\.$" 30
shot 03z11c_check_language 1
tap "Check as German" "^Check as German$"
wait_for "checked as German" "^verstehen$" 30
adb shell input swipe 540 650 540 1500 300; sleep 0.8
tap "Clear" "^Clear$"
back
back
# 1.27: a mistake that a lesson explains is suggested on the Grammar screen (when LanguageTool names the rule)
open_app
back
tab Practice
scroll_to "Grammar reference"
tap "Grammar reference"
sleep 1.5
if [ -n "$(nfind "suggestion" "Open the lesson\?")" ]; then
  log "ok: lesson suggested after Check a sentence"; shot 03z11b_suggestion 1
  tap "Hide this suggestion"; sleep 0.8
  expect_not "suggestion" "Open the lesson\?"
else
  log "(no lesson suggested for this mistake)"
fi
back

# 3z12. Scan text: shared pictures. Each word of a picture is an element of its own (as for a screen reader), so it is found
# by its name.
# scan_share NAME → shares tests/ui/NAME.png to Scan text (fails when the media store does not have it)
scan_share() {
  local id i
  adb push "$1.png" "/sdcard/Pictures/$1.png" > /dev/null
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Pictures/$1.png" > /dev/null 2>&1
  for i in 1 2 3; do
    sleep 3
    id=$(adb shell content query --uri content://media/external/images/media --projection _id:_display_name 2>/dev/null | grep "$1" | head -1 | sed -n 's/.*_id=\([0-9]*\).*/\1/p')
    [ -n "$id" ] && break
    adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
  done
  [ -n "$id" ] || return 1
  adb shell am start -a android.intent.action.SEND -t image/png -d "content://media/external/images/media/$id" --grant-read-uri-permission -n "$PKG/.ScanActivity" > /dev/null
}
# scan_answer WORD MEANING → after a tap on WORD: its meaning is on the screen without scrolling, and the word still above it
scan_answer() {
  local w s
  wait_for "the translation of $1, on the screen" "(?i)($2)" 25
  sleep 1
  expect "its language" "^German$"
  expect "the word can be opened" "^Open the word$"
  # (the word in the photo comes first; hidden, only the panel's title would be found, which is as high as its speaker)
  w=$(nfind "$1" "^$1(,.*)?$"); s=$(nfind "its speaker" "^Listen in German(\..*)?$")
  if [ -n "$w" ] && [ -n "$s" ] && [ $(( ${s#* } - ${w#* } )) -gt 60 ]; then log "ok: $1 is in view above its translation"
  else fail "$1 is hidden by its translation (word at '$w', panel at '$s')"; fi
}
if scan_share scan_sample; then
  wait_for "the words of the photo" "^(Photo with \d+ words.*|Could not read.*)$" 40
  shot 03z12_scan 1
  expect "Tap a word to translate it." "^Tap a word to translate it\. To choose lines, hold your finger on one and draw over the others\.$"
  expect "turn photo" "^Turn photo$"
  tap "Bahnhof" "^Bahnhof(,.*)?$"
  scan_answer "Bahnhof" "station|ایستگاه"
  shot 03z13_scan_word 1
  tap "Close" "^Close$"
  expect_not "Open the word" "^Open the word$"
  # 2.09: a finger held on a line chooses it; one line more, one fewer
  longpress "Schmetterling" "^Schmetterling(,.*)?$"
  wait_for "one line chosen" "^1 line$" 5
  wait_for "its translation" "(?i).*(butterfly|پروانه).*" 25
  tap "Choose one line more" "^Choose one line more$"
  expect "two lines chosen" "^2 lines$"
  shot 03z13c_scan_lines 1
  tap "Choose one line fewer" "^Choose one line fewer$"
  expect "one line again" "^1 line$"
  tap "Close" "^Close$"
  # 1.9: the whole text, editable, translated as a whole
  scroll_to "the text" "^The text · German$"
  scroll_to "translate the text" "^Translate the text$"
  tap "Translate the text" "^Translate the text$"
  wait_for "text translated" "(?i)^ENGLISH$" 25
  shot 03z13b_scan_text 1
  # 2.09: Back asks before a correction of the text is lost
  for i in $(seq 1 6); do
    [ -n "$(nfind "the text to correct" "^The text read from the photo\. You can correct it$")" ] && break
    adb shell input swipe 540 650 540 1100 400; sleep 0.6
  done
  tap "the text to correct" "^The text read from the photo\. You can correct it$"
  adb shell input text x
  sleep 1
  keyboard_up 1 && back
  back
  expect "Leave this text?" "^Leave this text\?.*"
  tap "Stay" "(?i)^stay$"
  expect "the text is still there" "^The text read from the photo\. You can correct it$"
  back
  tap "Leave" "(?i)^leave$"
  expect_not "the text" "^The text read from the photo\. You can correct it$"
  # 2.09: a picture higher than the screen: the answer is not below it, also for a word far down
  scan_share scan_tall || fail "scan_tall.png is not in the media store"
  wait_for "the words of the tall photo" "^Photo with \d+ words.*$" 40
  tap "Fahrrad" "^Fahrrad(,.*)?$"
  scan_answer "Fahrrad" "bicycle|bike|دوچرخه"
  shot 03z13d_scan_tall_top 1
  tap "Close" "^Close$"
  for i in $(seq 1 10); do [ -n "$(nfind "Schlüssel" "^Schlüssel(,.*)?$")" ] && break; adb shell input swipe 540 1300 540 1000 300; sleep 0.6; done
  tap "Schlüssel" "^Schlüssel(,.*)?$"
  scan_answer "Schlüssel" "key|کلید"
  shot 03z13e_scan_tall_low 1
  # 2.09: Back closes the answer first, then the screen
  back
  expect_not "Open the word" "^Open the word$"
  expect "the picture is still there" "^Schlüssel(,.*)?$"
  back
  # 2.09: a long screenshot (5200 px, 201 words) is read in parts, at its full size, and no line twice
  scan_share scan_long || fail "scan_long.png is not in the media store"
  wait_for "the words of the long photo" "^Photo with \d+ words.*$" 90
  dump; N=$(sed -n 's/.*Photo with \([0-9]*\) words.*/\1/p' "$OUT/.ui.xml" | head -1)
  if [ "${N:-0}" -ge 180 ] && [ "$N" -le 204 ]; then log "ok: $N of 201 words read"; else fail "long picture: ${N:-no} words read, expected about 201"; fi
  shot 03z13f_scan_long 1
  scroll_down_to "Flughafen" "^Flughafen(,.*)?$"
  tap "Flughafen" "^Flughafen(,.*)?$"
  scan_answer "Flughafen" "airport|فرودگاه"
  shot 03z13g_scan_long_end 1
  back
  back
  # (the shell cannot share a list of pictures: only that Scan text is offered for several)
  if adb shell cmd package query-activities --brief -a android.intent.action.SEND_MULTIPLE -t image/png 2>/dev/null | grep -q ScanActivity; then
    log "ok: several pictures can be shared to Scan text"
  else fail "Scan text is not offered for several pictures"; fi
else
  log "scan test skipped: the picture could not be found in the media store"
fi
# 3z14. Listen and write (the phone's text-to-speech says the word)
open_app
back
tab Practice
scroll_to "Listen & write"
tap "Listen & write"
sleep 2
shot 03z14_listen_write 1
if [ -n "$(nfind "Install voice")" ]; then
  log "listen & write: this emulator has no text-to-speech voice (the app offers to install one) — ok"
else
  tap "A1 words"
  sleep 1
  expect "Question 1"
  tap "Answer 1"
  type_text "xyz"
  # the letters ä ö ü ß above the field that has the focus
  tap "the key ü" "^Letter ü$"
  sleep 0.5
  expect "the letter written" "^xyzü$"
  tap "Check" "^Check$"
  sleep 1
  shot 03z15_listen_write_checked 1
  expect "Not quite." "^Not quite\.$"
  expect "the right answer, named" "^Right answer$"
  for i in $(seq 1 10); do [ -n "$(nfind "5 new")" ] && break; adb shell input swipe 540 1600 540 600 300; sleep 0.5; done
  tap "5 new" "^5 new$"
  sleep 1
  expect "Question 1"
fi
back

# 3z14b. 1.60: graded stories (a tapped word's meaning, the questions), word order, situation phrases,
# an official letter explained, German plurals
open_app
back
tab Practice
scroll_to "Stories" "^Stories$"
tap "Stories" "^Stories$"
# 2.10: the learner's level (A2 here) stands first, so the A1 stories are below the harder ones
wait_for "stories list" "^Stories in German, your level first" 20
shot 03z14b_stories 1
scroll_down_to "Mein Tag" "^Mein Tag$"
# 2.10: a story only opened, from far down the list, is not read (a second run on the same phone: it was read before)
if [ -z "$(nfind "read before" "^Mein Tag\. .*read ✓$")" ]; then
  tap "Mein Tag" "^Mein Tag$"
  wait_for "the story open" "^Read aloud$" 8
  back
  expect "the list where it was left" "^Mein Tag$"
  expect_not "read, though only opened" "^Mein Tag\. .*read ✓$"
fi
tap "Mein Tag" "^Mein Tag$"
sleep 1
scroll_top              # (a second run on the same phone opens it where it was left)
wait_for "story key words" "Key words \([0-9]+\)" 10
expect "read aloud button" "^Read aloud$"
# the story in paragraphs: the first starts "Ich heiße Sara. Ich wohne in Berlin."
scroll_to "story paragraph" "^Ich heiße Sara\. Ich wohne in Berlin\."
# a word of the first sentence (the second, "heiße"): its meaning from the built-in dictionary
# ("Ich " is about 30 dp wide at 18 sp; "heiße" is about 32 to 75 dp in)
DPI=$(adb shell wm density | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
p=$(dump; python3 find_node.py "$OUT/.ui.xml" "" "^Ich heiße Sara\. Ich wohne in Berlin\." left:$(( 52 * ${DPI:-420} / 160 )) top:$(( 12 * ${DPI:-420} / 160 )))
if [ -n "$p" ]; then adb shell input tap $p; sleep 1.5; fi
shot 03z14c_story_word 0.5
wait_for "word sheet" "^Open in Translate$" 8
[ -n "$(nfind "form" "^heiße → heißen · German$")" ] && log "ok: heiße → heißen" || log "note: the tap hit another word"
expect "play from here" "^Play from here$"
back                     # the sheet closes
scroll_to "story questions" "^Did you understand\?$"
scroll_to "a question" "^Wo wohnt Sara\?$"
scroll_to "the answer" "^In Berlin$"
tap "an answer" "^In Berlin$"
sleep 1
expect "answer marked right" "^In Berlin\. right answer$"
shot 03z14d_story_question 0.5      # 2.11: no button over an answer (check_layout.py)
expect "read aloud, also at the end" "^Read aloud$"
back                     # the story → the list
expect "back to the list" "^Stories$"
expect "the list where it was left" "^Mein Tag$"
back                     # → Practice
scroll_to "Word order" "^Word order$"
tap "Word order" "^Word order$"
wait_for "word order task" "^Put the words in order to say:$" 20
shot 03z14e_word_order 1
tap "Skip" "^Skip$"
sleep 1
expect "skipped: not quite" "^Not quite\.$"
expect "next sentence" "^Next$"
stop_round
scroll_to "Phrases" "^Phrases$"
tap "Phrases" "^Phrases$"
wait_for "a situation" "^پیش پزشک$" 20
# 2.10: a situation is found by its name, in any of the languages
tap "search" "^Search in German, English or Persian$"
type_text "doctor"
wait_for "the situation found" "^پیش پزشک$" 8
expect_not "the others are not" "^در بانک$"
shot 03z14f0_phrases_search 0.5
adb shell input keyevent KEYCODE_MOVE_END
adb shell input keyevent $(for i in 1 2 3 4 5 6; do printf 'KEYCODE_DEL '; done)
keyboard_up 1 && back    # the keyboard closes
wait_for "all the situations again" "^در بانک$" 8
tap "at the doctor's" "^پیش پزشک$"
wait_for "a phrase" "^Ich möchte einen Termin vereinbaren\.$" 10
shot 03z14f_phrases 1
back                     # situation → situations
back                     # → Practice
scroll_to "Explain a letter" "^Explain a letter$"
tap "Explain a letter" "^Explain a letter$"
wait_for "letter screen" "^Explain$" 10
tap "letter field" "^The text of the letter$"
type_text "Jobcenter%sEinladung:%sbitte%skommen%sSie%sam%s15.03.2027%sum%s9:30%sUhr.%sAntworten%sSie%sbis%szum%s20.03.%sIhr%sAntrag%ssoll%sbald%sbewilligt%swerden."
scroll_to "Explain" "^Explain$"   # (the keyboard may cover it; Explain hides it)
tap "Explain" "^Explain$"
sleep 1.5
wait_for "sender explained" "^From$" 10
scroll_to "an unclear answer shows its sentence" "^Read this sentence slowly:$"
scroll_to "appointment found" "^Appointment: 15\.03\.2027, 9:30$"
scroll_to "to the calendar" "^Add to calendar$"
scroll_to "a deadline without its year" "^Deadline: 20\.03\.20[0-9][0-9]$"
scroll_to "the year is the app's" "^The letter gives no year\. Check that 20[0-9][0-9] is right\.$"
shot 03z14g_letter 1
back
# 2.10: the letter is still there after Back; Clear empties the page, with Undo
scroll_to "Explain a letter" "^Explain a letter$"
tap "Explain a letter again" "^Explain a letter$"
wait_for "the letter is kept" ".*Jobcenter Einladung.*" 10
keyboard_up 1 && back
scroll_to "Clear" "^Clear$"
tap "Clear" "^Clear$"
p=$(nfind "Undo" "^Undo$")
if [ -n "$p" ]; then adb shell input tap $p; wait_for "the letter is back" ".*Jobcenter Einladung.*" 5
else log "(the Undo bar was gone before it was found)"; fi
shot 03z14g2_letter_kept 0.5
back
for k in 1 2 3; do
  scroll_top
  scroll_to "Plurals" "^Plurals$"
  tap "Plurals" "^Plurals$"
  wait_for "plural task" "^Write the plural:$" 20
  shot 03z14h_plurals 1
  expect "the letter keys, capital at the start of a noun" "^Capital letter Ä$"
  tap "Show" "^Show$"
  sleep 3; voice_lost || break
  open_app; back; tab Practice
done
expect "shown: not quite" "^Not quite\.$"
expect "plural shown" "^die .+$"
expect "next noun" "^Next$"
stop_round
# 2.10: practice in the form of an A1 exam: an answer is explained at once, Back asks, exam mode answers at the end
open_app; back; tab Practice
scroll_to "A1 exam practice" "^A1 exam practice.*"
tap "A1 exam practice" "^A1 exam practice.*"
wait_for "the sets" "^Set 1$" 10
shot 03z18_exam_sets 0.5
tap "Reading of set 1" "^Set 1\. Reading \(Lesen\)\. .*"
wait_for "a letter to read" "^Die neue Wohnung hat einen Balkon\.$" 10
shot 03z18_exam_reading 0.5
tap "right" "^richtig$"
sleep 1
scroll_to "why it is right" "^Daria writes about her new flat.*|^داریا درباره.*"
shot 03z18_exam_reading_answered 0.5
stop_round
wait_for "the sets again" "^Set 1$" 10
tap "Listening of set 1" "^Set 1\. Listening \(Hören\)\. .*"
wait_for "a conversation" "^Wie viel bezahlt die Frau\?$" 10
shot 03z18_exam_listening 0.5
expect "the text comes after the answer" "^(You can read the text after you have answered\.|Read the text instead|Install the voice data.*)$"
back
scroll_to "Writing of set 1" "^Set 1\. Writing \(Schreiben\)\. .*"
tap "Writing of set 1" "^Set 1\. Writing \(Schreiben\)\. .*"
sleep 1; scroll_to "the form" "^Check the form$"
shot 03z18_exam_form 0.5
back
scroll_to "Speaking of set 1" "^Set 1\. Speaking \(Sprechen\)\. .*"
tap "Speaking of set 1" "^Set 1\. Speaking \(Sprechen\)\. .*"
scroll_to "a model answer" "^Show a model answer$"
tap "a model answer" "^Show a model answer$"
sleep 1; shot 03z18_exam_speaking 0.5
back; [ -n "$(nfind "stop" "^Stop this round\? .*")" ] && tap "Stop" "(?i)^stop$"
scroll_to "exam mode" "^Set 1\. Exam mode: the whole set\. .*"
tap "exam mode" "^Set 1\. Exam mode: the whole set\. .*"
wait_for "exam mode begins with listening" "^Wie viel bezahlt die Frau\?$" 10
shot 03z18_exam_mode 0.5
back
fi  # part drills

if part learn; then
# 3z15b. Learn (1.13): today's lesson starts with a new word; stopping keeps the answers; then Progress
open_app
back
tab Learn
wait_for "today's lesson" "^Today's lesson$" 20
# --- one course begin: today's steps (new words first), and the path with word units and grammar lessons
expect "today: new words first" "^New words: \d+ · unit 1, to do$"
scroll_to "units" "^Unit 1$" && log "ok: sees 'units'"          # (A2 here; the A1 units by theme: part dayword)
scroll_to "a grammar lesson on the path" "^Grammar lesson: .*" && log "ok: a grammar lesson on the path"
scroll_top
expect_not "no separate grammar section" "^Grammar of your level$"
# --- one course end
shot 03z15b_learn 1
# the weak spots show once there are mistakes (My mistakes is in the Practice tab all the time)
if scroll_to "weak spots" "^My mistakes$" quiet; then shot 03z15b2_learn_weak 1; else log "(no weak words yet: no weak spots row)"; fi
open_app
back
tab Learn
scroll_top               # the Learn tab keeps its place: back to the top of the plan
wait_for "today's lesson again" "^Today's lesson$" 20
tap "Start" "^(Start|Continue)$"     # Continue once a step of today is done (one course)
wait_for "lesson exercise" "^(New word|What does it mean\?|Which (German|English) word\?|Write it in .*|Which article\?|Write the right form|Say it aloud)$" 15
shot 03z15c_lesson 1
if [ -n "$(nfind "Got it" "^Got it$")" ]; then
  tap "Got it" "^Got it$"
  wait_for "next exercise" "^2 / \d+$" 10
  back
  wait_for "stop question" "^Stop this (lesson|round)\? Your answers so far are kept\.$" 5
  tap "Stop" "(?i)^stop$"
else back; fi               # 2.10: nothing answered, nothing asked
wait_for "learn home again" "^Today's lesson$" 10
scroll_to "a word met" "^[1-9][0-9]* of [0-9]+ words of this level met$" && log "ok: sees 'a word met'"   # below today's steps
# 2.04: the word met is gone from today's new words, and the plan goes on with the next ones (nothing blocks it)
scroll_top
expect "the plan goes on" "^(New words: \d+ · unit 1, to do|Continue|Start)$"
back
open_app
back
tab Me                   # Progress is in the Me tab
scroll_to "Progress" "^Progress$"
tap "Progress" "^Progress$"
wait_for "streak" "^days? in a row$" 10
expect "answers this week" "^answers$"
# --- phase34 begin: one streak (words or grammar), mistakes to practise; the chart moved down (checked below)
expect "streak counts words and grammar" "^Best: \d+ · A day with words or grammar counts\.$"
expect "mistakes to practise" "^Mistakes to practise$"
# --- phase34 end
# 2.09: no goal until the learner sets one
scroll_to "no weekly goal yet" "^No weekly goal$"
expect "how to set one" "^Tap to set a goal of new words a week\.$"
tap "No weekly goal" "^No weekly goal$"; sleep 0.5
tap "20 a week" "^20 new words a week$"; sleep 1
expect "weekly goal" "^Weekly goal: \d+ of 20 new words$"
shot 03z15e_progress 1
# --- phase34 begin: the parts Words, Grammar and Certificates
scroll_to "Words part" "^Words$" && log "ok: sees 'Words part'"
scroll_to "words per level" "^Words learned per level · (German|English)$" && log "ok: sees 'words per level'"
scroll_to "chart" "^Words learned per week$" && log "ok: sees 'chart'"
scroll_to "Grammar part" "^Grammar$" && log "ok: sees 'Grammar part'"
scroll_to "grammar lessons done" "^lessons done$" && log "ok: sees 'grammar lessons done'"
expect "grammar stars" "^stars$"
scroll_to "lessons mastered" "^lessons mastered$" && log "ok: sees 'lessons mastered'"
scroll_to "Certificates part" "^Certificates$" && log "ok: sees 'Certificates part'"
scroll_to "certificates or none yet" "^((German|English) grammar (A1|A2|B1|B2 / C1)|None yet\. Finish every lesson of a level to earn its certificate\.)$" \
  && log "ok: sees 'certificates or none yet'"
shot 03z15e2_progress_grammar 1
scroll_top
tap "Mistakes to practise" "^Mistakes to practise$"
sleep 1.5
expect "My mistakes from Progress" "^Words$"
back                     # my mistakes → progress
sleep 0.8
# --- phase34 end
back

# 3z15f. Which meaning (1.13): put on as wear, not as put
open_app
type_text "put%son"
# the translation first; the meanings under it (1.63), seen once the keyboard is closed
wait_for "put on translated" "^From English" 25
if keyboard_up 1; then back; fi
scroll_to "meanings" "^Which meaning\?$"
expect "wear" "^wear$"
tap "wear" "^wear$"
sleep 3
scroll_top
wait_for "wear in Persian" "^پوشیدن$" 25
scroll_to "German follows" "(?i)^(tragen|anziehen|anhaben)$"
shot 03z15f_put_on_wear 1
# its meaning has a drawing of that meaning (a person dressing), not a photo of another one; with Meaning first
# (Settings, 1.94) the meaning and its picture are at the top, the chosen meaning kept for the word
meaning_first on
type_text "put%son"
wait_for "put on shown" "^From English" 25
if keyboard_up 1; then back; fi
# the service of the drawings sometimes does not answer a test machine (then another picture stands there): once more
for i in $(seq 1 20); do [ -n "$(nfind "drawing" "^Drawing: Sergio Palao.*")" ] && break; sleep 1; done
if [ -z "$(nfind "drawing" "^Drawing: Sergio Palao.*")" ]; then
  log "no drawing yet: looked up once more"; clear_field; type_text "put%son"
  wait_for "put on shown again" "^From English" 25
  if keyboard_up 1; then back; fi
fi
wait_for "drawing" "^Drawing: Sergio Palao.*" 40
expect_not "German caption" ".*(trägt|Pavian).*"
shot 03z15g_put_on_drawing 1
meaning_first off         # off again: the translation first for the next steps

# 3z15h. Meanings of one kind (1.63): Schloss is a castle or a lock; choosing the lock changes the English
open_app
type_text "Schloss"
wait_result 25
# the translation stays at the top: the meanings sit under the first translation
if keyboard_up 1; then back; fi
scroll_to "meanings of one kind" "^Which meaning\?$"
# the service gives the castle or the lock first (it changes): the other meaning's chip is tapped
if [ -n "$(nfind "the lock" "^Show the meaning قفل$")" ]; then
  expect "the castle" "^قلعه$"
  tap "the lock" "^Show the meaning قفل$"
  sleep 3; scroll_top
  wait_for "lock in English" "(?i)^(the )?lock$" 25
  # 2.13: words the dictionary cannot tell the meaning of (chateau) wait behind "Other words" with the castle's
  expect_not "a castle's word under the lock" "(?i)^(.*, )?(castle|chateau|manor|palace)(,.*)?$"
else
  expect "the lock first" "^قفل$"
  tap "the castle" "^Show the meaning قلعه$"
  sleep 3; scroll_top
  wait_for "castle in English" "(?i)^(the )?castle$" 25
  expect_not "a lock's word under the castle" "(?i)^(.*, )?(lock|padlock|clasp)(,.*)?$"
fi
shot 03z15h_schloss_lock 1
# 2.12: saved with the meaning chosen: the card has no word of the other one
tap "Save word" "^Save word$"; sleep 1
p=$(nfind "Without a folder" "^Without a folder$"); [ -n "$p" ] && { adb shell input tap $p; sleep 1; }     # (asked when there are folders)
expect "Schloss saved" "^Remove from saved words$"
tab Me; tap "Saved words"; sleep 1.5
expect "Schloss in Saved words" "^(das )?Schloss$"
expect "the meaning chosen on its card" "(قفل|قلعه)"
expect_not "castle and lock on one card" "(?s)(قفل.*قلعه|قلعه.*قفل)"
expect_not "castle and lock on one card, in English" "(?i)(lock.*(castle|chateau|palace|manor)|(castle|chateau|palace|manor).*lock)"
shot 03z15i_schloss_card 0.5
back
# 2.14: a noun in its plural has the meanings of its singular, in the plural: Geschäfte is shops and deals. A chip needs no
# service: both words stand there at once
# (shared to the app: "input text" types no ä)
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Geschäfte' -n $PKG/.MainActivity" > /dev/null; sleep 3
wait_result 25
if keyboard_up 1; then back; fi
# (no answer from the service: the page says so and shows the singular; asked again, for the plural's own answer)
for i in 1 2 3; do
  [ -n "$(nfind "no answer" "(?s)^The translation service (did not answer|asks for a short break).*")" ] || break
  log "the service did not answer for the plural: asked again ($i)"; sleep 35
  # (first the page of the singular with this link; asked so, a page with "Try again" when it is refused once more)
  if [ -n "$(nfind "Try again" "^Try again$")" ]; then tap "Try again" "^Try again$"; else tap "the plural again" "^Search instead for Geschäfte$"; fi
  sleep 5
done
if [ -n "$(nfind "no answer" "(?s)^The translation service (did not answer|asks for a short break).*")" ]; then
  expect "the singular or another try offered" "^(Geschäft|Try again)$"
  log "the service did not answer on this emulator — the plural's meanings not checked"
else
  expect "the plural and its singular" "(?s).*Geschäfte.*Geschäft.*"
  scroll_to "meanings of a plural" "^Which meaning\?$"
  expect "shops among them" "^مغازه.{0,2}ها$"
  expect "deals among them" "^معامل.*"
  shot 03z15j_plural_meanings 0.5
  # the meaning not shown is tapped, then the other one: each shows its own English
  if [ -n "$(nfind "deals" "^Show the meaning معامل.*$")" ]; then
    tap "deals" "^Show the meaning معامل.*$"; sleep 2; scroll_top
    wait_for "deals in English" "(?i)^deals$" 10
    expect_not "shops with the deals" "(?i)^(.*, )?(shops?|stores?)(,.*)?$"
    shot 03z15k_plural_chosen 0.5
    scroll_to "shops to choose" "^Show the meaning مغازه.*$"
  fi
  tap "shops" "^Show the meaning مغازه.*$"; sleep 2; scroll_top
  wait_for "shops in English" "(?i)^(shops|stores)$" 10
  shot 03z15k2_plural_other 0.5
fi
# 1.67: when the meaning comes first, the meanings (written in Persian, the translation) wait behind
# "Show translation" with it; a meaning chosen then keeps the translation shown
meaning_first on
type_text "Schloss"
wait_for "From German · detected" "" 25
if keyboard_up 1; then back; fi
sleep 2
scroll_top
expect_not "meanings hidden" "^Which meaning\?$"
expect_not "the translation hidden" "^(قفل|قلعه)$"
scroll_to "Show translation"
tap "Show translation"
sleep 1
scroll_to "meanings shown" "^Which meaning\?$"
# the chip not chosen (1.94: the Persian translation is on the screen too, above it)
scroll_to "the other meaning" "^Show the meaning (قلعه|قفل)$"
if [ -n "$(nfind "the castle" "^Show the meaning قلعه$")" ]; then other="castle"; chip="قلعه"; else other="lock"; chip="قفل"; fi
tap "the other meaning" "^Show the meaning $chip$"
sleep 4
scroll_top
scroll_down_to "$other in English, still shown" "(?i)^(the )?$other$"   # below the long meaning card and its picture
expect_not "no second tap" "^Show translation$"
shot 03z15i_schloss_meaning_first 1
meaning_first off         # off again
type_text "x"            # the next step starts with clear_field
fi  # part learn

if part textwords; then
seed_saved
# 3z16. Words from a text (shared text → the new words at your level → save them)
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Die Verwaltung hat die Genehmigung verweigert, obwohl die Anwohner sich beschwert hatten.' -n $PKG/.TextWordsActivity" > /dev/null
sleep 3
wait_for "new words" "^\d+ new words?$" 15
shot 03z16_text_words 1
expect "German text · Words new at level"
# 1.97: the most useful words with a meaning are ticked, not all; a word the dictionary lacks is looked up
# (under the list: scrolled to, then back up to the level chips)
scroll_to "what is ticked" "^(The most useful words are ticked|Tap a word to tick it)[.;].*"
scroll_top
tap "level C1" "^Words new at C1.*"
sleep 1
shot 03z17_text_words_c1 1
tap "level A2" "^Words new at A2.*"
wait_for "new words" "^\d+ new words?$" 5
# all of them, so the list is empty after saving (words without a meaning are not ticked at first)
p=$(nfind "Select all" "^Select all$"); [ -n "$p" ] && { adb shell input tap $p; sleep 0.5; }
tap "save" "^Save \d+ words?$"          # 2.03: always at the bottom of the screen
sleep 1
shot 03z18_text_words_folder 0.5
# the list offers each folder with its number of words, and a new folder asked by name
expect "a folder with its words" "^Class  ·  \d+ words?$"
expect "new folder option" "^\+ New folder…$"
tap "Without a folder"
sleep 1.5
expect "No new words at this level"
back

# 3z19. Saved words: search and sort
open_app
back
tab Me
tap "Saved words"
sleep 1
tap "Search saved words"
type_text "tisch"
sleep 1
shot 03z19_search 1
expect "1 word found"
expect "Tisch" "^der Tisch$"
back
tap "Sort"
tap "A to Z"
sleep 1
shot 03z20_sorted 1
# 2.03: the word is not in this folder: it is found in the others, and that is said
tap "the folder Class" "^Class +[0-9]+$"
sleep 1
expect "found elsewhere" "^Not in “Class”\. Found in all saved words:$"
expect "Tisch from another folder" "^der Tisch$"
shot 03z20b_search_elsewhere 0.5
back
open_app
type_text "x"            # the next step starts with clear_field
fi  # part textwords

if part lookups; then
if ! after textwords; then open_app; type_text "x"; fi
# 4. Ambiguous word: auto vs forced German ("Gift" = poison in German)
clear_field
type_text "Gift"
wait_for "PERSIAN|ENGLISH|GERMAN" "^(PERSIAN|ENGLISH|GERMAN)$" 20   # 1.31: the word-kind row pushes the other cards down
scroll_to "ENGLISH|GERMAN" "^(ENGLISH|GERMAN)$"
scroll_top
shot 04_gift_auto 1.5
adb shell input keyevent KEYCODE_BACK; sleep 0.8        # close the keyboard so the chips are visible
tap "Translate from German"
wait_for "From German" "^From German$" 20
shot 05_gift_forced_german 1.5
expect "poison" "(?i)poison"
tap "Translate from Auto"

# 5. A short sentence
open_app
type_text "how%sare%syou%stoday"
wait_result 20
shot 06_sentence 1.5
# 5a. A sentence has a meaning section too: the meanings of its words
back
# 2.10: a sentence can be saved and its translation shared
expect "the star of a sentence" "^Save word$"
expect "Share" "^Share (German|Persian)$"
scroll_to "sentence meaning" "^MEANING IN ENGLISH$"
wait_for "words of the sentence" "^The words of this text$" 25
shot 06a_sentence_meaning 1

# 5b. A number: words in all three languages, a meaning (no "8" → "8")
open_app
type_text "8"
wait_for "number row" "^Number 8$" 10
wait_for "eight" "(?i)^eight$" 10
scroll_to "acht" "(?i)^acht$"
expect "acht" "(?i)^acht$"
back
scroll_to "number meaning" "^MEANING IN PERSIAN$"
shot 06b_number 1
# Persian digits from another app: ۸ → هشت
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT '۸' -n $PKG/.MainActivity" > /dev/null
sleep 2
wait_for "eight" "(?i)^eight$" 15
shot 06c_persian_digit 1

# a time is no plain number: said so, not "Type a word"
open_app
type_text "10:30"
wait_for "only plain numbers" "^Only plain numbers can be read out.*" 10

# 5b2. A noun typed with its article is the noun; a word that is English too says so, one tap away
open_app
type_text "das%sHaus"
wait_for "das Haus: the noun's own page" "^German noun: das Haus" 20
keyboard_up 1 && back                                     # it covers the English card
scroll_to "house" "(?i)^house.*" && log "ok: sees 'house'"
open_app
type_text "fast"
wait_for "read as German" "^From German" 20
scroll_to "also English" "^Also an English word: fast$"
tap "Also an English word: fast"
wait_for "now as English" "^From English" 20

# 5b3. 2.09: a noun typed small is the noun (die Wand, not the past of winden); the verb is one tap away, Back returns
open_app
tap "Translate from German"
type_text "wand"
wait_for "wand is die Wand" "^German noun: die Wand" 20
keyboard_up 1 && back                                     # it covers the lines under the article
expect "its plural" "die Wände"
expect "the verb with the same letters" "^Also the past of winden.*"
shot 06d_wand 1
tap "Also the past of winden" "^Also the past of winden.*"
wait_for "the verb's own page" "windet.*gewunden" 20
expect_not "the noun's line, on the verb's page" "^German noun: die Wand"
back; sleep 1
wait_for "Back: die Wand again" "^German noun: die Wand" 20

# 5c. A German compound with a typo: the right one offered (or shown at once, when the service corrects it so too);
#     then German, its parts, the female form
open_app
type_text "marketingassitentin"
wait_for "read as German, whatever the service takes it for" "^From German" 25
wait_for "the right compound" ".*Marketingassistentin.*" 25
if [ -z "$(nfind "Showing results for" "^Showing results for$")" ]; then
  tap "Did you mean Marketingassistentin? Tap to translate it"
fi
wait_for "parts" "^Word parts$" 10
expect "female form" "^Female form of Marketingassistent$"
expect "part Marketing" "^Marketing$"
keyboard_up 1 && back                                     # (down already after a tap on "Did you mean": Back would empty the field)
scroll_to "compound meaning" "^MEANING IN GERMAN$"
adb shell input swipe 540 1500 540 800 400; sleep 0.6   # the heading may sit at the bottom edge, its text below
wait_for "a meaning, never empty" "^(Meaning of .*|From Wikipedia|Meaning of the English word .*|The words of this text|No dictionary explains this.*|\\d\\..*)$" 25
shot 06d_compound 1

# 5d. Connected, but the service does not answer: the built-in dictionary's word stays on screen, and an unknown word
#     says why it has no translation
net_dead
open_app
type_text "Brot"
wait_for "the dictionary's word" "^From German" 20
sleep 12
expect "still there without an answer of the service" "^From German"
# 2.10: typed on, and nothing known of the new text yet: the old answer is dimmed and left out for a screen reader
OLD="(?i)^bread$"
heard "the answer" "$OLD" && log "ok: a screen reader finds the answer" || fail "a screen reader does not find the answer"
type_text "%sschmeckt%sheute"
sleep 1
heard "the old answer" "$OLD" && fail "the old answer stands for the new text" || log "ok: the old answer is left out for a screen reader"
shot 06e_old_answer 0
# 2.09: and it ends: said that no service answered, with Try again, not a wait without end
wait_for "said that no service answers" "^(The translation service did not answer\\.|No internet.*)$" 45
expect "Try again" "^Try again$"
shot 06e_no_answer 0.5
# 2.11: the way to translation without internet is one tap from here
tap "offline translation" "^Set up offline translation$"
wait_for "its place in Settings, or the download" "^(Without internet|Translate without internet)$" 8
sleep 1; shot 06e_offline_setup 0.5
if [ -n "$(nfind "the question" "^(Cancel|CANCEL)$")" ]; then tap "Cancel" "^(Cancel|CANCEL)$"; fi
expect "the row on screen" "^Translate without internet$"
back
wait_for "the message again" "^Try again$" 8
net_alive
tap "Try again" "^Try again$"
wait_for "the answer once the service is back" "(?i).*(bread|today).*" 30
net_dead
open_app
type_text "hous"
wait_for "what the app knows without the service" "^(The translation service (did not answer|asks for a short break)\\..*|No internet.*|Showing results for|Closest word.*)$" 40
shot 06e_service_silent 1
net_alive

# 6. Persian text from another app's text menu (PROCESS_TEXT)
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'خانه' -n $PKG/.MainActivity" > /dev/null
sleep 2
wait_for "From Persian" "^From Persian" 20
shot 07_persian_from_text_menu 1.5
expect "house|home" "(?i)(house|home)"

# 7. Copy
tap "Copy English"
shot 08_copied 0.3

# 7a. 2.10: a text of several lines keeps them, and one longer than 450 characters is translated to its end, in parts
T=$'شیر\nنان\nتخم مرغ'
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT '$T' -n $PKG/.MainActivity" > /dev/null
sleep 2
# (the service says milk or lion for شیر: the lines are what is looked at here)
wait_for "a list with its lines" "(?i)^[^\\n]+\\n[^\\n]*bread\\n[^\\n]*eggs?$" 25
expect "read as Persian" "^From Persian$"
shot 08a_list 0.5
T="سلام خانم وبر،"
for i in 1 2 3 4 5 6 7 8 9; do T="$T من دیروز با همسرم به دفتر شما آمدم ولی هیچ کس آنجا نبود."; done
T="$T لطفاً به شماره 4711 زنگ بزنید."
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT '$T' -n $PKG/.MainActivity" > /dev/null
sleep 2
wait_for "a long Persian text to its end" "(?s).*[a-z].*4711.*" 40
shot 08a_long_text 0.5

# 7b. 1.98: a word from another app's text menu opens the small window over that app (not the whole app),
#     with the language to read it as, Save, and German nouns with their article
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'Wasser' -n $PKG/.TextMenuActivity" > /dev/null
sleep 2
wait_for "small window from the text menu" "^Open in Trilingo$" 15
shot 08b_text_menu_small_window 1
expect "the language chip" "^Auto ▾$"
expect "from German" "^From German( · das Wasser)?$"
[ -n "$(nfind "article" "^From German · das Wasser$")" ] && log "ok: das Wasser, with its article" || log "note: no article shown"
expect "Save in the small window" "^Save word$"
expect_not "not the whole app" "^Learn$"
# the language chip: English, then German (the word is kept in Recent as German when the window closes)
tap "the language chip" "^Auto ▾$"
sleep 1.5
expect "English chosen" "^English ▾$"
tap "the language chip again" "^English ▾$"
sleep 1.5
expect "German chosen" "^German ▾$"
shot 08c_small_window_german 0.5
back; sleep 1
# 2.10: the other meanings of a word here too (شانه: shoulder, comb)
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT 'شانه' -n $PKG/.TextMenuActivity" > /dev/null
wait_for "shoulder in the small window" "^shoulder · die Schulter, the meaning shown$" 20
tap "comb" "^Show the meaning comb · der Kamm$"
wait_for "der Kamm" "^(der )?Kamm$" 10; shot 08c2_window_comb 0.5
expect_not "words for shoulder under comb" "(?i)^(shoulder|die Schulter|Schulter)(, .*)?$"   # 2.11
back; sleep 1
# 2.09: a whole sentence stays in the small window too (more than six words, or two lines, opened the app), and a
# word broken at the line's end is one word again
T=$'Morgen fahren wir alle zusammen mit dem Zug zu den Groß-\neltern nach Hamburg.'
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT '$T' -n $PKG/.TextMenuActivity" > /dev/null
sleep 2
wait_for "a sentence in the small window" "^Open in Trilingo$" 15
expect "the broken word joined" "zu den Großeltern nach Hamburg"
expect_not "not the whole app for a sentence" "^Learn$"
shot 08d_small_window_sentence 1
back; sleep 1
fi  # part lookups

if part recent; then
seed_recent
# 8. Recent words (empty field), long-press menu; the keyboard is up after opening from the widget/tile,
#    1.46: with the tab bar in sight above it
open_app
shot 09_recent_keyboard 1.5
if keyboard_up 10; then log "ok: keyboard open"; else fail "keyboard not open after OPEN"; fi
expect "Learn tab above the keyboard" "^Learn$"
expect "Me tab above the keyboard" "^Me$"
back
shot 09b_recent 1
expect "Recent"; scroll_to "house"; scroll_to "Gift"
expect_not "hous" "^hous$"
expect_not "Schmeterling" "^Schmeterling$"
scroll_to "fernsehen"
longpress "fernsehen"
shot 10_remove_dialog
tap_any "Remove" "REMOVE"
tap "Undo"                         # right away: the bar goes after 8 s, and each screen check takes a few
sleep 1
scroll_to "fernsehen" && log "ok: undo brought the word back"
# swipe left removes (with Undo), swipe right saves
into_reach "fernsehen" || true
P=$(nfind "fernsehen")
if [ -n "$P" ]; then set -- $P; adb shell input swipe 900 $2 100 $2 250; sleep 1.2; fi
shot 10b_swiped_away 0.3
expect "Removed “fernsehen”"
expect_not "fernsehen"
scroll_to "Gift"
into_reach "Gift" || true
P=$(nfind "Gift")
if [ -n "$P" ]; then set -- $P; adb shell input swipe 150 $2 950 $2 250; sleep 1.2; fi
shot 10c_swiped_saved 0.3
# 2.02: the same swipe on a saved word takes it off the saved words, with Undo (its progress would be lost)
sleep 2
into_reach "Gift" || true
P=$(nfind "Gift")
if [ -n "$P" ]; then set -- $P; adb shell input swipe 150 $2 950 $2 250; sleep 1.2; fi
expect "swiped again: off the saved words" "^Removed from saved words$"
tap "Undo" "(?i)^undo$"
sleep 1
expect_not "the bar, after Undo" "^Removed from saved words$"
# 2.10: Recent can be searched; Back from a word found leads to the words found, the next Back ends the search
scroll_top
scroll_to "Search recent words" "^Search recent words$"; tap "Search recent words" "^Search recent words$"; sleep 1
type_text "gif"; sleep 1
if keyboard_up 2; then back; fi
expect "found in Recent" "^Gift$"
expect_not "the other words" "^house$"
shot 10d_recent_search 0.3
tap "Gift" "^Gift$"; sleep 1.5
expect "the word found" "^GERMAN$|^From German.*"
back; sleep 1
expect "the words found, still there" "^Gift$"
expect_not "the other words, still not" "^house$"
back; sleep 1
expect "Recent again" "(?i)^recent$"
scroll_to "house"
tap "house"
shot 11_from_history 1
expect "Haus" "Haus"

# 8b. 1.50: with "Save looked-up words" off the home page says so (the list is not just gone), and Turn on
#     brings the words back
open_app; back
tap "Me tab" "^Me$"; sleep 1
scroll_to "Settings" "^Settings$"; tap "Settings" "^Settings$"; sleep 1.5
scroll_to "Save looked-up words" "^Save looked-up words$"; tap "Save looked-up words" "^Save looked-up words$"; sleep 1
# 2.09: words that are not saved are not reviewed either, and the switch says so
scroll_top; scroll_to "their review is off too" "^Off while looked-up words are not saved.*" && log "ok: their review is off too"
back; sleep 1
open_app; back
shot 11b_history_off 1
expect "history off notice" "^Looked-up words are not being saved$"
expect_not "Recent" "(?i)^recent$"
# (under the day's card since the card "To do today")
scroll_to "Turn on" "^Turn on$"; tap "Turn on" "^Turn on$"; sleep 1
shot 11c_history_on 1
scroll_to "Recent" "(?i)^recent$"; scroll_to "house"

# 9. Offline: a known word still works, a new word explains the problem
net_off
open_app
type_text "house"; sleep 2
back
shot 12_offline_known 1
expect "Haus" "Haus"
# a common word never looked up: from the built-in dictionary (when this emulator really is offline)
clear_field
type_text "window"; sleep 3
# (an emulator that stayed online on a slow line needs longer)
for i in $(seq 1 12); do [ -n "$(nfind "From the built-in dictionary")" ] || [ -n "$(nfind "a translation" "^(GERMAN|PERSIAN)$")" ] && break; sleep 1; done
if [ -n "$(nfind "From the built-in dictionary")" ]; then
  shot 12b_offline_dictionary 1
  expect "Fenster" "Fenster"
  log "ok: offline dictionary answered"
  # 1.96: an inflected form offline shows its base form's entry, said so (not "the closest word")
  clear_field
  type_text "ging"
  wait_for "form of, offline" "^No internet\. “ging” is a form of:$" 10
  expect "gehen, offline" "^gehen$"
  shot 12c_offline_form 1
  # a verb and its prefix typed as two words, and an English phrasal verb, are answered too
  clear_field
  type_text "rufe an"
  wait_for "form of two words, offline" "^No internet\. “rufe an” is a form of:$" 10
  expect "anrufen, offline" "^anrufen$"
  clear_field
  type_text "get up"
  wait_for "phrasal verb, offline" "aufstehen" 10
elif [ -n "$(nfind "a translation" "^(GERMAN|PERSIAN)$")" ]; then    # (the Persian may be under the keyboard)
  log "offline dictionary: this emulator stayed online (answered by the service)"
else
  fail "no answer for a common word offline"
fi
clear_field
type_text "quokka"
# Some emulator images (Android 8) cannot be taken offline from adb: then the word is simply translated.
# 1.94: offline, an unknown word shows the dictionary's closest word, marked "No internet. The closest word …"
OFFLINE_GUESS="^No internet\. The closest word in the built-in dictionary:$"
for i in $(seq 1 25); do
  sleep 1
  [ -n "$(nfind "No internet connection.")" ] && break
  [ -n "$(nfind "closest word" "$OFFLINE_GUESS")" ] && break
  [ -n "$(nfind "PERSIAN")" ] && break
  # still online, and the service answered without its explanation of the word: not translated (2.01)
  [ "$i" -gt 8 ] && [ -n "$(nfind "not a word" "^“quokka” is not a word we know$")" ] && break
done
shot 13_offline_new 1
if [ -n "$(nfind "closest word" "$OFFLINE_GUESS")" ]; then
  log "ok: offline, the closest word is shown and marked as such"
  net_on
  tap "Search instead" "^Search instead for quokka$"      # online again: the word as typed
elif [ -n "$(nfind "PERSIAN")" ]; then
  log "offline message test skipped: this emulator stayed online"
  net_on
elif [ -n "$(nfind "another word" "^Search instead for quokka$")" ]; then
  log "offline message test skipped: this emulator stayed online (the service took quokka for another word)"
  net_on
  tap "Search instead" "^Search instead for quokka$"
elif [ -n "$(nfind "not a word" "^“quokka” is not a word we know$")" ]; then
  log "offline message test skipped: this emulator stayed online (the service gave no explanation of the word)"
  net_on
  tap "Translate it anyway" "^Translate it anyway( .*)?$"
else
  expect "No internet connection."
  net_on
  tap "Try again"
fi
wait_result 25
shot 14_back_online 1.5

# 10. Not a word
clear_field
type_text "12345"; sleep 1.5
# a number is translated as words (1.8)
wait_for "number row" "^Number 12,345$" 10
shot 15a_number 0.5
expect "twelve thousand" "(?i)^twelve thousand three hundred forty-five$"
clear_field
type_text "...%s!!"; sleep 1.5
shot 15_no_letters
expect "Type a word to translate."
# 10b. 2.18: a word's answer stays on the phone also when the word is gone from Recent
clear_field
type_text "Dachstuhl"
wait_result 25; sleep 3
open_app; back
scroll_to "Dachstuhl in Recent" "^Dachstuhl$"; into_reach "Dachstuhl" || true
longpress "Dachstuhl"; tap_any "Remove" "REMOVE"; sleep 1
adb shell am force-stop "$PKG"; net_off; open_app
type_text "Dachstuhl"
wait_for "its answer, gone from Recent and without internet" "^PERSIAN$" 10
expect_not "No internet" "^No internet.*"
shot 15b_kept_answer 0.5
net_on
open_app; back; tab Me; scroll_to "Settings" "^Settings$"; tap "Settings" "^Settings$"; sleep 1.5
scroll_down_to "Clear kept answers" "^Clear kept answers$"
expect "how many are kept" "^[0-9,]+ words? kept · .*"
shot 15c_kept_setting 0.5
tap "Clear kept answers" "^Clear kept answers$"; sleep 0.7
shot 15d_clear_kept 0.3
tap_any "Clear" "CLEAR"; sleep 2
expect_not "nothing left to clear" "^Clear kept answers$"
back; sleep 1
fi  # part recent

if part settings; then
# 11. Settings, service choice, dark theme
open_app
back                     # keyboard
tab Me                   # Settings is in the Me tab
scroll_to "Settings"
tap "Settings"
shot 16_settings
# 2.09: what people look for first is in Me: a row leads there
tap "Language, level and reminder" "^Language, level and reminder$"; sleep 1
expect "Me, from Settings" "^Explanations in.*"
# 2.09: the daily reminder's row says when notifications are off (it promised a reminder that could never appear)
scroll_to "Daily reminder"; tap "Daily reminder"; sleep 1
tap "Choose a time"; sleep 1
tap_any "OK" "Ok"; sleep 1.5
if [ "$API" -ge 33 ]; then
  tap "no notifications" "^Don.t allow$"; sleep 1
  scroll_to "Daily reminder"
  expect "a reminder that cannot appear" "^20:00, but notifications are off for Trilingo"
  shot 16b_reminder_blocked 0.5
else
  # (before Android 13 there is no question to refuse; adb cannot switch the notifications of an app off there the
  # way the phone's settings do)
  log "the row of a reminder that cannot appear: checked on API 33 and later only"
  scroll_to "Daily reminder"
  expect "the reminder's row with its time" "20:00"
  expect_not "nothing blocks it" "^20:00, but notifications are off"
fi
tap "Daily reminder"; sleep 1
tap "Turn off"; sleep 1
expect "reminder off again" "^Off\. Tap to choose a time\.$"
scroll_to "Settings"; tap "Settings"
# 2.09: the app icon shows the app as it was left (begun by a widget, it put an empty Translate above the open page)
adb shell input keyevent KEYCODE_HOME; sleep 1
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n "$PKG/.MainActivity" > /dev/null; sleep 2
expect "the page left open, after the app icon" "^Translation service$"
tap "Translation service"
shot 17_service_choice
tap_any "MyMemory (one translation per word)"
back
open_app
type_text "window"
wait_for "a result" "^(Translated by MyMemory|PERSIAN|GERMAN)$" 25
[ -n "$(nfind "Translated by MyMemory")" ] && log "ok: MyMemory answered" || log "MyMemory did not answer from this network (daily limit); Google was used instead — ok"
shot 18_mymemory 1.5
back; tab Me; scroll_to "Settings"; tap "Settings"
tap "Translation service"; tap_any "Google Translate (recommended, shows all meanings)"
scroll_to "Theme" "^Theme$"; tap "Theme" "^Theme$"; tap "Dark"; sleep 1
# 2.09: made anew in the new colours, the page stays where it was
expect "the same place after the change" "^Theme$"
shot 19_settings_dark
back
open_app
type_text "Freundschaft"
wait_for "From German · detected" "" 20
shot 20_dark_result 1.5
back
expect_not "Conjugation"          # a noun has no conjugation button
scroll_to "Examples"; tap "Examples" && { wait_for "example sentences" "([.!?]$)|^No examples found" 40; shot 20c_dark_examples 1; back; }
open_app; type_text "gehen"; wait_result 20; back
scroll_to "Conjugation"; tap "Conjugation" && { sleep 1; shot 20b_dark_conjugation 1; back; }

# 11a. Translations shown (1.18): Persian turned off → a German word shows only English; then on again
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
tap "Translations shown" "^Translations shown$"
sleep 1
tap "Persian in the list" "^Persian$"
shot 20d_shown_choice 0.5
tap_any "OK" "Ok"
sleep 0.5
open_app; type_text "Haus"; wait_result 20; back
shot 20e_english_only 1
expect "English translation" "^ENGLISH$"
expect_not "Persian translation" "^PERSIAN$"
# 2.09: "Which meaning?" and the home page (Recent, the word of the day) keep to the languages shown too
expect_not "a Persian meaning to choose" "^خانه$"
# ... and the word family below
open_app; type_text "Freund"; wait_result 20; back
if scroll_to "closed word family" "^Word family: .*Collapsed"; then
  tap "closed word family" "^Word family: .*Collapsed"
  scroll_to "freundlich row" "^freundlich$"
  expect "freundlich in English" "^(friendly|kind|amiable)$"
  expect_not "freundlich in Persian" "^مهربان$"
  scroll_to "open word family" "^Word family: .*Expanded"; tap "open word family" "^Word family: .*Expanded"
fi
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
tap "Translations shown" "^Translations shown$"
sleep 1
tap "Persian in the list" "^Persian$"
tap_any "OK" "Ok"
sleep 0.5
expect "all three again" "^English · German · Persian"
back

# 11b. Quick-translate bubble over other apps: copy a word, tap the bubble, the panel translates it
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
open_app; type_text "Wasser"; wait_result 20; back
scroll_to "Copy English"; tap "Copy English"
tab Me
scroll_to "Settings"
tap "Settings"
scroll_to "Quick-translate bubble"
tap "Quick-translate bubble"
sleep 1
[ "$API" -ge 33 ] && { tap_any "Allow" "ALLOW" > /dev/null 2>&1 || true; }      # Android 13+ asks for the notification permission
shot 26a_bubble_on 0.5
adb shell input keyevent KEYCODE_HOME
sleep 2
shot 26b_bubble_home 0.5
# the bubble is not part of the screen dump (it cannot take focus): tap where it starts
W=$(adb shell wm size | sed -n 's/.*: *\([0-9]*\)x\([0-9]*\).*/\1/p' | tail -1); H=$(adb shell wm size | sed -n 's/.*: *\([0-9]*\)x\([0-9]*\).*/\2/p' | tail -1)
D=$(adb shell wm density | sed -n 's/.*: *\([0-9]*\).*/\1/p' | tail -1)
BX=$(( W - (35 * D / 160) )); BY=$(( H / 3 + (27 * D / 160) ))
adb shell input tap $BX $BY
wait_for "bubble panel" "^Open in Trilingo$" 10
wait_for "translation in the panel" "^(das )?Wasser$" 20
shot 26c_bubble_panel 1
tap "Close"
sleep 1
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
scroll_to "Quick-translate bubble"
tap "Quick-translate bubble"
sleep 1
scroll_to "Pictures of looked-up words" "^Pictures of looked-up words$"
scroll_to "Vibration"
log "ok: sees 'Vibration'"
# 1.71: the offline translation models really download (Google's servers, ~60 MB); a failure shows its reason.
# 1.73: in a freshly started app (no Scan before it), as on a phone: ML Kit must start without another screen
adb shell am force-stop "$PKG"; sleep 1
open_app; tab Me; scroll_to "Settings"; tap "Settings"
scroll_top
if scroll_to "Translate without internet" "^Translate without internet$" quiet; then
  if [ -n "$(nfind "not yet" "^Not on this phone.*")" ]; then
    tap "Translate without internet" "^Translate without internet$"
    sleep 1
    tap_any "DOWNLOAD" "Download"
    sleep 5
    # the emulator's network may count as mobile data. 2.09: then the row says that the download waits, and it can go on
    if [ -n "$(nfind "waits for Wi-Fi" "^Waiting for Wi-Fi….*")" ]; then
      log "ok: the row says that the download waits for Wi-Fi"
      shot 26c1_waiting_for_wifi 0.5
      tap "Translate without internet" "^Translate without internet$"; sleep 1
      tap_any "Use mobile data" "USE MOBILE DATA"; sleep 3
      expect_not "it waits no longer" "^Waiting for Wi-Fi….*"
    fi
    for i in $(seq 1 60); do
      [ -n "$(nfind "ready" "^On this phone.*")" ] && break
      [ -n "$(nfind "failed" "^The download did not finish$")" ] && break
      sleep 5
    done
    if [ -n "$(nfind "ready" "^On this phone.*")" ]; then
      log "ok: offline models downloaded"
      # a longer text translated without internet is not sent by itself when the internet is back, only on a tap
      STAYS="^Translated on the phone \(offline\)\. Tap here"
      back; net_off; open_app; type_text "Ich habe morgen einen Termin"; back
      for i in $(seq 1 20); do [ -n "$(nfind "stays" "$STAYS")" ] && break; sleep 2; done
      net_on
      if [ -n "$(nfind "stays" "$STAYS")" ]; then
        turn 1; sleep 5
        turn 0; sleep 4
        scroll_to "the text stays on the phone after a turn" "$STAYS" && log "ok: the text stays on the phone after a turn"
        shot 26c3_stays_on_phone 0.5
        # 2.10: nor when the app was ended and the same text is shared to it, written another way
        adb shell am force-stop "$PKG"; sleep 1
        adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Ich habe morgen einen Termin.' -n $PKG/.MainActivity" > /dev/null; sleep 8
        scroll_to "the shared text stays on the phone too" "$STAYS" && log "ok: the shared text stays on the phone too"
        shot 26c4_stays_shared 0.5
        # Either it is translated online, or (2.13) the line says why not and can be tapped again: the services may refuse
        # a test machine. Never the same line as before, as if nothing had been tapped.
        STILL="^(No internet connection|The translation service (did not answer|asks for a short break))\. This is still the phone.s translation\. Tap here to try again\.$"
        tap "translate it online" "$STAYS"
        for n in 1 2 3; do
          for i in $(seq 1 15); do sleep 3; [ -z "$(nfind "stays" "$STAYS")" ] && break; done
          [ -n "$(nfind "stays" "$STAYS")" ] && shot 26c5_not_online 0.5
          expect_not "the line after it was asked for" "$STAYS"
          [ -z "$(nfind "still the phone's" "$STILL")" ] && break
          log "ok: no service answered (time $n), and the line says so"
          shot 26c5_still_on_phone 0.5
          [ "$n" = 3 ] && break
          sleep 35                                        # (sooner a tap does not ask a service that has refused)
          tap "try it online again" "$STILL"; sleep 5
        done
        scroll_top; expect "its translation" "(?i)(appointment|meeting)"
      else
        log "the sentence was not translated on this emulator — not checked that it stays on the phone"
      fi
      open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
    else
      dump; log "offline download did not finish: $(python3 -c 'import re,sys; print(" | ".join(re.findall(r"text=\"([^\"]{8,})\"", open(sys.argv[1]).read()))[:600])' "$OUT/.ui.xml")"
      shot 26c2_offline_failed 0.5
      fail "offline models did not download"
      tap_any "OK" > /dev/null 2>&1 || true
    fi
  fi
fi
back

# 11c. Backup to a file and restore it (the phone's file picker)
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
scroll_down_to "Back up now"
tap "Back up now"
sleep 3
shot 26d_backup_picker 0.5
if tap_any "SAVE" "Save" > /dev/null; then
  sleep 2
  # 2.12: a card as 2.11 saved it (Schloss as a lock, with the castle's words) and one the learner wrote are put into the file
  F=$(adb shell 'ls -t /sdcard/Download/trilingo-backup-*.json' 2>/dev/null | tr -d '\r' | head -1); OLD_CARD=""
  if [ -n "$F" ] && adb pull "$F" "$OUT/.backup.json" > /dev/null 2>&1 && python3 old_cards.py "$OUT/.backup.json" \
      && adb shell "cat > '$F'" < "$OUT/.backup.json"; then OLD_CARD=1; else log "(the backup file cannot be changed here: the old cards are not checked)"; fi
  scroll_to "Restore a backup"
  tap "Restore a backup"
  sleep 3
  shot 26e_restore_picker 0.5
  if tap "backup file" "^trilingo-backup-.*\.json$"; then
    wait_for "restore question" "^Backup from .*" 10
    shot 26f_restore_confirm 0.5
    tap_any "Restore" "RESTORE"
    sleep 1
    log "ok: backup saved and restored"
    # a restore only adds: the style and theme chosen on this phone stay (the app is still dark here)
    shot 26g_after_restore 0.5
    if [ -n "$OLD_CARD" ]; then
      open_app; back; tab Me; tap "Saved words"; sleep 2
      scroll_down_to "the old card" "^(das )?Schloss$"
      expect "the card of the lock" "(?s)lock.*قفل"
      expect_not "the castle on it" "(?s)(castle|قلعه)"
      scroll_top; scroll_down_to "the learner's card" "^(die )?Bank$"
      expect "the learner's own text stays" "(?s)bench, bank.*my own"
      shot 26h_old_cards 0.5
      back
    fi
  else
    log "restore: the backup file is not listed in this emulator's picker — restore not driven (the backup itself was saved)"
    back
  fi
else
  log "backup: the file picker could not be driven on this emulator — skipped"
  back
fi
back
fi  # part settings

if part widgets; then
seed_saved              # the Word card shows a saved word
# 12. Widget on the home screen
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
if scroll_down_to "Add widget to home screen"; then
  # the last item may sit at the very bottom edge: a little further, then tap
  adb shell input swipe 540 1500 540 1100 300; sleep 1
  tap "Add widget to home screen"
  shot 21_pin_widget_dialog 2
  tap_any "Add automatically" "ADD AUTOMATICALLY" "Add to home screen" "ADD TO HOME SCREEN" "Add" "ADD"
  sleep 2
  adb shell input keyevent KEYCODE_HOME
  shot 22_home_screen_widget 3
  if [ -z "$(nfind "Translate" "^Translate$")" ]; then
    adb shell input swipe 900 1200 150 1200 300
    shot 22b_home_screen_widget_page2 2
  fi
  if tap "@id/hint"; then
    # 1.10: a small translate window right on the home screen
    shot 23_opened_from_widget 2.5
    expect "translate window" "^(Copy text, or type here|Open in Trilingo)$"
    back
    # 1.11: after an update the widget is drawn anew (the old drawing opened the app wherever it was tapped)
    adb install -r "$APK" > /dev/null && log "app updated in place"
    sleep 4
    adb shell input keyevent KEYCODE_HOME; sleep 2
    # the widget may be on the second page of the home screen (as when it was added)
    if [ -z "$(nfind "Translate" "^Translate$")" ]; then adb shell input swipe 900 1200 150 1200 300; sleep 2; fi
    shot 23a_home_after_update 1
    wait_for "widget after update" "^Translate$" 20
    if tap "@id/hint"; then
      shot 23b_widget_after_update 2
      expect "translate window after update" "^(Copy text, or type here|Open in Trilingo)$"
      back
      # 1.37: Settings → "A tap on the widget opens" → Trilingo: the search bar opens the app itself
      open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
      if scroll_down_to "A tap on the widget opens"; then
        tap "A tap on the widget opens"; sleep 1
        tap "Trilingo option" "^Trilingo$"; sleep 1
        scroll_to "widget opens the app (setting)" "^Trilingo$" && log "ok: sees 'widget opens the app (setting)'"
        adb shell input keyevent KEYCODE_HOME; sleep 2
        if [ -z "$(nfind "Translate" "^Translate$")" ]; then adb shell input swipe 900 1200 150 1200 300; sleep 2; fi
        if tap "@id/hint"; then
          shot 23c_widget_opens_app 2.5
          wait_for "app from the widget" "^Type a word$" 10
          expect_not "no small window" "^(Copy text, or type here|Open in Trilingo)$"
          if keyboard_up 10; then
            log "ok: keyboard up after the widget"
            back; sleep 0.5
          else fail "keyboard not open after the widget opened the app"; fi
          # 2.09: it came over the page left open in the app (a test or a lesson was closed): Back goes back to it
          back; sleep 1
          expect "the page left open, after Back" "^A tap on the widget opens$"
          # from a tab it is the Translate tab, with the tab bar
          back; sleep 1
          adb shell input keyevent KEYCODE_HOME; sleep 2
          if [ -z "$(nfind "Translate" "^Translate$")" ]; then adb shell input swipe 900 1200 150 1200 300; sleep 2; fi
          tap "@id/hint"; sleep 2.5
          if keyboard_up 10; then
            expect "Learn tab above the keyboard (widget)" "^Learn$"
            back; sleep 0.5
          else fail "keyboard not open after the widget opened the Translate tab"; fi
        else
          fail "widget not found to open the app"
        fi
        # back to the small window, as before
        open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
        scroll_down_to "A tap on the widget opens" && { tap "A tap on the widget opens"; sleep 1; tap "small window option" "^A small window on the home screen$"; sleep 1; }
        back
      else
        fail "no 'A tap on the widget opens' setting"
      fi
    else
      fail "widget gone after the update"
    fi
  else
    fail "widget not visible on the home screen"
  fi
else
  shot 21x_no_widget_item 0.5
  fail "no 'Add widget' item"
fi

# 12c. 1.98: the Word card on the home screen: tapping the card turns it over (no window with the answer)
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
if scroll_down_to "Add Word card to home screen"; then
  adb shell input swipe 540 1500 540 1100 300; sleep 1
  tap "Add Word card to home screen"
  sleep 1.5
  shot 23d_pin_word_card 0.5
  tap_any "Add automatically" "ADD AUTOMATICALLY" "Add to home screen" "ADD TO HOME SCREEN" "Add" "ADD"
  sleep 2
  adb shell input keyevent KEYCODE_HOME; sleep 2
  # (on the search widget's page, or a later one)
  for k in 1 2 3; do
    [ -n "$(nfind "word card" "^(Show answer|Find words to save|Next word|Good)$")" ] && break
    adb shell input swipe 900 1200 150 1200 300; sleep 2
  done
  shot 23e_word_card 1
  if [ -n "$(nfind "word card" "^Show answer$")" ]; then
    expect "what to do" "^Do you know what it means\?$"
    tap "the card itself" "^Do you know what it means\?$"
    sleep 2.5
    shot 23f_word_card_turned 1
    expect "turned over: the answers" "^(Again|Good|Next word)$"
    expect_not "no window over it" "^Open in Trilingo$"
  elif [ -n "$(nfind "word card" "^Find words to save$")" ]; then
    log "word card: no saved words (the empty card)"
  else
    fail "word card not found on the home screen"
  fi
else
  fail "no 'Add Word card' item"
fi

# 12b. Back with a word on screen goes back to the home screen (recent words), not out of the app
open_app
type_text "Haus"
wait_result 20
if keyboard_up 1; then back; fi
back
wait_for "home after Back" "^Scan text$" 6
expect_not "result after Back" "^ENGLISH$"

# 12c. Back on Translate's home leaves the app, also with another tab open behind it (that tab does not come up)
tab Practice
wait_for "Practice tab" "^Today$" 8
tab Translate
wait_for "Translate tab" "^Type a word$" 8
if keyboard_up 2; then back; sleep 0.5; fi
back
sleep 1.5
FOCUS=$(adb shell dumpsys window | grep -E "mCurrentFocus" | head -1 | tr -d '\r')
case "$FOCUS" in
  # the translate window the widget opened earlier (step 12) is its own task and may come up behind
  *BubbleActivity*) log "ok: Back on Translate's home left the app (the earlier translate window is behind)" ;;
  *"$PKG"*) fail "Back on Translate's home did not leave the app ($FOCUS)" ;;
  *) log "ok: Back on Translate's home left the app" ;;
esac
expect_not "no tab after leaving" "^(Practice|Today|Me)$"
fi  # part widgets

if part screen; then
seed_saved              # a row for the page of saved words with the largest text
# 13. Large text and landscape
adb shell settings put system font_scale 1.3
open_app
type_text "house"; sleep 2
shot 24_large_text 1.5
# 2.10: twice the size: nothing is cut on the pages with the longest words
adb shell settings put system font_scale 2.0
open_app; keyboard_up 1 && back
shot 24b_home_200 1
tab Learn; sleep 2; shot 24c_learn_200 1
tab Practice; sleep 1; shot 24d_practice_200 0.5
tab Me; tap "Saved words"; sleep 1.5; shot 24e_saved_200 0.5
adb shell settings put system font_scale 1.0
open_app; keyboard_up 1 || tap "Type a word"
type_text "house"; sleep 2
turn 1
shot 25_landscape 2
# 1.24: the word group row ("At home · see all") pushes the cards under the keyboard sideways
# (Back closes the keyboard; the portrait-sized swipes of scroll_to would leave the app sideways)
if keyboard_up 1; then back; sleep 1; fi
# 1.35: the tab bar takes part of the short side too; a short sideways-sized swipe brings the cards up
if [ -z "$(nfind "a card" "^(PERSIAN|GERMAN)$")" ]; then
  WH=$(adb shell wm size | sed -n 's/.*: *\([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
  set -- $WH
  adb shell input swipe $(( ${2:-1920} / 2 )) $(( ${1:-1080} * 6 / 10 )) $(( ${2:-1920} / 2 )) $(( ${1:-1080} * 3 / 10 )) 400
  sleep 1
fi
expect "a card" "^(PERSIAN|GERMAN)$"
# sideways there is room for two columns: the meaning is next to the translation, without scrolling
shot 25b_landscape_two_columns 1
ROOT=$(grep -o 'bounds="\[0,0\]\[[0-9]*,[0-9]*\]"' "$OUT/25b_landscape_two_columns.xml" | head -1 | sed 's/.*\]\[\([0-9]*\),\([0-9]*\)\]"/\1 \2/')
set -- $ROOT
if [ "${1:-0}" -le "${2:-0}" ]; then
  log "not sideways — two columns not checked here"
elif scroll_to "picture" "^Picture: house.*" quiet; then
  P=$(nfind "picture" "^Picture: house.*")
  W=$(adb shell wm size | sed -n 's/.*: *\([0-9]*\)x\([0-9]*\).*/\2/p' | tail -1)     # sideways: the long side is the width
  if [ -z "$P" ]; then fail "picture gone from the screen after scrolling to it"
  else set -- $P; [ "$1" -gt $(( W / 2 )) ] && log "ok: the picture is in the right column" || fail "picture not in a second column (x=$1)"; fi
else
  log "no picture for house this time (picture service) — two columns not checked"
fi
turn 0
# 2.10: turning the phone keeps the word and the panel that is open on it
open_app; type_text "house"; wait_result 20
if keyboard_up 1; then back; sleep 1; fi
scroll_to "Examples" "^Examples$"; tap "Examples" "^Examples$"; sleep 2
turn 1; sleep 1
expect "the panel, sideways" "^Close$"
shot 25c_turned_with_panel 1
turn 0; sleep 1
expect "the panel, upright again" "^Close$"
back; sleep 1
expect_not "the panel is closed" "^Close$"
expect "the word is still there" "^(PERSIAN|GERMAN|Examples)$"

# 14. Update check button (the test build has a huge build number → "latest version" or "could not reach")
open_app; back
tab Me
scroll_to "Settings"
tap "Settings"
scroll_down_to "Check for updates now"      # near the end of a long Settings page
tap "Check for updates now"
shot 26_update_check 0.6
# Settings → About: where texts go, the sources with their licences, a problem reported (the row only: it opens a browser)
scroll_down_to "Where your texts go" "^Where your texts go$"
tap "Where your texts go" "^Where your texts go$"
wait_for "the privacy page" "^Text you translate → Google or MyMemory$" 10
shot 26h_privacy 0.5
scroll_to "LanguageTool named" "^A sentence you check → LanguageTool$" && log "ok: sees 'LanguageTool named'"
back; sleep 0.5
scroll_down_to "Sources and licences" "^Sources and licences$"
tap "Sources and licences" "^Sources and licences$"
wait_for "the sources" "^Wiktionary$" 10
shot 26i_sources 0.5
scroll_to "the font's licence" "^Lexend$" && tap "Lexend" "^Lexend$" \
  && { wait_for "the licence text" "(?s).*SIL OPEN FONT LICENSE.*" 10; shot 26j_licence 0.5; back; }
[ -n "$(nfind "Lexend" "^Lexend$")" ] && back
scroll_down_to "Report a problem" "^Report a problem$"
expect "Report a problem" "^Report a problem$"
back

# 15a. Data safety (1.75): the automatic backup's options in Settings, and the app still starts after a stop.
# Choosing a folder goes through the system's own picker, which differs between Android versions: only opened and
# left here (cancelled: the option stays off). A damaged data file cannot be made here (a release build allows
# no run-as): checked by hand.
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
scroll_down_to "Automatic backup" "^Automatic backup$"
expect "Automatic backup" "^Automatic backup$"
scroll_to "Folder" "^Folder$"            # the next row, under the option's three lines
expect "folder option" "^Folder$"
scroll_to "Not chosen yet" "^Not chosen yet$"
expect "no folder yet" "^Not chosen yet$"
shot 15a_auto_backup 0.5
tap "Automatic backup" "^Automatic backup$"
sleep 1
tap "Weekly" "^Weekly$" && {
  sleep 3
  shot 15a_folder_picker 0.5
  back; sleep 1.5
  [ -n "$(nfind "Automatic backup" "^Automatic backup$")" ] || { back; sleep 1.5; }
  scroll_to "Automatic backup" "^Automatic backup$"
  expect "still off after the picker was left" "^Off\nA backup file"
}
adb shell am force-stop "$PKG"; sleep 1
open_app; back
expect "the app starts after a stop" "^Translate$"
tab Me; scroll_to "Settings"; tap "Settings"
scroll_down_to "Automatic backup" "^Automatic backup$"
expect "option still there" "^Automatic backup$"
back

# 15b. Review plan (1.76): the reviews coming, on Progress. A hard word needs four lapses (days of reviews):
# the badge, the Hard words filter and the help line under "Again" are checked by hand.
open_app; back; tab Me
scroll_to "Progress" "^Progress$"
tap "Progress" "^Progress$"
wait_for "streak" "^days? in a row$" 10
scroll_to "forecast" "^Today \d+ · Tomorrow \d+ · Next 7 days \d+$" && log "ok: sees 'forecast'"
shot 15b_forecast 0.5
back
fi  # part screen

if part import; then
seed_saved              # Tisch is one of the file's words, already saved
# 15c. Import words (1.77): a CSV with a header row, a quoted meaning, a word already saved (Tisch) and a line
# without a meaning. The file is pushed to Download and chosen in the system's file picker; the picker's look
# differs between Android versions: if the file is not offered, the step fails and is checked by hand.
adb push ../fixtures/import_words.csv /sdcard/Download/import_words.csv > /dev/null 2>&1
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1 || true
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/import_words.csv > /dev/null 2>&1
open_app; back; tab Me
tap "Saved words"
sleep 1
tap "Import or export"
tap "Import words" "^Import words…$"
sleep 2.5
if [ -z "$(nfind "the file" "^import_words\.csv$")" ]; then
  # not in Recent: the list of places (only "Show roots", never the overflow menu), then Downloads
  p=$(nfind "Show roots"); [ -n "$p" ] && { adb shell input tap $p; sleep 1; }
  p=$(nfind "Downloads" "^Downloads?$"); [ -n "$p" ] && { adb shell input tap $p; sleep 1.5; }
fi
tap "the file" "^import_words\.csv$"
wait_for "import preview" "^New words: [0-9]+ · already saved: [1-9][0-9]* · lines skipped: 1$" 10
expect "quoted meaning kept whole" "^laufen  —  to run, to walk$"
expect "article kept" "^der Apfel  —  apple$"
expect "language" "^Words are in: German$"
expect "why a line is skipped" "^Skipped: without a meaning 1$"
shot 15c_import_preview 0.5
tap "Import" "^(Import|IMPORT)$"
wait_for "imported, and how many" "^[0-9]+ words imported$" 8
expect "the import can be undone" "^Undo$"
tap "Search saved words"
type_text "apfel"
sleep 1
expect "imported word" "^(der )?Apfel$"
shot 15c2_imported 0.5
back
[ -n "$(nfind "Search saved words")" ] && back

# 15d. Writing practice (1.78): a German task, two sentences, Check; the points and the length are marked, the
# model answer opens only after the check, and the draft is still there when the task is opened again.
open_app; back; tab Practice
scroll_to "Writing practice" "^Writing practice$"
tap "Writing practice" "^Writing practice$"
wait_for "writing tasks" "^A1$" 10
scroll_down_to "an A2 task" "^Help with the move$"
tap "Help with the move" "^Help with the move$"
wait_for "task" "^Write about:$" 8
expect_not "no model before a check" "^Show a model answer$"
tap "Write your text here"
type_text "Hallo Karim, kannst du mir am Samstag helfen? Wir treffen uns um 9 Uhr."
back                     # the keyboard
scroll_to "Check" "^(Check|CHECK)$"
tap "Check" "^(Check|CHECK)$"
sleep 2
scroll_to "length" "^Length: [0-9]+ words; aim for 30–45\.$" && log "ok: sees 'length'"
scroll_to "a point found" "^Probably written about: Bitten Sie um Hilfe\.$" && log "ok: sees 'a point found'"
scroll_to "the sentence it was found in" "^Because you wrote: “kannst du mir am Samstag helfen\?”$" && log "ok: sees 'the sentence it was found in'"
# a point the app did not find is a question, with a tick of the writer's own; 14 words are not a done task
scroll_to "a point not found" "^Did you write about this\? Fragen Sie nach dem Auto\.$" && log "ok: sees 'a point not found'"
scroll_to "not done yet" "^The task counts as done with at least 30 words and 2 points ticked\.$" && log "ok: sees 'not done yet'"
scroll_to "model button" "^Show a model answer$"
tap "Show a model answer" "^Show a model answer$"
scroll_to "model text" "^One way to write it\." && log "ok: sees 'model text'"
shot 15d_writing 0.5
back
wait_for "task list again" "^(A1|Help with the move)$" 8     # 1.94: the list keeps its place
scroll_down_to "the A2 task again" "^Help with the move$"
tap "Help with the move" "^Help with the move$"
wait_for "task again" "^Write about:$" 8
scroll_to "draft kept" "Hallo Karim, kannst du mir am Samstag helfen" && log "ok: sees 'draft kept'"
back; back

# 15e. Conversations (1.79): a conversation's lines, Listen, then the patient's role without scoring ("I said it"
# on each of the learner's lines, "Next" on the others) to the summary. Scoring by voice is checked by hand.
open_app; back; tab Practice
scroll_to "Conversations" "^Conversations$"
tap "Conversations" "^Conversations$"
sleep 1.5
scroll_down_to "conversation list" "^Making an appointment by phone$"
tap "Making an appointment by phone" "^Making an appointment by phone$"
wait_for "conversation" "^Tap a word to see its meaning, or tap next to the words .*" 8
# 2.10: read silently to its end, it counts: ✓ in the list
scroll_to "the end of the conversation" "^Be the Patient"
back
scroll_down_to "conversation list again" "^Making an appointment by phone$"
expect "the conversation read" "✓.*وقت گرفتن تلفنی"
tap "Making an appointment by phone" "^Making an appointment by phone$"
wait_for "conversation again" "^Tap a word to see its meaning, or tap next to the words .*" 8
tap "Listen to all" "^(Listen to all|LISTEN TO ALL)$"
sleep 2
tap_any "Stop" "STOP"
scroll_to "role" "^Be the Patient"
tap "Be the Patient" "^Be the Patient"
# 2.10: Back during a role asks, once a line was said
for i in 1 2 3 4; do
  sleep 1.2
  p=$(nfind "I said it" "^(I said it|I SAID IT)$"); if [ -n "$p" ]; then adb shell input tap $p; sleep 1; break; fi
  p=$(nfind "Next" "^(Next|NEXT)$"); [ -n "$p" ] && adb shell input tap $p
done
back
expect "Back asks" "^Stop this role\? Next time it starts again from the first line\.$"
tap "Keep going" "(?i)^keep going$"
for i in $(seq 1 30); do        # 16 lines now (doctor-appointment); slack for a line tapped twice
  sleep 1.2
  [ -n "$(nfind "summary" "^(You said all your lines\. Well done!|Your lines: [0-9]+% on average)$")" ] && break
  p=$(nfind "I said it" "^(I said it|I SAID IT)$"); if [ -n "$p" ]; then adb shell input tap $p; continue; fi
  p=$(nfind "Next" "^(Next|NEXT)$"); [ -n "$p" ] && adb shell input tap $p
done
expect "summary" "^(You said all your lines\. Well done!|Your lines: [0-9]+% on average)$"
shot 15e_dialogue_summary 0.5
back; back

# 15f. Sound pairs (1.80): the German groups; in a group, "Hear the difference", three answers (the first word
# each time), the marked answer and "Next". An emulator without a German voice shows the closed screen instead.
open_app; back; tab Practice
scroll_to "Sound pairs" "^Sound pairs$"
tap "Sound pairs" "^Sound pairs$"
wait_for "sounds or no voice" "^(u and ü|No German voice on this phone)$" 10
if [ -n "$(nfind "no voice" "^No German voice on this phone$")" ]; then
  expect "install voice" "^(Install voice|INSTALL VOICE)$"
  shot 15f_sounds_no_voice 0.5
  log "note: no German voice on this emulator; the drill itself was not run"
  back
else
  shot 15f_sounds_list 0.5
  tap "u and ü" "^u and ü$"
  wait_for "group" "^(Hear the difference|HEAR THE DIFFERENCE)$" 5
  tap "Hear the difference" "^(Hear the difference|HEAR THE DIFFERENCE)$"
  for i in 1 2 3; do
    wait_for "question $i" "^Which word did you hear\?$" 5
    tap "a choice" $'^[^\n]+\n[\u0600-\u06FF]'
    expect "marked" "^(Right!|Not quite\. Listen to both:)$"
    [ "$i" -eq 1 ] && shot 15f_sounds_answered 0.5
    tap "Next" "^(Next|NEXT)$"
  done
  expect "fourth question" "^Word 4 of [0-9]+"
  stop_round
  back; back
fi
fi  # part import

if part classdrills; then
seed_saved
# 2.20: My class is the book only, with a drill of one kind each: on the list of the whole book, in a Lektion of its own
# words. One article question answered, the next one asked, and Back asks before the round is left
open_app
back
tab Learn
scroll_to "My class" "^My class: .*"
tap "My class" "^My class: .*"
wait_for "the list" "^Search the book: a word, a question, a subject$" 20
scroll_to "the drills of the whole book" "^Practise the whole book$"
expect "meanings by themselves" "^Meanings: \d+ of \d+ right.*"
scroll_to "articles by themselves" "^der, die, das: \d+ of \d+ right.*"
scroll_to "plurals by themselves" "^Plurals: \d+ of \d+ right.*"
shot 26v_drills_of_the_book 0.5
tap "the plurals of the book" "^Plurals: \d+ of \d+ right.*"
wait_for "a round of plurals" "^What is the plural\?$" 10
expect "twenty in a round" "^Question 1 of 20$"
shot 26v_drill_plurals 0.5
back
wait_for "back on the list" "^(Practise the whole book|Plurals: \d+ of \d+ right.*)$" 8
scroll_to "Lektion 3" "^Lektion 3, .*"
tap "Lektion 3" "^Lektion 3, .*"
sleep 1.5
expect_not "only the book: no Read & talk" "^Read & talk.*"
scroll_to "the drills of the Lektion" "^Practise Lektion 3$"
scroll_to "its articles" "^der, die, das: 0 of \d+ right.*"
shot 26v_drills_of_lektion 0.5
tap "its articles" "^der, die, das: 0 of \d+ right.*"
wait_for "an article asked" "^der, die or das\?$" 10
tap "die" "^die$"
expect "judged" '^(Right!|Not quite: .*)$'
scroll_to "Next" "^Next$" quiet
tap "Next" "^Next$"
wait_for "articles only" "^der, die or das\?$" 5
shot 26v_drill_articles 0.5
back
sleep 1
wait_for "stop the round?" "^Stop this round\? .*" 5
tap "Stop" "(?i)^Stop$"      # the button, not the question above it
wait_for "back on the Lektion" "^(Practise Lektion 3|der, die, das: \d+ of \d+ right.*)$" 8
back
back
fi  # part classdrills

if part class; then
# the list of My class, wherever it is scrolled to
ON_LIST='^(Everything in one place|Search the book: a word, a question, a subject|Lektion \d+, .*|(Questions|Notes|Grammar|Plurals|Verbs|Verbs with a prefix|Phrases|Word groups) · \d+|Grammar lesson: .*|Practise the whole book)$'
seed_saved              # a word due, for the review's end
# 15g. 1.92: My class, a Lektion's quiz: a mix of questions (meaning, article, plural; a word heard to choose its
# meaning or to type it, when the phone has a German voice), each answered, then the summary
# after_node REGEX → "x y" of the first tappable node after the text that matches (a quiz question's first choice)
after_node() {
  dump
  python3 -c '
import re, sys, xml.etree.ElementTree as ET
rx = re.compile(sys.argv[2]); seen = False
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if not seen:
        seen = bool(rx.search(n.get("text") or ""))
        continue
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
    if n.get("clickable") == "true" and m:
        x1, y1, x2, y2 = map(int, m.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
' "$OUT/.ui.xml" "$1"
}
open_app
back
tab Learn
scroll_to "My class" "^My class: .*"
tap "My class" "^My class: .*"
wait_for "the list" "$ON_LIST" 20
scroll_to "Lektion 3" "^Lektion 3, .*"
tap "Lektion 3" "^Lektion 3, .*"
sleep 1.5
scroll_to "Quiz me" "^Quiz me$"
tap "Quiz me" "^Quiz me$"
KINDS=""
# q, not i: the helpers (wait_for, scroll_to) count with a global i. A quiz shorter than ten ends the loop at its
# summary, which then fails the "ten questions" check below.
for q in $(seq 1 10); do
  [ -n "$(nfind "" '^\d+ of \d+ right$')" ] && break
  wait_for "question $q" "^Question $q of \d+$" 10 || break
  P=""
  if [ -n "$(nfind "" '^What is the plural\?$')" ]; then K=plural; P=$(after_node '^What is the plural\?$')
  elif [ -n "$(nfind "" '^der, die or das\?$')" ]; then K=article; P=$(after_node '^der, die or das\?$')
  elif [ -n "$(nfind "" '^Listen: what does it mean\?$')" ]; then K=listen; P=$(after_node '^Listen: what does it mean\?$')
  elif [ -n "$(nfind "" '^What does it mean\?$')" ]; then K=meaning; P=$(after_node '^What does it mean\?$')
  elif [ -n "$(nfind "" '^Listen and write it')" ]; then K=type
  elif [ -n "$(nfind "" '^Say the word in ')" ]; then K=say
  else fail "quiz question $q: no question seen"; break; fi
  NEWKIND=1; case " $KINDS " in *" $K "*) NEWKIND=0 ;; esac
  [ "$NEWKIND" = 1 ] && { KINDS="$KINDS $K"; shot "26q_quiz_$K" 0.5; }
  case $K in
    type)
      tap "the field to type in" '^Write what you hear$'
      type_text "Haus"
      tap "Check" "^Check$"
      expect "a typed word judged" '^(Right!|Almost: .*|Not quite: .*)$'
      [ -n "$(nfind "" '^Right!$')" ] || expect "what was typed" '^You wrote: Haus$'
      ;;
    say) tap "I don't know" "^I don't know – show me$" ;;
    *) if [ -n "$P" ]; then adb shell input tap $P; sleep 0.8; else fail "quiz question $q ($K): no choice to tap"; fi ;;
  esac
  if [ "$K" != type ]; then
    JUDGED='^(Right!|Right – heard .*|Not quite: .*)$'
    # not judged: a picture of what is there (question 10 once, API 26, not understood)
    [ -n "$(nfind "" "$JUDGED")" ] || shot "26q_quiz_${K}_not_judged" 1
    expect "the answer judged" "$JUDGED"
  fi
  [ "$K" = plural ] && expect "the plural's rule" '.*(Most|Many|Masculine|Loan words|no change|no ending|irregular|جمع این|در جمع).*'
  [ "$NEWKIND" = 1 ] && shot "26q_quiz_${K}_answered" 0.5
  scroll_to "Next" "^Next$" quiet
  tap "Next" "^Next$" || break
done
log "quiz kinds seen:$KINDS"
case " $KINDS " in *" plural "*|*" article "*) ;; *) log "(no noun question in this quiz: the questions are random)";; esac
wait_for "the quiz summary, ten questions" '^\d+ of 10 right$' 10
shot 26q_quiz_done 0.5
back
back

# 15i. 1.99: a Lektion in parts (Overview, Words, Grammar …); "Learn 8 new words" runs Learn's lesson on the
# Lektion's next words: a word met there ("Got it") is saved in the Lektion's folder, and the Lektion counts it
open_app
back
tab Learn
scroll_to "My class" "^My class: .*"
tap "My class" "^My class: .*"
# under "continue Lektion 3" and the kinds of the book: the Lektionen may start below the first screen
wait_for "the list" "^Search the book: a word, a question, a subject$" 20
scroll_to "the Lektionen" "^Lektion 1, .*"
scroll_top
# 2.00: the search of the whole book: a word without its umlaut, a question, and where each is
tap "search the book" "^Search the book: a word, a question, a subject$"
type_text "madchen"
sleep 1.5
if keyboard_up 1; then back; fi
expect "found: das Mädchen" "^das Mädchen.*"
expect "found in Lektion 2" "^Lektion 2 · .*"
expect_not "the Lektionen hidden while searching" "^Lektion 1, .*"
shot 26t_search_word 0.5
clear_field
tap "search the book" "^Search the book: a word, a question, a subject$"
type_text "woher"
sleep 1.5
if keyboard_up 1; then back; fi
# the word woher may come first: the questions are further down
scroll_to "found: a question" "^Woher .*\?(\n.*)?$"
shot 26t_search_question 0.5
scroll_top       # 2.02: the notes come before the questions, so the field is above the screen now
clear_field
# a word group by its English name, before its words; a tap opens the Lektion's words at the group
tap "search the book" "^Search the book: a word, a question, a subject$"
type_text "weather"
sleep 1.5
if keyboard_up 1; then back; fi
expect "found: the word group Weather" "^Word groups$"
expect "the group Wetter" "^Wetter$"
shot 26t_search_group 0.5
tap "the group Wetter" "^Wetter$"
sleep 1.5
expect "its words, under the group's name" "^Wetter  ·  \d+$"
expect "the group's meaning" "^(Weather|آب و هوا)$"
shot 26t_group_words 0.5
back
sleep 1
clear_field
sleep 1
wait_for "the list again" "$ON_LIST" 5
scroll_to "the Lektionen again" "^Lektion 1, .*"
scroll_top
# 2.02: which small word goes with the time? "um" finds the word, then the notes that teach it, before the questions;
# a tap opens the Lektion's Notes at that note
tap "search the book" "^Search the book: a word, a question, a subject$"
type_text "um"
sleep 1.5
if keyboard_up 1; then back; fi
expect "found: the word um" "^um$"
scroll_to "found: the notes" "^Notes$"
scroll_to "the note on um and the clock" ".*um halb neun.*"
expect_not "no question before the notes" "^Questions$"
shot 26x_search_um 0.5
tap "the note on um and the clock" ".*um halb neun.*"
sleep 1.5
expect "the Lektion's notes" "^\d+ of \d+ notes ticked$|.*um halb neun.*"
expect "the note, not ticked yet" ".*um halb neun.*not ticked yet$"
shot 26x_note_of_um 0.5
back
sleep 1
scroll_top
clear_field
sleep 1
wait_for "the list again" "$ON_LIST" 5
scroll_to "the Lektionen again" "^Lektion 1, .*"
# 2.02: the notes of a Lektion are a part of their own: the Persian right to left, each German example on its line; a
# tap ticks a note
tap "Lektion 1" "^Lektion 1, .*"
sleep 1.5
tap "Notes part" "^Notes  \d+$"
sleep 1
expect "none ticked yet" "^0 of \d+ notes ticked$"
shot 26w_notes 1
tap "the first note" ".*\. not ticked yet$"
sleep 0.5
expect "one ticked" "^1 of \d+ notes ticked$"
expect "the note says so" ".*\. ticked: you know it$"
shot 26w_note_ticked 0.5
back
wait_for "back on the list" "$ON_LIST" 5
scroll_to "the Lektionen again" "^Lektion 1, .*"
scroll_top
# 2.00: everything in one place: all the questions of the book, then all the verbs with a prefix
KINDS_ROW='^(Questions|What you learn to do|Notes|Grammar|Word groups|der|die|das|Plurals|Verbs|Verbs with a prefix|Phrases|Other) · \d+$'
scroll_to "everything in one place" "^Everything in one place$"
# 2.02: all the notes of the book, by kind, and only the ones not ticked yet
scroll_to "all the notes" "^Notes · \d+$"
tap "all the notes" "^Notes · \d+$"
wait_for "the notes of the whole book" "^All \d+ notes of the book in one place.*" 10
expect "one ticked, of all" "^1 of \d+ notes ticked$"
expect "under Lektion 1" "^Lektion 1 · .*  ·  \d+$"
shot 26y_all_notes 0.5
tap "the small words" "^um, am, in, bei … · \d+$"
sleep 1
shot 26y_notes_small_words 0.5
scroll_down_to "the note on um and the clock" ".*um halb neun.*"
scroll_top; scroll_top; scroll_top
tap "only the open ones" "^Show only the notes not ticked yet.*"
sleep 1
tap "all the kinds" "^All · \d+$"
sleep 1
scroll_to "the notes of Lektion 1 not ticked" ".*\. not ticked yet$"
expect_not "no ticked note" ".*\. ticked: you know it$"
shot 26y_notes_open 0.5
back
wait_for "back on the list" "$ON_LIST" 5
scroll_to "the kinds" "$KINDS_ROW"
scroll_side_to "all the questions" "^Questions · \d+$" "$KINDS_ROW"
tap "all the questions" "^Questions · \d+$"
wait_for "the questions of the whole book" "^All \d+ questions of the book.*" 10
expect "under Lektion 1" "^Lektion 1 · .*  ·  \d+$"
expect "a question" "^.+\?\nAnswer: .*"
shot 26u_all_questions 0.5
back
wait_for "back on the list" "$ON_LIST" 5
# the kinds are one row that moves sideways
scroll_to "the kinds" "$KINDS_ROW"
scroll_side_to "the verbs with a prefix" "^Verbs with a prefix · \d+$" "$KINDS_ROW"
tap "the verbs with a prefix" "^Verbs with a prefix · \d+$"
wait_for "the verbs with a prefix of the whole book" "^All \d+ verbs of the book with a prefix.*" 10
expect "prefixes that come off" "^Prefixes that come off$"
expect "the prefix an-" "^an-$"
expect "anrufen" "^anrufen$"
shot 26u_all_prefixes 0.5
back
wait_for "back on the list" "$ON_LIST" 5
# 2.00: every noun with its plural, by how the plural is made
scroll_to "the kinds" "$KINDS_ROW"
scroll_side_to "the plurals" "^Plurals · \d+$" "$KINDS_ROW"
tap "the plurals" "^Plurals · \d+$"
wait_for "the plurals of the whole book" "^All \d+ nouns of the book with their plural.*" 10
expect "the -e group" "^Add -e · \d+$"
expect "a noun with its plural" "^der .+  ·  die .+"
shot 26u_all_plurals 0.5
back
wait_for "back on the list" "$ON_LIST" 5
# 2.00: the one page of which word goes with what (um, am, bei, nach …)
scroll_to "which word with what" "^Grammar lesson: (Which word with what|کدام کلمه کجا می‌آید).*"
tap "which word with what" "^Grammar lesson: (Which word with what|کدام کلمه کجا می‌آید).*"
sleep 1.5
expect "the which-word lesson" "^Card 1 of \d+$"
shot 26u_which_word 0.5
tap "Close lesson"
wait_for "back on the list" "^Grammar lesson: (Which word with what|کدام کلمه کجا می‌آید).*" 8
scroll_to "Lektion 2" "^Lektion 2, .*"
tap "Lektion 2" "^Lektion 2, .*"
sleep 1.5
expect "the parts of a Lektion" "^Overview$"
# 2.00: what the Lektion teaches to do, each line ticked by the learner
expect "in this Lektion you learn to" "^In this Lektion you learn to$"
expect "none ticked yet" "^0 of \d+ ticked$"
shot 26r_lektion_overview 0.5
scroll_to "a can-do line" ".*\. not ticked yet$"
tap "a can-do line" ".*\. not ticked yet$"
sleep 1
scroll_top
scroll_to "one ticked" "^1 of \d+ ticked$"
scroll_to "before class: learn the new words" "^Learn the new words: \d+ left$"
left_before=$(grep -oE 'Learn the new words?: [0-9]+ left' "$OUT/.ui.xml" | grep -oE '[0-9]+' | head -1)
scroll_to "after class: the notes" "^Read the notes: \d+ not ticked yet$"
shot 26r_lektion_notes_step 0.5
scroll_top
tap "Words part" "^Words  \d+$"
sleep 1
expect "the words part" "^\d+ of \d+ known · \d+ in this book's review$"
expect_not "the overview is not under the words" "^Before class$"
shot 26r_lektion_words 0.5
# 2.00: the words of one kind: die nouns only
scroll_to "the die filter" "^die · \d+$"
tap "the die filter" "^die · \d+$"
sleep 1
scroll_to "a die noun" "^die .+"
expect_not "no der noun among them" "^der [A-ZÄÖÜ].*"
shot 26r_words_die 0.5
scroll_top
scroll_to "all the words again" "^All · \d+$"
tap "all the words again" "^All · \d+$"
sleep 1
scroll_top
# 2.00: the questions of the Lektion, each with its meaning and an answer to hear
tap "Questions part" "^Questions  \d+$"
sleep 1
expect "a question" ".*\?$"
expect "an answer" "^Answer: .*"
shot 26r_lektion_questions 0.5
tap "Overview part" "^Overview$"
sleep 1
scroll_to "Learn 8 new words" "^Learn \d+ new words?$"
tap "Learn 8 new words" "^Learn \d+ new words?$"
wait_for "the lesson: a new word of the Lektion" "^New word$" 20
expect "the lesson's title" "^Lektion 2 · new words$"
shot 26r_lektion_learn 0.5
tap "Got it" "^Got it$"
sleep 1
back
wait_for "stop the lesson?" "^Stop this lesson\? .*" 5
tap "Stop" "(?i)^Stop$"      # the dialog's buttons are in capitals (STOP)
# back where the Lektion was left: at "Learn 8 new words", below its parts' tabs
wait_for "back on the Lektion" "^(Overview|Learn \d+ new words?)$" 10
# the word met is no longer a new word of the Lektion (and is not counted as one of the path's words of today)
sleep 1
scroll_top
scroll_to "Before class" "^(Learn the new words?: \d+ left|No new words left to learn)$" quiet
left_after=$(grep -oE 'Learn the new words?: [0-9]+ left' "$OUT/.ui.xml" | grep -oE '[0-9]+' | head -1)
if [ -n "$left_before" ] && [ "$left_before" -gt 1 ]; then
  [ "${left_after:-x}" = "$((left_before - 1))" ] && log "ok: one word fewer to learn ($left_before → $left_after)" \
    || fail "the word met should leave $((left_before - 1)) to learn, the Lektion says '${left_after:-none}'"
else
  log "(the Lektion had ${left_before:-no} words to learn: not counted)"
fi
back
back
# 15h. 1.93: the three styles. Notebook, then Three colours: Settings, Home with a word looked up, Learn, My class;
# then Classic again for the rest of the run.
style_shots() {   # $1: the choice's text, $2: the shots' name
  open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
  scroll_to "Style" "^Style$"
  tap "Style" "^Style$"
  sleep 0.5
  shot "26s_${2}_choice" 0.5
  tap "$1" "^$1$"
  sleep 1.5
  scroll_to "the style chosen" "^$1$"
  shot "26s_${2}_settings" 0.5
  open_app
  type_text "Haus"
  wait_result 20
  back
  shot "26s_${2}_home" 1
  tab Learn
  shot "26s_${2}_learn" 1
  scroll_to "My class" "^My class: .*" && tap "My class" "^My class: .*" && { wait_for "the list" "^Search the book: a word, a question, a subject$" 20; scroll_to "the Lektionen" "^Lektion 1, .*"; shot "26s_${2}_class" 1; back; }
}
# 2.17: Notebook is the style until another is chosen
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
scroll_to "Notebook without choosing" "^Notebook: calm, paper and ink$" && log "ok: Notebook is the default style"
style_shots "Notebook: calm, paper and ink" notebook
style_shots "Three colours: one per language" colours
open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
choose "Style" "Classic"
scroll_to "Classic again" "^Classic$"
back

# 15g. 1.95: a word drill from Practice uses the level's words too (no "save nouns first"); a review's end
# says how it went and the way on (Continue while words are due, else Done)
open_app; back; tab Practice
scroll_to "der · die · das" "^der · die · das$"
tap "der · die · das" "^der · die · das$"
wait_for "article question" "^Which article\?$" 20
shot 15g_article_drill 1
back                     # 2.10: nothing answered, nothing asked
wait_for "back on Practice" "^My mistakes$" 10
scroll_top
wait_for "Today: start" "^(Start review|Extra practice|Start the grammar questions)$" 15
shot 15g_practice_today 1
if [ -n "$(nfind "Start review" "^(Start review|Extra practice)$")" ]; then
  tap "Start review" "^(Start review|Extra practice)$"
  sleep 1.5
  expect "review counter" "^\d+ left( · \d+ again)?$"
  for i in $(seq 1 25); do
    [ -n "$(nfind "end" "^(Done|Continue · \d+ more due)$")" ] && break
    p=$(nfind show "^Show answer$"); [ -n "$p" ] && { adb shell input tap $p; sleep 0.8; }
    # a noun: its article answers (1.96: a wrong article cannot be counted as right, so the right one is chosen,
    # from the app's noun list, for the session to end)
    if [ -n "$(nfind chip "^das$")" ]; then
      a=$(python3 - "$OUT/.ui.xml" ../../app/src/main/assets/de_nouns.txt <<'PY'
import re, sys
ui = {'German', 'English', 'Persian', 'Review', 'Done', 'Continue', 'Good', 'Again', 'Easy', 'Hard'}
texts = [t for t in re.findall(r'text="([A-ZÄÖÜ][a-zäöüß]+)"', open(sys.argv[1], encoding='utf-8').read()) if t not in ui]
g = {}
for line in open(sys.argv[2], encoding='utf-8'):
    w, _, rest = line.partition('\t')
    if w in texts and w not in g: g[w] = rest[:1]
for t in texts:
    if t in g:
        print({'m': 'der', 'f': 'die', 'n': 'das'}.get(g[t], 'das')); break
PY
)
      p=$(nfind chip "^${a:-das}$"); [ -n "$p" ] && { adb shell input tap $p; sleep 0.8; }
    fi
    # the grade row is under the card: to the bottom, then the grade
    adb shell input swipe 540 1600 540 400 200; adb shell input swipe 540 1600 540 400 200; sleep 0.5
    p=$(nfind grade "^(Good|Continue)(, .*)?$"); [ -z "$p" ] && p=$(nfind right "^Count it as right( · .*)?$")
    [ -n "$p" ] && adb shell input tap $p
    sleep 0.8
  done
  shot 15g_review_end 1
  expect "review end: the way on" "^(Done|Continue · \d+ more due)$"
  expect "first try" "^\d+ of \d+ right the first time$"
  back
else
  log "nothing to review here: the review's end not checked"
fi
fi  # part class

if part dayword; then
# 18. 2.03: the word of the day has a look of its own, without a picture (a new install, no internet) and with one,
# light and dark; one line of the same colour above the recent words
net_off
adb shell pm clear "$PKG" > /dev/null; sleep 1
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null; sleep 3
pass_intro
keyboard_up 1 && back
# 2.09: an empty page has the way on
tab Me; tap "Saved words"; sleep 1
expect "no words yet" "^No saved words yet$"
tap "Open Translate" "^Open Translate$"; sleep 1
expect "Translate from the empty page" "^Type a word$"
# 2.10: what to do today, on top
expect "to do today" "^To do today$"
expect "a newcomer is invited" "^Learn your first German words$"
shot 29_today_new 0.5
# the button of To do today opens Learn; it begins nothing for a newcomer
tap "Start on To do today" "^Start$"
wait_for "Learn opened by it" "^Today's lesson$" 20
back
expect "Back leads to Translate" "^To do today$"
scroll_to "the word of the day" "^Word of the day · A1$"
expect "its meaning is to be guessed" "^Guess first, then tap to see the meaning$"
shot 29_day_card 1
tap "Guess first" "^Guess first, then tap to see the meaning$"; sleep 1
expect_not "Guess first, then tap to see the meaning"
expect "its meaning in English" "^English$"
expect "its meaning in Persian" "^Persian$"
shot 29_day_card_meaning 0.5
day_dark() {   # $1: Dark or Light
  open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
  choose "Theme" "$1"
  back; open_app; keyboard_up 1 && back
}
day_style() {  # $1: the style's name in its choice, $2: the shot's name
  open_app; back; tab Me; scroll_to "Settings"; tap "Settings"
  choose "Style" "$1"
  back; open_app; keyboard_up 1 && back
  scroll_to "the word of the day" "^Word of the day · A1$"
  shot "$2" 1
}
day_dark Dark
scroll_to "the word of the day" "^Word of the day · A1$"
shot 29_day_card_dark 1
day_style "Notebook: calm, paper and ink" 29_day_card_notebook_dark
day_style "Three colours: one per language" 29_day_card_colours_dark
day_dark Light
day_style "Notebook: calm, paper and ink" 29_day_card_notebook
day_style "Three colours: one per language" 29_day_card_colours
day_style "Classic" 29_day_card_again
net_on
# with the internet back: its picture, when the day's word has one
adb shell am force-stop "$PKG"; open_app; sleep 6
keyboard_up 1 && back
scroll_to "the word of the day" "^Word of the day · A1$"
shot 29_day_card_online 3
# with recent words: one line
seed_lookup house; open_app; keyboard_up 1 && back
wait_for "the word of the day on one line" "^Word of the day.*" 10
shot 29_day_line 1
# 2.10: the word saved above is the next thing to do; the lesson stands as a step
wait_for "a word to review on To do today" "^1 word to review$" 10
expect "the lesson as a step" "^Lesson$"
# 2.07: at A1 the units of Learn go by theme
open_app; back; tab Learn
wait_for "today's lesson" "^Today's lesson$" 20
scroll_to "units by theme" "^Unit 1 · Hello!$" && log "ok: sees 'units by theme'"
shot 29_learn_themes 1
fi  # part dayword

# 16. Crash check
# (with a time limit: without a device, adb logcat waits for one for ever)
timeout 60 adb logcat -d -b crash > "$OUT/crash.txt" 2>/dev/null
if grep -q "$PKG" "$OUT/crash.txt"; then fail "app crashed (see crash.txt)"; else log "ok: no crash"; fi
if grep -aqs "ANR in $PKG" "$OUT/logcat_live.txt"; then fail "app hung (ANR in logcat_live.txt)"; else log "ok: never hung"; fi
timeout 60 adb logcat -d | grep -iE "AndroidRuntime|$PKG" | tail -200 > "$OUT/logcat.txt"

if part update; then
# 17. Self-update from GitHub: an old build (same key) must find the latest release, download and install it.
# Last on purpose: it uninstalls the build under test (its data goes with it) and ends on the published release,
# so every other section and the crash check above must run before it.
adb shell cmd statusbar collapse > /dev/null 2>&1; adb shell input keyevent KEYCODE_HOME; sleep 1
if [ -f old.apk ] && [ "$API" -lt 30 ]; then
  log "self-update test skipped on API $API: the published APK has ARM code only (text recognition), and this x86 emulator cannot run ARM code"
elif [ -f old.apk ]; then
  adb uninstall "$PKG" > /dev/null
  adb install old.apk > /dev/null && log "old build installed"
  adb shell appops set "$PKG" REQUEST_INSTALL_PACKAGES allow
  adb shell am start -n "$PKG/.MainActivity" > /dev/null
  sleep 4
  pass_intro                                  # a new install shows the introduction first
  # a bar at the top of the main screen says so; a tap on it asks, with the size of the download
  wait_for "Update available" "^Update available: Trilingo " 90
  shot 27_update_offered 1
  tap "the update bar" "^Update available: Trilingo "
  wait_for "the size of the download" "(?s)The download is \\d+ MB" 10
  expect "Skip this version" "(?i)^Skip this version$"
  shot 27b_update_question 0.5
  tap_any "Update" "UPDATE"
  for i in $(seq 1 75); do
    sleep 2
    p=$(nfind "Update" '^(Update|UPDATE|Install|INSTALL)$')
    if [ -n "$p" ] && [ -z "$(nfind "Update available" "^Update available")" ]; then break; fi
  done
  shot 28_install_confirm 0.5
  tap_any "Update" "UPDATE" "Install" "INSTALL"
  sleep 8
  CODE=$(adb shell dumpsys package "$PKG" | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n1)
  if [ -n "$CODE" ] && [ "$CODE" -gt 1 ]; then log "ok: updated in-app to build $CODE"; else fail "in-app update did not install (versionCode=$CODE)"; fi
else
  log "self-update test skipped (no signing secret)"
fi
fi  # part update

rm -f "$OUT/.ui.xml"

kill "$LOGCAT_PID" 2>/dev/null
log "failures: $FAILS"
[ "$FAILS" -eq 0 ]
