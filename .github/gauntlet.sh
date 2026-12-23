#!/usr/bin/env bash
set -uo pipefail

URL="https://wwomsattpwhyddvweutj.supabase.co"
ANON="eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Ind3b21zYXR0cHdoeWRkdndldXRqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTcyNzMzNTQsImV4cCI6MjExMjg0OTM1NH0.mueDye9X5kfTfr4zJKzukoFoJgzoJZ2NBXBa6E8AATQ"
OUT=gauntlet
APK=gauntlet-apk/pulse.apk
PKG=com.ace.pulse
mkdir -p "$OUT"

adb() { timeout "${ADB_TIMEOUT:-60}" adb "$@"; }

check() {
  local name="$1" needle="$2" file="$3"
  if grep -qF -- "$needle" "$file" 2>/dev/null; then echo "$name: YES" >> "$OUT/checks.txt"; else echo "$name: NO" >> "$OUT/checks.txt"; fi
}
check_any() {
  local name="$1" needle="$2"; shift 2
  if grep -qF -- "$needle" "$@" 2>/dev/null; then echo "$name: YES" >> "$OUT/checks.txt"; else echo "$name: NO" >> "$OUT/checks.txt"; fi
}
dump_ui() {
  rm -f "$OUT/$1.xml"
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1 || true
  for _i in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
    adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1 || true
    if [ -s "$OUT/$1.xml" ]; then return 0; fi
    sleep 2
  done
}
tap_text() {
  local want="$1"; local mode="${2:-exact}"
  dump_ui last
  local coords
  coords=$(python3 - "$OUT/last.xml" "$want" "$mode" "$H" "$W" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, want, mode, H, W = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5])
try: root = ET.parse(path).getroot()
except Exception: print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def own_bounds(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m: return None
    x1, y1, x2, y2 = (int(m.group(i)) for i in (1, 2, 3, 4))
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None
def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None: return None
        b = own_bounds(cur)
        if b is not None: return b
        cur = parent.get(cur)
    return None
best_exact = None; best_any = None
for n in root.iter('node'):
    txt = (n.get('text') or '').strip(); desc = (n.get('content-desc') or '').strip()
    b = bounds(n)
    if b is None: continue
    x1, y1, x2, y2 = b; cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    if not (10 <= cx < W - 10 and 10 <= cy < H - 10): continue
    area = (x2 - x1) * (y2 - y1)
    for cand in (txt, desc):
        if not cand: continue
        if cand == want and (best_exact is None or area > best_exact[0]): best_exact = (area, cx, cy)
        if mode != 'exact' and want.lower() in cand.lower() and (best_any is None or area > best_any[0]): best_any = (area, cx, cy)
best = best_exact if best_exact is not None else (best_any if mode != 'exact' else None)
if best is not None: print(f"{best[1]} {best[2]}")
PY
)
  coords=$(echo "$coords" | tr -d '\r' | tail -1)
  if [ -n "$coords" ]; then
    adb shell input tap $coords; sleep 1
    echo "tapped [$want] at $coords" | tee -a "$OUT/taps.txt"
    return 0
  else
    echo "NOT FOUND: [$want]" | tee -a "$OUT/taps.txt"
    return 1
  fi
}
find_coords() {
  local want="$1"; local mode="${2:-exact}"
  dump_ui last
  local coords
  coords=$(python3 - "$OUT/last.xml" "$want" "$mode" "$H" "$W" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, want, mode, H, W = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5])
try: root = ET.parse(path).getroot()
except Exception: print(''); sys.exit(0)
parent = {c: p for p in root.iter() for c in p}
def own_bounds(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds') or '')
    if not m: return None
    x1, y1, x2, y2 = (int(m.group(i)) for i in (1, 2, 3, 4))
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None
def bounds(n):
    cur = n
    for _ in range(6):
        if cur is None: return None
        b = own_bounds(cur)
        if b is not None: return b
        cur = parent.get(cur)
    return None
best = None
for n in root.iter('node'):
    txt = (n.get('text') or '').strip(); desc = (n.get('content-desc') or '').strip()
    b = bounds(n)
    if b is None: continue
    x1, y1, x2, y2 = b; cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    if not (10 <= cx < W - 10 and 10 <= cy < H - 10): continue
    area = (x2 - x1) * (y2 - y1)
    for cand in (txt, desc):
        if not cand: continue
        if cand == want and (best is None or area > best[0]): best = (area, cx, cy)
        if mode != 'exact' and want.lower() in cand.lower() and (best is None or area > best[0]): best = (area, cx, cy)
if best is not None: print(f"{best[1]} {best[2]}")
PY
)
  echo "$coords" | tr -d '\r' | tail -1
}
long_press_text() {
  local want="$1"
  local coords
  coords=$(find_coords "$want" exact)
  if [ -n "$coords" ]; then
    adb shell input swipe $coords $coords 900
    sleep 2
    echo "long-pressed [$want] at $coords" | tee -a "$OUT/taps.txt"
    return 0
  else
    echo "LONGPRESS NOT FOUND: [$want]" | tee -a "$OUT/taps.txt"
    return 1
  fi
}
tap_reveal() {
  local want="$1"; local tries="${2:-3}"
  for _k in $(seq 1 "$tries"); do
    if tap_text "$want" exact; then return 0; fi
    adb shell input swipe 540 1200 540 460 280 || true
    sleep 1
  done
  return 1
}
dismiss_perm() {
  dump_ui permcheck
  if grep -qF "Allow Pulse to send you notifications" "$OUT/permcheck.xml" 2>/dev/null; then
    tap_text "Don’t allow" exact || true
    sleep 1
    echo "dismissed notification permission dialog" | tee -a "$OUT/taps.txt"
  fi
  rm -f "$OUT/permcheck.xml"
}
kb_off() {
  if adb shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -q 'mInputShown=true'; then
    adb shell input keyevent 4 || true; sleep 1
  fi
}
shot() {
  sleep "${2:-1}"
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true
  echo "shot $1"
}
scroll_down() { adb shell input swipe $((W / 2)) $((H * 78 / 100)) $((W / 2)) $((H * 38 / 100)) 320 || true; sleep 2; }
scroll_up() { adb shell input swipe $((W / 2)) $((H * 40 / 100)) $((W / 2)) $((H * 82 / 100)) 300 || true; sleep 2; }
scroll_to() {
  local want="$1" tries="${2:-5}"
  for _j in $(seq 1 "$tries"); do
    if tap_text "$want" exact; then return 0; fi
    scroll_down
  done
  return 1
}
scroll_find() {
  local want="$1" out="$2" tries="${3:-6}"
  for _j in $(seq 1 "$tries"); do
    dump_ui "$out"
    if grep -qF -- "$want" "$OUT/$out.xml" 2>/dev/null; then return 0; fi
    adb shell input swipe $((W / 2)) $((H * 58 / 100)) $((W / 2)) $((H * 46 / 100)) 300 || true
    sleep 1
  done
  for _k in 1 2 3 4; do
    adb shell input swipe $((W / 2)) $((H * 46 / 100)) $((W / 2)) $((H * 54 / 100)) 300 || true
    sleep 1
    dump_ui "$out"
    if grep -qF -- "$want" "$OUT/$out.xml" 2>/dev/null; then return 0; fi
  done
  return 1
}

