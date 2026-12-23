#!/usr/bin/env bash
set -uo pipefail
URL="https://wwomsattpwhyddvweutj.supabase.co"
ANON="eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Ind3b21zYXR0cHdoeWRkdndldXRqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTcyNzMzNTQsImV4cCI6MjExMjg0OTM1NH0.mueDye9X5kfTfr4zJKzukoFoJgzoJZ2NBXBa6E8AATQ"
RUN=$(date +%s | tail -c 6)
UA="pulse${RUN}a"; UB="pulse${RUN}b"; UC="pulse${RUN}c"; PW="testpass123"
OUT=api-results.txt; : > $OUT
fail=0
pass(){ echo "PASS: $1" | tee -a $OUT; }
failed(){ echo "FAIL: $1" | tee -a $OUT; fail=1; }

signup(){ curl -s -X POST "$URL/rest/v1/rpc/pulse_signup" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"p_username\":\"$1\",\"p_password\":\"$2\",\"p_display_name\":\"$3\"}"; }
login(){ curl -s -X POST "$URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$1@pulse.app\",\"password\":\"$2\"}"; }
getjson(){ python3 -c "import sys,json; d=json.load(sys.stdin); ks='$1'.split('.'); v=d
for k in ks:
  v = v[int(k)] if isinstance(v,list) else v.get(k)
print('' if v is None else v)"; }

for u in $UA $UB $UC; do signup $u $PW "Test $u" > /dev/null; done
JA=$(login $UA $PW); JB=$(login $UB $PW); JC=$(login $UC $PW)
TA=$(echo "$JA" | getjson access_token); IA=$(echo "$JA" | getjson user.id)
TB=$(echo "$JB" | getjson access_token); IB=$(echo "$JB" | getjson user.id)
TC=$(echo "$JC" | getjson access_token); IC=$(echo "$JC" | getjson user.id)
[ -n "$TA" ] && [ -n "$IA" ] && pass "login A (password grant) token ok" || failed "login A (got: $JA)"
[ -n "$TB" ] && [ -n "$IB" ] && pass "login B token ok" || failed "login B (got: $JB)"

H_A=(-H "apikey: $ANON" -H "Authorization: Bearer $TA" -H "Content-Type: application/json")
H_B=(-H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: application/json")
H_C=(-H "apikey: $ANON" -H "Authorization: Bearer $TC" -H "Content-Type: application/json")

R=$(curl -s -X PATCH "$URL/rest/v1/pulse_profiles?id=eq.$IA" "${H_A[@]}" -d '{"display_name":"Tester A","bio":"hi"}')
NAME=$(curl -s "$URL/rest/v1/pulse_profiles?id=eq.$IA&select=display_name" "${H_A[@]}" | getjson 0.display_name)
[ "$NAME" = "Tester A" ] && pass "profile update" || failed "profile update ($NAME)"

SR=$(curl -s -X POST "$URL/rest/v1/rpc/pulse_search_users" "${H_A[@]}" -d "{\"q\":\"$UB\"}")
FOUND=$(echo "$SR" | getjson 0.username)
[ "$FOUND" = "$UB" ] && pass "find user by username" || failed "find user ($SR)"

CHAT=$(curl -s -X POST "$URL/rest/v1/rpc/pulse_start_dm" "${H_A[@]}" -d "{\"p_other\":\"$IB\"}" | tr -d '"')
[ ${#CHAT} -eq 36 ] && pass "start DM chat" || failed "start DM ($CHAT)"

echo "$CHAT" > api-chat-id.txt
AID=$(curl -s -X POST "$URL/rest/v1/pulse_messages" "${H_A[@]}" -H "Prefer: return=representation" -d "{\"chat_id\":\"$CHAT\",\"sender_id\":\"$IA\",\"kind\":\"text\",\"body\":\"hello from A\"}" | getjson 0.id)
[ ${#AID} -eq 36 ] && pass "A sends message" || failed "A send ($AID)"

BM=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$CHAT&select=body" "${H_B[@]}" | getjson 0.body)
[ "$BM" = "hello from A" ] && pass "B reads A message (cross-account)" || failed "B read ($BM)"

CM=$(curl -s "$URL/rest/v1/pulse_messages?chat_id=eq.$CHAT&select=body" "${H_C[@]}")
[ "$CM" = "[]" ] && pass "C (outsider) sees no messages (RLS)" || failed "outsider read ($CM)"

CCODE=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL/rest/v1/pulse_messages" "${H_C[@]}" -d "{\"chat_id\":\"$CHAT\",\"sender_id\":\"$IC\",\"kind\":\"text\",\"body\":\"intruder\"}")
[ "$CCODE" = "403" ] || [ "$CCODE" = "401" ] || [ "$CCODE" = "400" ] && pass "outsider cannot post (HTTP $CCODE)" || failed "outsider post HTTP $CCODE"

UP=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL/storage/v1/object/pulse-media/chats/$CHAT/pic.txt" -H "apikey: $ANON" -H "Authorization: Bearer $TA" -H "Content-Type: text/plain" --data-binary 'hello-media')
[ "$UP" = "200" ] && pass "A uploads chat media" || failed "upload HTTP $UP"
D1=$(curl -s "$URL/storage/v1/object/authenticated/pulse-media/chats/$CHAT/pic.txt" -H "apikey: $ANON" -H "Authorization: Bearer $TB")
[ "$D1" = "hello-media" ] && pass "B downloads chat media" || failed "B download ($D1)"
DC=$(curl -s -o /dev/null -w '%{http_code}' "$URL/storage/v1/object/authenticated/pulse-media/chats/$CHAT/pic.txt" -H "apikey: $ANON" -H "Authorization: Bearer $TC")
[ "$DC" != "200" ] && pass "C blocked from chat media (HTTP $DC)" || failed "C downloaded media"
BADUP=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$URL/storage/v1/object/pulse-media/avatars/$IA/x.txt" -H "apikey: $ANON" -H "Authorization: Bearer $TB" -H "Content-Type: text/plain" --data-binary 'x')
[ "$BADUP" != "200" ] && pass "B cannot write A avatar folder (HTTP $BADUP)" || failed "B wrote into A avatar folder"

curl -s -X POST "$URL/rest/v1/rpc/pulse_mark_read" "${H_B[@]}" -d "{\"p_chat\":\"$CHAT\"}" > /dev/null
RC=$(curl -s -X POST "$URL/rest/v1/rpc/pulse_chat_members_view" "${H_A[@]}" -d "{\"p_chats\":[\"$CHAT\"]}" | python3 -c "import sys,json; rows=json.load(sys.stdin); print(sum(1 for r in rows if r['member']['id']=='$IB' and r['member'].get('last_receipt_at')))")
[ "$RC" -ge 1 ] && pass "read receipt visible to A" || failed "read receipt ($RC)"

BID=$(curl -s -X POST "$URL/rest/v1/pulse_messages" "${H_B[@]}" -H "Prefer: return=representation" -d "{\"chat_id\":\"$CHAT\",\"sender_id\":\"$IB\",\"kind\":\"text\",\"body\":\"reply from B\"}" | getjson 0.id)
UN=$(curl -s -X POST "$URL/rest/v1/rpc/pulse_unread" "${H_A[@]}" -d "{\"p_chats\":[\"$CHAT\"]}" | getjson 0.unread)
[ "$UN" = "1" ] && pass "A unread count = 1" || failed "unread ($UN)"

SUPA_URL="$URL" SUPA_ANON="$ANON" TA="$TA" TB="$TB" CHAT="$CHAT" UB="$UB" IB="$IB" python3 .github/realtime-test.py > rt.txt 2>&1; RTRC=$?
cat rt.txt | tee -a $OUT
[ $RTRC -eq 0 ] && pass "realtime delivers B message to A live" || failed "realtime test"

echo "---- summary ----" | tee -a $OUT
if [ $fail -eq 0 ]; then echo "ALL API TESTS PASSED" | tee -a $OUT; else echo "SOME API TESTS FAILED" | tee -a $OUT; fi
exit $fail