# ---- account B prepared via API (channel 2) ----
RUN=$(date +%s | tail -c 5)
UA="pulsea${RUN}"; UB="pulseb${RUN}"; PW="pulsepass123"
curl -s -X POST "$URL/rest/v1/rpc/pulse_signup" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"p_username\":\"$UB\",\"p_password\":\"$PW\",\"p_display_name\":\"Pulse B\"}" > /dev/null
JB=$(curl -s -X POST "$URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$UB@pulse.app\",\"password\":\"$PW\"}")
TB=$(python3 -c "import sys,json; print(json.loads(sys.argv[1]).get('access_token',''))" "$JB" 2>/dev/null)
IB=$(python3 -c "import sys,json; print(json.loads(sys.argv[1]).get('user',{}).get('id',''))" "$JB" 2>/dev/null)
echo "secondary account: $UB $IB token=${#TB} chars" > "$OUT/second_account.txt"
ADB_TIMEOUT=120 adb wait-for-device
adb shell input keyevent 82 || true
adb shell settings put global hide_error_dialogs 1 || true
sleep 2
ADB_TIMEOUT=300 adb install -r "$APK" > "$OUT/install.txt" 2>&1 || { cat "$OUT/install.txt"; exit 1; }
adb shell pm clear "$PKG" > "$OUT/clear.txt" 2>&1 || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb logcat -c || true
sleep 2
SIZE=$(adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
: > "$OUT/checks.txt"; : > "$OUT/taps.txt"
echo "screen $SIZE" > "$OUT/screen.txt"

# ---- 1. auth screen ----
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null 2>&1 || true
shot 01-auth 4
dump_ui 01-auth
check "auth title" "PULSE" "$OUT/01-auth.xml"
check "auth tagline" "Private messaging, synced live" "$OUT/01-auth.xml"
check "auth username field" "Username" "$OUT/01-auth.xml"
check "auth password field" "Password" "$OUT/01-auth.xml"
check "auth sign up tab" "SIGN UP" "$OUT/01-auth.xml"

# ---- 2. sign up in the app ----
tap_text "SIGN UP" exact || true
sleep 1
tap_text "Username" exact || true; sleep 1; adb shell input text "$UA" || true; sleep 1; kb_off
tap_text "Display name" exact || true; sleep 1; adb shell input text "Ace" || true; sleep 1; kb_off
tap_text "Password" exact || true; sleep 1; adb shell input text "$PW" || true; sleep 1; kb_off
shot 02-signup-filled 1
tap_reveal "CREATE ACCOUNT" 4 || true
sleep 5
dismiss_perm
for _i in $(seq 1 10); do
  dump_ui 03-chats-empty
  if grep -qF "CHATS" "$OUT/03-chats-empty.xml" 2>/dev/null; then break; fi
  dismiss_perm
  sleep 2
done
shot 03-chats-empty 1
check "signup reaches main" "CHATS" "$OUT/03-chats-empty.xml"
check "tabs status" "STATUS" "$OUT/03-chats-empty.xml"
check "tabs people" "PEOPLE" "$OUT/03-chats-empty.xml"
check "tabs settings" "SETTINGS" "$OUT/03-chats-empty.xml"
check "empty chats title" "No chats yet" "$OUT/03-chats-empty.xml"
if grep -qE "Live|Connecting" "$OUT/03-chats-empty.xml" 2>/dev/null; then echo "connection status shown: YES" >> "$OUT/checks.txt"; else echo "connection status shown: NO" >> "$OUT/checks.txt"; fi

# ---- 3. find B and start chat ----
tap_text "PEOPLE" exact || true
sleep 2
dump_ui 04-people
check "people header" "PEOPLE" "$OUT/04-people.xml"
check "people find card" "Find your friends" "$OUT/04-people.xml"
check "people join group card" "Join a group" "$OUT/04-people.xml"
tap_text "Search @username or name" exact || true
sleep 1; adb shell input text "$UB" || true; sleep 1; kb_off
sleep 3
dump_ui 05-search-result
shot 05-search-result 1
check "search finds B" "@$UB" "$OUT/05-search-result.xml"
tap_text "@$UB" exact || true
sleep 4
shot 06-chat-open 1
dump_ui 06-chat-open
check "chat opened" "Message" "$OUT/06-chat-open.xml"

# ---- 4. cross-account realtime message from B ----
BChat=""
for _i in $(seq 1 15); do
  BChat=$(curl -s "$URL/rest/v1/pulse_chat_members?user_id=eq.$IB&select=chat_id" -H "apikey: $ANON" -H "Authorization: Bearer $TB" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d[0]['chat_id'] if d else '')" 2>/dev/null)
  [ -n "$BChat" ] && break
  sleep 1
done
echo "B sees chat: $BChat" >> "$OUT/second_account.txt"
if [ -n "$BChat" ]; then
  curl -s -X PATCH "$URL/rest/v1/pulse_chats?id=eq.$BChat" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d '{"disappearing_seconds":3600}' > /dev/null
  DS=$(curl -s "$URL/rest/v1/pulse_chats?id=eq.$BChat&select=disappearing_seconds" -H "apikey: $ANON" -H "Authorization: Bearer $TB" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d[0].get('disappearing_seconds',0) if d else 0)" 2>/dev/null)
  if [ "$DS" = "3600" ]; then echo "dm disappearing turns on: YES" >> "$OUT/checks.txt"; else echo "dm disappearing turns on: NO" >> "$OUT/checks.txt"; fi
  curl -s -X PATCH "$URL/rest/v1/pulse_chats?id=eq.$BChat" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d '{"disappearing_seconds":0}' > /dev/null
else
  echo "dm disappearing turns on: NO (no chat)" >> "$OUT/checks.txt"
fi
if [ -n "$BChat" ]; then
  curl -s -X POST "$URL/rest/v1/pulse_messages" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d "{\"chat_id\":\"$BChat\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"Hi from B phone\"}" > /dev/null
  T0=$(date +%s)
  FOUND="NO"
  for _i in $(seq 1 8); do
    sleep 1
    dump_ui 07-live
    if grep -qF "Hi from B phone" "$OUT/07-live.xml" 2>/dev/null; then FOUND="YES"; break; fi
  done
  T1=$(date +%s)
  echo "realtime receive seconds: $((T1 - T0))" >> "$OUT/checks.txt"
  if [ "$FOUND" = "YES" ]; then echo "B message arrives live in chat: YES" >> "$OUT/checks.txt"; else echo "B message arrives live in chat: NO" >> "$OUT/checks.txt"; fi
else
  echo "B message arrives live in chat: NO (no chat found for B)" >> "$OUT/checks.txt"
fi
if [ -n "$BChat" ]; then
  curl -s -X POST "$URL/rest/v1/pulse_messages" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d "{\"chat_id\":\"$BChat\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"@all are you there\"}" > /dev/null
  MFOUND="NO"
  for _i in $(seq 1 8); do
    sleep 1
    dump_ui 07b-mention
    if grep -qF "MENTIONED YOU" "$OUT/07b-mention.xml" 2>/dev/null; then MFOUND="YES"; break; fi
  done
  if [ "$MFOUND" = "YES" ]; then echo "mention tag shown: YES" >> "$OUT/checks.txt"; else echo "mention tag shown: NO" >> "$OUT/checks.txt"; fi
fi
if [ -n "$BChat" ]; then
  curl -s -X POST "$URL/rest/v1/pulse_messages" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d "{\"chat_id\":\"$BChat\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"This is *bold* and _italic_\"}" > /dev/null
  RFOUND="NO"
  for _i in $(seq 1 8); do
    sleep 1
    dump_ui 07c-format
    if grep -qF "This is bold and italic" "$OUT/07c-format.xml" 2>/dev/null; then RFOUND="YES"; break; fi
  done
  if [ "$RFOUND" = "YES" ]; then echo "rich text formatting: YES" >> "$OUT/checks.txt"; else echo "rich text formatting: NO" >> "$OUT/checks.txt"; fi
fi
shot 07-live-msg 1

# ---- 5. reply from the app, B receives it ----
tap_text "Message" exact || true
sleep 1; adb shell input text "Hey%sB%sfrom%sAce" || true; sleep 1; kb_off
shot 08-reply-typed 1
tap_text "➤" exact || true
sleep 4
GOT="NO"
for _i in $(seq 1 8); do
  R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&select=body&order=created_at.desc&limit=10" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
  if echo "$R" | grep -qF "Hey B from Ace"; then GOT="YES"; break; fi
  sleep 1
done
if [ "$GOT" = "YES" ]; then echo "A reply reaches B via Supabase: YES" >> "$OUT/checks.txt"; else echo "A reply reaches B via Supabase: NO" >> "$OUT/checks.txt"; fi
shot 09-chat-reply 1
dump_ui 09-chat-reply
check "reply visible in app" "Hey B from Ace" "$OUT/09-chat-reply.xml"

# ---- 5b. poll in chat ----
tap_text "＋" exact || true
sleep 2
dump_ui 09b-attach
check "attach sheet poll" "Poll" "$OUT/09b-attach.xml"
check "attach sheet send later" "Send later" "$OUT/09b-attach.xml"
tap_text "Poll" exact || true
sleep 2
dump_ui 09c-poll-dialog
check "poll dialog" "New poll" "$OUT/09c-poll-dialog.xml"
tap_text "Question" exact || true; sleep 2; adb shell input text "BestSport" || true; sleep 1; kb_off
tap_text "Option 1" exact || true; sleep 2; adb shell input text "Football" || true; sleep 1; kb_off
tap_text "Option 2" exact || true; sleep 2; adb shell input text "Tennis" || true; sleep 1; kb_off
shot 09d-poll-filled 1
tap_reveal "CREATE POLL" 3 || true
sleep 5
shot 09e-poll-sent 1
dump_ui 09e-poll-sent
if ! grep -qF "BestSport" "$OUT/09e-poll-sent.xml" 2>/dev/null; then
  adb shell input swipe $((W / 2)) $((H * 62 / 100)) $((W / 2)) $((H * 46 / 100)) 250 || true
  sleep 2
  dump_ui 09e-poll-sent
fi
check "poll question shown" "BestSport" "$OUT/09e-poll-sent.xml"
check "poll option shown" "Football" "$OUT/09e-poll-sent.xml"
if ! tap_text "Football" exact; then
  adb shell input swipe $((W / 2)) $((H * 62 / 100)) $((W / 2)) $((H * 46 / 100)) 250 || true
  sleep 2
  tap_text "Football" exact || true
fi
sleep 4
dump_ui 09f-poll-voted
if grep -qF 'text="1"' "$OUT/09f-poll-voted.xml" 2>/dev/null; then echo "poll vote counted: YES" >> "$OUT/checks.txt"; else echo "poll vote counted: NO" >> "$OUT/checks.txt"; fi

# ---- 5b2. sticker packs (1.3) ----
tap_text "＋" exact || true
sleep 2
tap_text "Sticker" exact || true
sleep 2
dump_ui 09i-stickers
check "sticker sheet" "STICKERS" "$OUT/09i-stickers.xml"
check "sticker pack reactions" "REACTIONS" "$OUT/09i-stickers.xml"
check "sticker pack party" "PARTY" "$OUT/09i-stickers.xml"
check "sticker pack mood" "MOOD" "$OUT/09i-stickers.xml"
check "sticker pack sport" "SPORT" "$OUT/09i-stickers.xml"
check "sticker pack food" "FOOD" "$OUT/09i-stickers.xml"
adb shell input keyevent 4 || true
sleep 2

# ---- 5b3. send later (1.5) ----
tap_text "Message" exact || true
sleep 1; adb shell input text "latermsg" || true; sleep 1; kb_off
tap_text "＋" exact || true
sleep 2
dump_ui 09s-later-menu
tap_text "Send later" exact || true
sleep 2
dump_ui 09s-later-dialog
check "send later dialog" "In 1 minute" "$OUT/09s-later-dialog.xml"
check "send later presets" "Tomorrow 9:00" "$OUT/09s-later-dialog.xml"
tap_text "In 1 minute" exact || true
sleep 3
shot 09s-later-scheduled 1
dump_ui 09s-later-scheduled
check "scheduled banner" "Scheduled for" "$OUT/09s-later-scheduled.xml"
SL="NO"
if [ -n "$BChat" ]; then
  for _i in $(seq 1 30); do
    sleep 4
    R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&select=body&order=created_at.desc&limit=10" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
    if echo "$R" | grep -qF "latermsg"; then SL="YES"; break; fi
  done
fi
if [ "$SL" = "YES" ]; then echo "scheduled message sent later: YES" >> "$OUT/checks.txt"; else echo "scheduled message sent later: NO" >> "$OUT/checks.txt"; fi
shot 09s-later-sent 1

# ---- 5c. pin message + star it ----
long_press_text "Hey B from Ace" || true
sleep 2
dump_ui 09g-msg-sheet
check "message sheet star" "Star" "$OUT/09g-msg-sheet.xml"
check "message sheet pin" "Pin message" "$OUT/09g-msg-sheet.xml"
check "message sheet info" "Message info" "$OUT/09g-msg-sheet.xml"
check "message sheet remind" "Remind me" "$OUT/09g-msg-sheet.xml"
tap_text "Message info" exact || true
sleep 2
dump_ui 09g2-msg-info
check "msg info dialog" "Message info" "$OUT/09g2-msg-info.xml"
check "msg info shows member" "Pulse B" "$OUT/09g2-msg-info.xml"
if grep -qE "Not delivered yet|Delivered|Seen ·" "$OUT/09g2-msg-info.xml" 2>/dev/null; then echo "msg info status line: YES" >> "$OUT/checks.txt"; else echo "msg info status line: NO" >> "$OUT/checks.txt"; fi
tap_text "CLOSE" exact || true
sleep 1
# ---- 5c2. multi-forward (1.8) ----
long_press_text "Hey B from Ace" || true
sleep 2
tap_text "Forward" exact || true
sleep 2
dump_ui 09f-forward-dialog
check "forward dialog" "Forward to" "$OUT/09f-forward-dialog.xml"
check "forward pick prompt" "Pick one or more chats" "$OUT/09f-forward-dialog.xml"
check "forward button" "FORWARD" "$OUT/09f-forward-dialog.xml"
tap_text "Pulse B" exact || true
sleep 1
tap_text "FORWARD" exact || true
sleep 3
FW="NO"
if [ -n "$BChat" ]; then
  R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&forwarded=eq.true&select=id" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
  if echo "$R" | grep -q '"id"'; then FW="YES"; fi
fi
if [ "$FW" = "YES" ]; then echo "forwarded message reached chat: YES" >> "$OUT/checks.txt"; else echo "forwarded message reached chat: NO" >> "$OUT/checks.txt"; fi
# ---- 5d. remind me (1.6) ----
long_press_text "Hey B from Ace" || true
sleep 2
tap_text "Remind me" exact || true
sleep 2
dump_ui 09r-remind-dialog
check "remind dialog" "Remind me" "$OUT/09r-remind-dialog.xml"
check "remind preset 1 minute" "In 1 minute" "$OUT/09r-remind-dialog.xml"
check "remind preset tomorrow" "Tomorrow 9:00" "$OUT/09r-remind-dialog.xml"
tap_text "In 1 minute" exact || true
sleep 2
long_press_text "Hey B from Ace" || true
sleep 2
tap_text "Remind me" exact || true
sleep 2
tap_text "In 1 hour" exact || true
sleep 2
long_press_text "Hey B from Ace" || true
sleep 2
tap_text "Pin message" exact || true
sleep 3
dump_ui 09h-pinned
check "pinned banner" "Pinned message" "$OUT/09h-pinned.xml"
long_press_text "Hey B from Ace" || true
sleep 2
tap_text "Star" exact || true
sleep 2

# ---- 6. chat menu + lock chat ----
tap_text "⋮" exact || true
sleep 2
dump_ui 10-menu
check "chat menu chat info" "Chat info" "$OUT/10-menu.xml"
check "chat menu lock" "Lock chat" "$OUT/10-menu.xml"
check "chat menu disappearing" "Disappearing messages" "$OUT/10-menu.xml"
check "chat menu export" "Export chat" "$OUT/10-menu.xml"
tap_text "Export chat" exact || true
sleep 3
EXF=$(adb shell ls /sdcard/Download/Pulse 2>/dev/null | tr -d '\r' | grep -c '\.txt' || true)
if [ "${EXF:-0}" -gt 0 ]; then echo "export chat file saved: YES" >> "$OUT/checks.txt"; else echo "export chat file saved: NO" >> "$OUT/checks.txt"; fi
for _k in 1 2 3 4; do
  tap_text "⋮" exact || true
  sleep 2
  dump_ui 10b-menu
  if grep -qF "Lock chat" "$OUT/10b-menu.xml" 2>/dev/null; then break; fi
  sleep 1
done
tap_text "Lock chat" exact || true
sleep 2
dump_ui 11-setpin
check "set pin dialog" "SET PIN" "$OUT/11-setpin.xml"
if tap_text "PIN" exact; then sleep 1; adb shell input text "1234" || true; sleep 1; kb_off; sleep 2; fi
tap_reveal "SET PIN" 2 || true
sleep 3
kb_off; sleep 6
tap_text "←" exact || true
sleep 2
dump_ui 12-locked-list
if ! grep -qF "CHATS" "$OUT/12-locked-list.xml" 2>/dev/null; then
  tap_text "←" exact || true
  sleep 2
fi
tap_text "CHATS" exact || true
sleep 2
shot 12-locked-list 1
dump_ui 12-locked-list
check "locked section" "LOCKED" "$OUT/12-locked-list.xml"
check "locked row title" "Locked chat" "$OUT/12-locked-list.xml"
tap_text "Locked chat" exact || true
sleep 2
shot 13-unlock-dialog 1
dump_ui 13-unlock-dialog
check "unlock dialog" "Unlock chat" "$OUT/13-unlock-dialog.xml"
if tap_text "PIN" exact; then sleep 1; adb shell input text "1234" || true; sleep 1; kb_off; sleep 2; fi
tap_reveal "UNLOCK" 2 || true
sleep 3
dump_ui 14-unlocked-list
check "locked chat unlocked in list" "Pulse B" "$OUT/14-unlocked-list.xml"
tap_text "Pulse B" exact || true
sleep 3
dump_ui 14-unlocked-open
check "locked chat opens after pin" "Message" "$OUT/14-unlocked-open.xml"
tap_text "←" exact || true
sleep 2

# ---- 7. status ----
tap_text "STATUS" exact || true
sleep 2
dump_ui 15-status
check "status title" "My status" "$OUT/15-status.xml"
tap_text "My status" exact || true
sleep 2
dump_ui 16-status-new
check "new status sheet" "NEW STATUS" "$OUT/16-status-new.xml"
tap_text "Type your status" exact || true
sleep 1; adb shell input text "Hello%sfrom%sAce" || true; sleep 1; kb_off
tap_reveal "POST STATUS" 3 || true
sleep 3
shot 17-status-posted 1
dump_ui 17-status-posted
check "status posted count" "1 update" "$OUT/17-status-posted.xml"

# ---- 8. settings + app passcode lock ----
tap_text "SETTINGS" exact || true
sleep 3
shot 18-settings 1
dump_ui 18-settings
check "settings title" "SETTINGS" "$OUT/18-settings.xml"
check "settings username" "@$UA" "$OUT/18-settings.xml"
check "settings save profile" "SAVE PROFILE" "$OUT/18-settings.xml"
scroll_find "App passcode" 18b-settings-security 7 || true
check "settings app passcode row" "App passcode" "$OUT/18b-settings-security.xml"
tap_text "SET PASSCODE" exact || true
sleep 2
dump_ui 19-passcode-set
check "passcode dialog" "Set app passcode" "$OUT/19-passcode-set.xml"
tap_text "PIN" exact || true; sleep 1; adb shell input text "4321" || true; sleep 1; kb_off
tap_text "SET PIN" exact || true
sleep 2
adb shell am force-stop "$PKG" || true
sleep 1
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null 2>&1 || true
sleep 4
shot 20-lockgate 1
dump_ui 20-lockgate
check "app lock gate" "App locked" "$OUT/20-lockgate.xml"
tap_text "Passcode" exact || true; sleep 1; adb shell input text "4321" || true; sleep 1; kb_off
tap_text "UNLOCK" exact || true
sleep 4
dismiss_perm
for _i in $(seq 1 8); do
  dump_ui 21-unlocked-main
  if grep -qF "CHATS" "$OUT/21-unlocked-main.xml" 2>/dev/null; then break; fi
  dismiss_perm
  sleep 2
done
check "unlocked to main" "CHATS" "$OUT/21-unlocked-main.xml"

tap_text "CHATS" exact || true
sleep 2
if ! grep -qF "Pulse B" "$OUT/21-unlocked-main.xml" 2>/dev/null; then
  tap_text "Locked chat" exact || true
  sleep 2
  tap_text "PIN" exact || true; sleep 1; adb shell input text "1234" || true; sleep 1; kb_off
  tap_text "UNLOCK" exact || true
  sleep 3
fi
shot 22-chats-list 1
dump_ui 22-chats-list
check "chat list shows B" "Pulse B" "$OUT/22-chats-list.xml"

# ---- 8a0. home filter chips (1.7) ----
check "home filter chip all" "ALL" "$OUT/22-chats-list.xml"
check "home filter chip unread" "UNREAD" "$OUT/22-chats-list.xml"
check "home filter chip groups" "GROUPS" "$OUT/22-chats-list.xml"
tap_text "UNREAD" exact || true
sleep 2
dump_ui 22h-unread-filter
check "home unread filter empty" "No unread chats" "$OUT/22h-unread-filter.xml"
tap_text "GROUPS" exact || true
sleep 2
dump_ui 22h-groups-filter
check "home groups filter empty" "No group chats yet" "$OUT/22h-groups-filter.xml"
tap_text "ALL" exact || true
sleep 2
dump_ui 22h-all-filter
check "home all filter shows B" "Pulse B" "$OUT/22h-all-filter.xml"

# ---- 8a1. broadcast (1.6) ----
tap_text "📣" exact || true
sleep 2
dump_ui 22g-broadcast
check "broadcast dialog" "NEW BROADCAST" "$OUT/22g-broadcast.xml"
check "broadcast lists B" "Pulse B" "$OUT/22g-broadcast.xml"
tap_text "Pulse B" exact || true
sleep 1
tap_text "Message" exact || true
sleep 1; adb shell input text "broadcastone" || true; sleep 1; kb_off
tap_text "List name" exact || true
sleep 1; adb shell input text "Team" || true; sleep 1; kb_off
tap_text "SAVE LIST" exact || true
sleep 2
tap_text "SEND BROADCAST" exact || true
sleep 4
BR="NO"
if [ -n "$BChat" ]; then
  R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&select=body&order=created_at.desc&limit=10" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
  if echo "$R" | grep -qF "broadcastone"; then BR="YES"; fi
fi
if [ "$BR" = "YES" ]; then echo "broadcast reached B: YES" >> "$OUT/checks.txt"; else echo "broadcast reached B: NO" >> "$OUT/checks.txt"; fi
tap_text "📣" exact || true
sleep 2
dump_ui 22g2-broadcast-lists
check "broadcast saved lists header" "SAVED LISTS" "$OUT/22g2-broadcast-lists.xml"
check "broadcast saved list shown" "Team" "$OUT/22g2-broadcast-lists.xml"
tap_text "Team" exact || true
sleep 1
tap_text "CANCEL" exact || true
sleep 1

# ---- 8a2. draft shown on home (1.3) ----
tap_text "Pulse B" exact || true
sleep 3
tap_text "Message" exact || true
sleep 1; adb shell input text "draftone" || true; sleep 1; kb_off
tap_text "←" exact || true
sleep 3
dump_ui 22d-draft
check "draft shown in chat list" "Draft: draftone" "$OUT/22d-draft.xml"

# ---- 8b. chat long-press: mark as unread ----
long_press_text "Pulse B" || true
sleep 2
dump_ui 22b-chat-sheet
check "chat sheet mark as unread" "Mark as unread" "$OUT/22b-chat-sheet.xml"
tap_text "Mark as unread" exact || true
sleep 3
dump_ui 22c-unread
if grep -q 'text="1"' "$OUT/22c-unread.xml" 2>/dev/null; then echo "mark as unread badge: YES" >> "$OUT/checks.txt"; else echo "mark as unread badge: NO" >> "$OUT/checks.txt"; fi
if grep -qF "✓✓" "$OUT/22c-unread.xml" 2>/dev/null; then echo "mark all read button: YES" >> "$OUT/checks.txt"; else echo "mark all read button: NO" >> "$OUT/checks.txt"; fi
tap_text "✓✓" exact || true
sleep 3
dump_ui 22e-markallread
if grep -q 'text="1"' "$OUT/22e-markallread.xml" 2>/dev/null; then echo "mark all read clears badge: NO" >> "$OUT/checks.txt"; else echo "mark all read clears badge: YES" >> "$OUT/checks.txt"; fi

# ---- 8c. unread divider in chat (1.5) ----
if [ -n "$BChat" ]; then
  curl -s -X POST "$URL/rest/v1/pulse_messages" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d "{\"chat_id\":\"$BChat\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"fresh unread line\"}" > /dev/null
  curl -s -X POST "$URL/rest/v1/pulse_messages" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json" -d "{\"chat_id\":\"$BChat\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"check https://pulse.app link\"}" > /dev/null
  sleep 13
  tap_text "Pulse B" exact || true
  sleep 4
  shot 22f-unread-divider 1
  dump_ui 22f-unread-divider
  check "unread divider shown" "UNREAD MESSAGES" "$OUT/22f-unread-divider.xml"
  check "unread message visible" "fresh unread line" "$OUT/22f-unread-divider.xml"
  # ---- 8c2. in-chat search filters (1.7) ----
  tap_text "🔍" exact || true
  sleep 2
  dump_ui 22h-search-open
  check "search filter chip text" "TEXT" "$OUT/22h-search-open.xml"
  check "search filter chip media" "MEDIA" "$OUT/22h-search-open.xml"
  check "search filter chip links" "LINKS" "$OUT/22h-search-open.xml"
  tap_text "Search in chat" exact || true
  sleep 1; adb shell input text "pulse.app" || true; sleep 1; kb_off
  sleep 2
  dump_ui 22h-search-all
  check "search query finds link" "1 match" "$OUT/22h-search-all.xml"
  tap_text "MEDIA" exact || true
  sleep 2
  dump_ui 22h-search-media
  check "search media filter empty" "No matches" "$OUT/22h-search-media.xml"
  tap_text "LINKS" exact || true
  sleep 2
  shot 22h-search-links 1
  dump_ui 22h-search-links
  check "search links filter finds link" "1 match" "$OUT/22h-search-links.xml"
  check "search links shows link message" "check https://pulse.app link" "$OUT/22h-search-links.xml"
  tap_text "🔍" exact || true
  sleep 1
  tap_text "←" exact || true
  sleep 2
  # ---- 8c3. global message search (1.8) ----
  tap_text "🔍" exact || true
  sleep 2
  tap_text "Search chats" exact || true
  sleep 1; adb shell input text "hey%sB" || true; sleep 1; kb_off
  sleep 4
  shot 22j-global-search 1
  dump_ui 22j-global-search
  check "global search messages section" "MESSAGES · " "$OUT/22j-global-search.xml"
  check "global search finds message" "Hey B from Ace" "$OUT/22j-global-search.xml"
  check "global search no chats match" "No chats match" "$OUT/22j-global-search.xml"
  tap_text "🔍" exact || true
  sleep 1
else
  echo "unread divider shown: NO (no chat)" >> "$OUT/checks.txt"
fi

# ---- 9. settings extras: starred, blocked, version ----
tap_text "SETTINGS" exact || true
sleep 2
scroll_down; scroll_down; sleep 1
dump_ui 23-settings-chats
check "settings starred row" "STARRED MESSAGES" "$OUT/23-settings-chats.xml"
check "settings blocked row" "BLOCKED USERS" "$OUT/23-settings-chats.xml"
check "settings text size row" "Text size" "$OUT/23-settings-chats.xml"
check "settings text size chips" "LARGE" "$OUT/23-settings-chats.xml"
check "settings reminders row" "REMINDERS &amp; SCHEDULED" "$OUT/23-settings-chats.xml"
check "settings folders row" "CHAT FOLDERS" "$OUT/23-settings-chats.xml"
check "settings quick replies row" "QUICK REPLIES" "$OUT/23-settings-chats.xml"
tap_text "STARRED MESSAGES" exact || true
sleep 4
shot 24-starred 1
dump_ui 24-starred
check "starred screen shows message" "Hey B from Ace" "$OUT/24-starred.xml"
tap_text "←" exact || true
sleep 2
scroll_down; scroll_down; sleep 1
tap_text "BLOCKED USERS" exact || true
sleep 3
dump_ui 25-blocked
check "blocked screen empty" "No one is blocked" "$OUT/25-blocked.xml"
tap_text "←" exact || true
sleep 2
# ---- 9b. reminders & scheduled screen (1.7) ----
scroll_down; scroll_down; sleep 1
tap_text "REMINDERS & SCHEDULED" exact || true
sleep 2
shot 25b-reminders 1
dump_ui 25b-reminders
check "reminders screen header" "REMINDERS &amp; SCHEDULED" "$OUT/25b-reminders.xml"
check "reminders screen shows message" "Hey B from Ace" "$OUT/25b-reminders.xml"
check "reminders screen cancel button" "CANCEL" "$OUT/25b-reminders.xml"
tap_text "CANCEL" exact || true
sleep 2
dump_ui 25c-reminders-empty
check "reminders cancelled empty" "Nothing scheduled" "$OUT/25c-reminders-empty.xml"
tap_text "←" exact || true
sleep 2
# ---- 9c. chat folders (1.9) ----
scroll_down; scroll_down; sleep 1
tap_text "CHAT FOLDERS" exact || true
sleep 2
dump_ui 27-folders-empty
check "folders screen header" "CHAT FOLDERS" "$OUT/27-folders-empty.xml"
check "folders empty hint" "No folders yet" "$OUT/27-folders-empty.xml"
tap_text "Folder name" exact || true
sleep 1; adb shell input text "Family" || true; sleep 1; kb_off
sleep 1
tap_reveal "Pulse B" 3 || true
sleep 1
tap_reveal "SAVE FOLDER" 3 || true
sleep 2
shot 27b-folders-saved 1
dump_ui 27b-folders-saved
check "folder saved" "Family" "$OUT/27b-folders-saved.xml"
check "folder chat count" "1 chat" "$OUT/27b-folders-saved.xml"
tap_text "←" exact || true
sleep 2
tap_text "CHATS" exact || true
sleep 2
dump_ui 27c-home-folder
check "home folder chip" "FAMILY" "$OUT/27c-home-folder.xml"
tap_text "FAMILY" any || true
sleep 2
shot 27d-folder-filter 1
dump_ui 27d-folder-filter
check "folder filter shows chat" "Pulse B" "$OUT/27d-folder-filter.xml"
tap_text "ALL" exact || true
sleep 2
# ---- 9d. quick replies (1.9) ----
tap_text "SETTINGS" exact || true
sleep 2
scroll_down; scroll_down; sleep 1
tap_text "QUICK REPLIES" exact || true
sleep 2
dump_ui 28-quick-replies
check "quick replies header" "QUICK REPLIES" "$OUT/28-quick-replies.xml"
tap_text "Quick reply text" exact || true
sleep 1; adb shell input text "On%smy%sway" || true; sleep 1; kb_off
sleep 1
tap_reveal "SAVE REPLY" 3 || true
sleep 2
shot 28b-quick-saved 1
dump_ui 28b-quick-saved
check "quick reply saved" "On my way" "$OUT/28b-quick-saved.xml"
tap_text "←" exact || true
sleep 2
tap_text "CHATS" exact || true
sleep 2
tap_text "Pulse B" exact || true
sleep 3
if tap_text "draftone" any; then
  sleep 1
  adb shell input keyevent KEYCODE_MOVE_END || true
  for _d in $(seq 1 15); do adb shell input keyevent KEYCODE_DEL || true; done
  sleep 1
  kb_off
  sleep 1
fi
tap_text "＋" exact || true
sleep 2
dump_ui 28c-attach
check "attach sheet quick reply" "Quick reply" "$OUT/28c-attach.xml"
tap_text "Quick reply" exact || true
sleep 2
dump_ui 28d-quick-sheet
check "quick reply listed" "On my way" "$OUT/28d-quick-sheet.xml"
tap_text "On my way" exact || true
sleep 2
dump_ui 28e-quick-inserted
check "quick reply inserted" "➤" "$OUT/28e-quick-inserted.xml"
tap_text "➤" exact || true
sleep 4
QR="NO"
if [ -n "$BChat" ]; then
  R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&select=body&order=created_at.desc&limit=10" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
  if echo "$R" | grep -qF "On my way"; then QR="YES"; fi
fi
if [ "$QR" = "YES" ]; then echo "quick reply message sent: YES" >> "$OUT/checks.txt"; else echo "quick reply message sent: NO" >> "$OUT/checks.txt"; fi
# ---- 9e. multi-select messages (1.9) ----
long_press_text "On my way" || true
sleep 2
dump_ui 29-msg-sheet
check "message sheet select" "Select messages" "$OUT/29-msg-sheet.xml"
tap_text "Select messages" exact || true
sleep 2
dump_ui 29b-selecting
check "select bar count one" "1 selected" "$OUT/29b-selecting.xml"
check "select bar star button" "STAR" "$OUT/29b-selecting.xml"
check "select bar delete button" "DELETE" "$OUT/29b-selecting.xml"
check "select bar copy button" "COPY" "$OUT/29b-selecting.xml"
check "select bar select all" "SELECT ALL" "$OUT/29b-selecting.xml"
tap_text "Hey B from Ace" exact || true
sleep 1
dump_ui 29c-two
check "select bar count two" "2 selected" "$OUT/29c-two.xml"
tap_text "SELECT ALL" exact || true
sleep 1
dump_ui 29c-select-all
if grep -qE 'text="([3-9]|[1-9][0-9]+) selected"' "$OUT/29c-select-all.xml" 2>/dev/null; then echo "select all picks every message: YES" >> "$OUT/checks.txt"; else echo "select all picks every message: NO" >> "$OUT/checks.txt"; fi
shot 29c-select 1
tap_text "STAR" exact || true
sleep 3
dump_ui 29d-after-star
check "select bar closed" "Pulse B" "$OUT/29d-after-star.xml"
long_press_text "On my way" || true
sleep 2
tap_text "Select messages" exact || true
sleep 2
tap_text "DELETE" exact || true
sleep 3
dump_ui 29e-after-delete
if grep -qF "On my way" "$OUT/29e-after-delete.xml" 2>/dev/null; then echo "multi delete removes message: NO" >> "$OUT/checks.txt"; else echo "multi delete removes message: YES" >> "$OUT/checks.txt"; fi
tap_text "←" exact || true
sleep 2
tap_text "SETTINGS" exact || true
sleep 2
scroll_down; scroll_down; sleep 1
tap_text "STARRED MESSAGES" exact || true
sleep 4
dump_ui 29f-starred-multi
if [ "$(grep -oF 'text="Hey B from Ace"' "$OUT/29f-starred-multi.xml" 2>/dev/null | wc -l)" -ge 2 ]; then echo "starred screen shows multi-starred: YES" >> "$OUT/checks.txt"; else echo "starred screen shows multi-starred: NO" >> "$OUT/checks.txt"; fi
tap_text "←" exact || true
sleep 2
tap_text "CHATS" exact || true
sleep 2

# ---- 10a. voice / video call (2.0) ----
tap_text "Pulse B" exact || true
sleep 3
tap_text "📞" exact || true
sleep 2
dump_ui 30-call-menu
check "call menu voice" "VOICE CALL" "$OUT/30-call-menu.xml"
check "call menu video" "VIDEO CALL" "$OUT/30-call-menu.xml"
tap_text "VOICE CALL" exact || true
sleep 2
shot 30a-call-out 1
dump_ui 30a-call-out
check "call overlay voice" "VOICE CALL" "$OUT/30a-call-out.xml"
check "call overlay calling" "Calling Pulse B..." "$OUT/30a-call-out.xml"
check "call overlay cancel" "CANCEL CALL" "$OUT/30a-call-out.xml"
tap_text "CANCEL CALL" exact || true
sleep 2
dump_ui 30b-call-ended
check "call ended back in chat" "Message" "$OUT/30b-call-ended.xml"
if grep -qF "CANCEL CALL" "$OUT/30b-call-ended.xml" 2>/dev/null; then echo "call overlay closed: NO" >> "$OUT/checks.txt"; else echo "call overlay closed: YES" >> "$OUT/checks.txt"; fi
# ---- 10c. share contact card (2.1) ----
tap_text "＋" exact || true
sleep 2
dump_ui 30g-attach
check "attach sheet share contact" "Share contact" "$OUT/30g-attach.xml"
tap_text "Share contact" exact || true
sleep 2
dump_ui 30h-share-contact
check "share contact sheet" "SHARE CONTACT" "$OUT/30h-share-contact.xml"
check "share contact lists B" "@$UB" "$OUT/30h-share-contact.xml"
tap_text "Pulse B (@$UB)" exact || true
sleep 4
dump_ui 30i-contact-card
check "contact card shown" "CONTACT CARD" "$OUT/30i-contact-card.xml"
check "contact card username" "@$UB" "$OUT/30i-contact-card.xml"
CC="NO"
if [ -n "$BChat" ]; then
  R=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$BChat&kind=eq.contact&select=body&order=created_at.desc&limit=5" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
  if echo "$R" | grep -qF "$UB"; then CC="YES"; fi
fi
if [ "$CC" = "YES" ]; then echo "contact message reached chat: YES" >> "$OUT/checks.txt"; else echo "contact message reached chat: NO" >> "$OUT/checks.txt"; fi
# ---- 10b. chat info: nickname, links, documents (2.0) ----
tap_text "⋮" exact || true
sleep 2
tap_text "Chat info" exact || true
sleep 3
dump_ui 30c-chatinfo
check "chat info header" "CONTACT INFO" "$OUT/30c-chatinfo.xml"
check "chat info nickname field" "Nickname" "$OUT/30c-chatinfo.xml"
tap_text "Nickname" exact || true
sleep 1; adb shell input text "Bestie" || true; sleep 1; kb_off
sleep 1
tap_reveal "SAVE NICKNAME" 3 || true
sleep 2
shot 30d-nickname 1
dump_ui 30d-nickname
check "nickname saved in chat info" "Bestie" "$OUT/30d-nickname.xml"
scroll_find "LINKS · 1" 30e-chatinfo-links 5 || true
check "chat info links count" "LINKS · 1" "$OUT/30e-chatinfo-links.xml"
check "chat info shows link message" "check https://pulse.app link" "$OUT/30e-chatinfo-links.xml"
check "chat info documents section" "DOCUMENTS" "$OUT/30e-chatinfo-links.xml"
tap_text "←" exact || true
sleep 2
dump_ui 30f-nickname-home
check "nickname shown on home" "Bestie" "$OUT/30f-nickname-home.xml"

tap_text "SETTINGS" exact || true
sleep 2
scroll_down; scroll_down; scroll_down; scroll_down; scroll_down; scroll_down; scroll_down; scroll_down; sleep 1
dump_ui 26-settings-bottom
check "settings restore backup button" "RESTORE BACKUP" "$OUT/26-settings-bottom.xml"
check "settings delete account button" "DELETE ACCOUNT" "$OUT/26-settings-bottom.xml"
check "settings delete account row" "Delete account removes your profile" "$OUT/26-settings-bottom.xml"
check "settings version 2.1" "PULSE v2.1" "$OUT/26-settings-bottom.xml"

# ---- API: delete account removes the login ----
UC="pulsedel${RUN}"; PC="pulsepass123"
curl -s -X POST "$URL/rest/v1/rpc/pulse_signup" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"p_username\":\"$UC\",\"p_password\":\"$PC\",\"p_display_name\":\"Del Test\"}" > /dev/null
JD=$(curl -s -X POST "$URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$UC@pulse.app\",\"password\":\"$PC\"}")
TD=$(python3 -c "import sys,json; print(json.loads(sys.argv[1]).get('access_token',''))" "$JD" 2>/dev/null)
if [ -n "$TD" ]; then
  curl -s -X POST "$URL/rest/v1/rpc/pulse_delete_account" -H "apikey: $ANON" -H "Authorization: Bearer $TD" -H "Content-Type: application/json" -d '{}' > "$OUT/delete_account.txt"
  sleep 1
  JD2=$(curl -s -X POST "$URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$UC@pulse.app\",\"password\":\"$PC\"}")
  T2=$(python3 -c "import sys,json; print(json.loads(sys.argv[1]).get('access_token',''))" "$JD2" 2>/dev/null)
  if [ -z "$T2" ]; then echo "delete account removes login: YES" >> "$OUT/checks.txt"; else echo "delete account removes login: NO" >> "$OUT/checks.txt"; fi
else
  echo "delete account removes login: NO (could not sign up test account)" >> "$OUT/checks.txt"
fi

# ---- logs ----
adb logcat -d | grep -i "FATAL EXCEPTION" > "$OUT/crash.txt" || true
adb logcat -d > "$OUT/logcat.txt" || true
if grep -qF "reminder fired" "$OUT/logcat.txt" 2>/dev/null; then echo "reminder fired after 1 minute: YES" >> "$OUT/checks.txt"; else echo "reminder fired after 1 minute: NO" >> "$OUT/checks.txt"; fi
PID=$(adb shell pidof "$PKG" | tr -d '\r' || true)
echo "pid: $PID" > "$OUT/pid.txt"
if [ -n "$PID" ]; then echo "app alive at end: YES" >> "$OUT/checks.txt"; else echo "app alive at end: NO" >> "$OUT/checks.txt"; fi
if [ -s "$OUT/crash.txt" ]; then echo "crash: YES" >> "$OUT/checks.txt"; else echo "crash: NO" >> "$OUT/checks.txt"; fi
echo "--- checks ---"; cat "$OUT/checks.txt" || true
echo "--- taps ---"; cat "$OUT/taps.txt" || true
if [ -s "$OUT/crash.txt" ]; then exit 1; fi
exit 0
