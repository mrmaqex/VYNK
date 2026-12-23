#!/usr/bin/env bash
# VYNK backend smoke test
# Runs REST / RPC / Storage / RLS checks against a deployed Supabase project.
#
# Mode 1 (fresh users, recommended for CI):
#   SUPABASE_URL=... SUPABASE_ANON_KEY=... SUPABASE_SERVICE_ROLE_KEY=... bash scripts/backend-smoke-test.sh
#   The service role key is only used to create three confirmed test users through the admin API.
#
# Mode 2 (no service key, uses the three seeded demo accounts):
#   SUPABASE_URL=... SUPABASE_ANON_KEY=... SMOKE_USE_DEMO_USERS=1 bash scripts/backend-smoke-test.sh
set -u

: "${SUPABASE_URL:?SUPABASE_URL is required}"
: "${SUPABASE_ANON_KEY:?SUPABASE_ANON_KEY is required}"

SUPA_URL="${SUPABASE_URL%/}"
ANON="$SUPABASE_ANON_KEY"
SERVICE="${SUPABASE_SERVICE_ROLE_KEY:-}"
DEMO_MODE="${SMOKE_USE_DEMO_USERS:-0}"
RUN_ID="$(date +%s)"
PASS=0
FAIL=0

PY="python3"

req() { # method url token data [prefer] -> prints "body\nstatus"
  local method="$1" url="$2" token="$3" data="${4:-}" prefer="${5:-}"
  local args=(-s -X "$method" "$url" -H "apikey: $ANON" -H "Content-Type: application/json" -w $'\n%{http_code}')
  if [ -n "$token" ]; then args+=(-H "Authorization: Bearer $token"); fi
  if [ -n "$prefer" ]; then args+=(-H "Prefer: $prefer"); fi
  if [ "$method" = "POST" ] && [ "$url" = "$SUPA_URL/rest/v1/messages" ]; then args+=(-H "Prefer: return=representation"); fi
  if [ -n "$data" ]; then args+=(-d "$data"); fi
  curl "${args[@]}"
}
bodyof() { printf '%s\n' "$1" | sed '$d'; }
codeof() { printf '%s\n' "$1" | tail -n1; }

check() { # name expected actual
  if [ "$2" = "$3" ]; then PASS=$((PASS+1)); echo "  PASS  $1"; else FAIL=$((FAIL+1)); echo "  FAIL  $1 (expected [$2], got [$3])"; fi
}

jqpy() { $PY -c "import sys,json;d=json.load(sys.stdin);print(eval(sys.argv[1]))" "$1" 2>/dev/null; }

# ---------------------------------------------------------------------------
# Users through the Admin API (confirmed, no email delivery needed)
# ---------------------------------------------------------------------------
login() {
  local email="$1"
  curl -s -X POST "$SUPA_URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" \
    -d "{\"email\":\"$email\",\"password\":\"VynkTest#2026\"}" | jqpy "d['access_token']"
}
login_pw() { # email password
  local email="$1" password="$2"
  curl -s -X POST "$SUPA_URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" \
    -d "{\"email\":\"$email\",\"password\":\"$password\"}" | jqpy "d['access_token']"
}
whoami() { # token -> "id username"
  curl -s -X POST "$SUPA_URL/rest/v1/rpc/vynk_sync" -H "apikey: $ANON" -H "Authorization: Bearer $1" -H "Content-Type: application/json" -d '{"p_since":"1970-01-01T00:00:00Z"}' \
    | $PY -c "import sys,json;d=json.load(sys.stdin)['profile'];print(d['id'],d['username'])"
}

echo "== Preparing test users (run $RUN_ID) =="
if [ -n "$SERVICE" ] && [ "$DEMO_MODE" != "1" ]; then
  create_user() {
    local name="$1"
    curl -s -X POST "$SUPA_URL/auth/v1/admin/users" \
      -H "apikey: $SERVICE" -H "Authorization: Bearer $SERVICE" -H "Content-Type: application/json" \
      -d "{\"email\":\"${name}.${RUN_ID}@vynkapp.dev\",\"password\":\"VynkTest#2026\",\"email_confirm\":true,\"user_metadata\":{\"username\":\"${name}_${RUN_ID}\",\"display_name\":\"${name^} Test\"}}"
  }
  ALICE_JSON="$(create_user alice)"; BOB_JSON="$(create_user bob)"; CAROL_JSON="$(create_user carol)"
  ALICE_EMAIL="alice.${RUN_ID}@vynkapp.dev"; BOB_EMAIL="bob.${RUN_ID}@vynkapp.dev"; CAROL_EMAIL="carol.${RUN_ID}@vynkapp.dev"
  ALICE_TOKEN="$(login "$ALICE_EMAIL")"; BOB_TOKEN="$(login "$BOB_EMAIL")"; CAROL_TOKEN="$(login "$CAROL_EMAIL")"
  if [ -z "$ALICE_TOKEN" ] || [ "$ALICE_TOKEN" = "None" ]; then echo "User creation via admin API failed: $ALICE_JSON"; exit 1; fi
  read -r ALICE_ID ALICE_USER <<< "$(whoami "$ALICE_TOKEN")"
  read -r BOB_ID BOB_USER <<< "$(whoami "$BOB_TOKEN")"
  read -r CAROL_ID CAROL_USER <<< "$(whoami "$CAROL_TOKEN")"
else
  ALICE_EMAIL="alice.vynk@vynkapp.dev"; BOB_EMAIL="bob.vynk@vynkapp.dev"; CAROL_EMAIL="carol.vynk@vynkapp.dev"
  ALICE_TOKEN="$(login "$ALICE_EMAIL")"; BOB_TOKEN="$(login "$BOB_EMAIL")"; CAROL_TOKEN="$(login "$CAROL_EMAIL")"
  if [ -z "$ALICE_TOKEN" ] || [ "$ALICE_TOKEN" = "None" ]; then echo "Demo login failed. Seed the three demo users first (see docs/SUPABASE_SETUP.md)."; exit 1; fi
  read -r ALICE_ID ALICE_USER <<< "$(whoami "$ALICE_TOKEN")"
  read -r BOB_ID BOB_USER <<< "$(whoami "$BOB_TOKEN")"
  read -r CAROL_ID CAROL_USER <<< "$(whoami "$CAROL_TOKEN")"
fi
echo "  alice=$ALICE_ID bob=$BOB_ID carol=$CAROL_ID"
if [ -z "$ALICE_ID" ] || [ -z "$BOB_ID" ] || [ -z "$CAROL_ID" ]; then echo "Could not resolve test user ids"; exit 1; fi

# Clean per-run state so the script can be repeated on the same demo accounts
for pair in "alice:$ALICE_TOKEN:$ALICE_ID" "bob:$BOB_TOKEN:$BOB_ID" "carol:$CAROL_TOKEN:$CAROL_ID"; do
  IFS=: read -r n tok uid <<< "$pair"
  curl -s -o /dev/null -X DELETE "$SUPA_URL/rest/v1/contacts?owner_id=eq.$uid" -H "apikey: $ANON" -H "Authorization: Bearer $tok"
  curl -s -o /dev/null -X DELETE "$SUPA_URL/rest/v1/blocks?blocker_id=eq.$uid" -H "apikey: $ANON" -H "Authorization: Bearer $tok"
  curl -s -o /dev/null -X DELETE "$SUPA_URL/rest/v1/typing_status?user_id=eq.$uid" -H "apikey: $ANON" -H "Authorization: Bearer $tok"
done
curl -s -o /dev/null -X PATCH "$SUPA_URL/rest/v1/profiles?id=eq.$ALICE_ID" -H "apikey: $ANON" -H "Authorization: Bearer $ALICE_TOKEN" -H "Content-Type: application/json" -d '{"bio":"","privacy_last_seen":"contacts","privacy_online":"contacts","privacy_profile":"everyone"}'
echo "  logins ok"

rpc() { # token fn data
  req POST "$SUPA_URL/rest/v1/rpc/$2" "$1" "$3"
}

echo "== Username availability =="
OUT="$(req POST "$SUPA_URL/rest/v1/rpc/check_username_available" "" "{\"p_username\":\"$ALICE_USER\"}")"
check "taken username is unavailable" "false" "$(echo "$OUT" | head -n1)"
OUT="$(req POST "$SUPA_URL/rest/v1/rpc/check_username_available" "" "{\"p_username\":\"free_name_${RUN_ID}\"}")"
check "free username is available" "true" "$(echo "$OUT" | head -n1)"

echo "== Presence and profile =="
OUT="$(rpc "$ALICE_TOKEN" heartbeat '{"p_online":true}')"; check "heartbeat online 204" "204" "$(codeof "$OUT")"
OUT="$(req PATCH "$SUPA_URL/rest/v1/profiles?id=eq.$ALICE_ID" "$ALICE_TOKEN" '{"bio":"Old phone enthusiast","privacy_last_seen":"contacts","privacy_online":"contacts"}')"
check "profile update 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" get_public_profile "{\"p_user\":\"$ALICE_ID\"}")"
check "non-contact cannot see last_seen (contacts privacy)" "None" "$(bodyof "$OUT" | jqpy "d['last_seen_at']")"
check "non-contact gets is_online hidden" "None" "$(bodyof "$OUT" | jqpy "d['is_online']")"
check "bio visible with everyone privacy" "Old phone enthusiast" "$(bodyof "$OUT" | jqpy "d['bio']")"
OUT="$(req PATCH "$SUPA_URL/rest/v1/profiles?id=eq.$ALICE_ID" "$ALICE_TOKEN" '{"username":"hacked_name","is_moderator":true}')"
check "guard blocks username/moderator change" "204" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/profiles?id=eq.$ALICE_ID&select=username,is_moderator" "$ALICE_TOKEN")"
check "username unchanged after guarded patch" "$ALICE_USER" "$(bodyof "$OUT" | jqpy "d[0]['username']")"
check "moderator unchanged after guarded patch" "False" "$(bodyof "$OUT" | jqpy "d[0]['is_moderator']")"
OUT="$(req GET "$SUPA_URL/rest/v1/profiles?select=id" "$BOB_TOKEN")"
check "other users can only select their own profile row" "True" "$(bodyof "$OUT" | jqpy "len(d)==1 and d[0]['id']=='$BOB_ID'")"

echo "== Contacts and discovery =="
OUT="$(req POST "$SUPA_URL/rest/v1/contacts" "$ALICE_TOKEN" "[{\"owner_id\":\"$ALICE_ID\",\"contact_id\":\"$BOB_ID\",\"favorite\":true}]")"
check "alice adds bob contact 201" "201" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" search_users "{\"p_query\":\"$ALICE_USER\"}")"
check "search finds alice by username" "$ALICE_USER" "$(bodyof "$OUT" | jqpy "d[0]['username']")"
check "search does not expose email" "False" "$(bodyof "$OUT" | jqpy "'email' in d[0]")"
OUT="$(rpc "$BOB_TOKEN" get_public_profile "{\"p_user\":\"$ALICE_ID\"}")"
check "contact sees last_seen" "True" "$(bodyof "$OUT" | jqpy "d['last_seen_at'] is not None")"
OUT="$(rpc "$ALICE_TOKEN" get_public_profile "{\"p_user\":\"$ALICE_ID\"}")"
check "own profile is_self" "True" "$(bodyof "$OUT" | jqpy "d['is_self']")"

echo "== Direct conversation, messages, receipts =="
OUT="$(rpc "$ALICE_TOKEN" get_or_create_direct_conversation "{\"p_other\":\"$BOB_ID\"}")"
CONV="$(bodyof "$OUT" | tr -d '"')"
check "direct conversation id returned" "36" "${#CONV}"
OUT="$(rpc "$ALICE_TOKEN" get_or_create_direct_conversation "{\"p_other\":\"$BOB_ID\"}")"
check "direct conversation is reused" "$CONV" "$(bodyof "$OUT" | tr -d '"')"
CLIENT_ID="smoke-$RUN_ID-1"
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$ALICE_TOKEN" "[{\"conversation_id\":\"$CONV\",\"sender_id\":\"$ALICE_ID\",\"client_uuid\":\"$CLIENT_ID\",\"kind\":\"text\",\"body\":\"Hello from VYNK\"}]")"
MSG_ID="$(bodyof "$OUT" | jqpy "d[0]['id']")"
check "alice sends text message" "36" "${#MSG_ID}"
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$ALICE_TOKEN" "[{\"conversation_id\":\"$CONV\",\"sender_id\":\"$ALICE_ID\",\"client_uuid\":\"$CLIENT_ID\",\"kind\":\"text\",\"body\":\"Hello from VYNK\"}]")"
check "duplicate client_uuid rejected (409)" "409" "$(codeof "$OUT")"
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$ALICE_TOKEN" "[{\"conversation_id\":\"$CONV\",\"sender_id\":\"$BOB_ID\",\"client_uuid\":\"spoof-$RUN_ID\",\"kind\":\"text\",\"body\":\"spoofed\"}]")"
check "cannot send as another user (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" vynk_sync '{"p_since":"1970-01-01T00:00:00Z"}')"
BODY="$(bodyof "$OUT")"
check "bob initial sync has conversation" "True" "$(echo "$BODY" | jqpy "any(c['id']=='$CONV' for c in d['conversations'])")"
check "bob initial sync has message" "True" "$(echo "$BODY" | jqpy "any(m['client_uuid']=='smoke-$RUN_ID-1' and m['body']=='Hello from VYNK' for m in d['messages'])")"
check "bob unread_count = 1" "1" "$(echo "$BODY" | jqpy "[c for c in d['conversations'] if c['id']=='$CONV'][0]['unread_count']")"
check "initial conversation has peer_id" "$ALICE_ID" "$(echo "$BODY" | jqpy "[c for c in d['conversations'] if c['id']=='$CONV'][0]['peer_id']")"
OUT="$(rpc "$ALICE_TOKEN" vynk_sync '{"p_since":"2000-01-01T00:00:00Z"}')"
check "alice sync contains bob as contact" "True" "$(bodyof "$OUT" | jqpy "any(c['contact_id']=='$BOB_ID' for c in d['contacts'])")"
SERVER_TIME="$(echo "$BODY" | jqpy "d['server_time']")"
OUT="$(rpc "$BOB_TOKEN" ack_conversation "{\"p_conversation\":\"$CONV\",\"p_read\":true}")"
check "bob acks conversation 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" vynk_sync "{\"p_since\":\"2000-01-01T00:00:00Z\"}")"
BODY="$(bodyof "$OUT")"
check "alice sync sees read receipt" "True" "$(echo "$BODY" | jqpy "any(r['read_at'] is not None and r['message_id']=='$MSG_ID' for r in d['receipts'])")"
OUT="$(rpc "$CAROL_TOKEN" vynk_sync '{"p_since":"1970-01-01T00:00:00Z"}')"
check "carol cannot see the conversation" "False" "$(bodyof "$OUT" | jqpy "any(c['id']=='$CONV' for c in d['conversations'])")"
OUT="$(rpc "$CAROL_TOKEN" ack_conversation "{\"p_conversation\":\"$CONV\"}")"
check "non-member ack rejected (403)" "403" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/messages?conversation_id=eq.$CONV&select=id" "$CAROL_TOKEN")"
check "non-member cannot read messages" "[]" "$(echo "$OUT" | head -n1)"

# reply + edit + delete
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$BOB_TOKEN" "[{\"conversation_id\":\"$CONV\",\"sender_id\":\"$BOB_ID\",\"client_uuid\":\"smoke-$RUN_ID-2\",\"kind\":\"text\",\"body\":\"Reply text\",\"reply_to_id\":\"$MSG_ID\"}]")"
REPLY_ID="$(bodyof "$OUT" | jqpy "d[0]['id']")"
check "bob replies to alice" "36" "${#REPLY_ID}"
OUT="$(req PATCH "$SUPA_URL/rest/v1/messages?id=eq.$MSG_ID" "$ALICE_TOKEN" '{"body":"Edited text"}')"
check "alice edits own message 204" "204" "$(codeof "$OUT")"
OUT="$(req PATCH "$SUPA_URL/rest/v1/messages?id=eq.$MSG_ID" "$BOB_TOKEN" '{"body":"Bob edit attempt"}')"
check "bob cannot edit alice message (0 rows)" "204" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/messages?id=eq.$MSG_ID&select=body,edited_at,conversation_id" "$ALICE_TOKEN")"
check "edited body stored with edited_at" "Edited text" "$(bodyof "$OUT" | jqpy "d[0]['body']")"
check "edited_at is set" "True" "$(bodyof "$OUT" | jqpy "d[0]['edited_at'] is not None")"
OUT="$(req PATCH "$SUPA_URL/rest/v1/messages?id=eq.$MSG_ID" "$BOB_TOKEN" '{"body":"Bob edit attempt 2"}')"
OUT="$(req GET "$SUPA_URL/rest/v1/messages?id=eq.$MSG_ID&select=body" "$ALICE_TOKEN")"
check "bob edit left body unchanged" "Edited text" "$(bodyof "$OUT" | jqpy "d[0]['body']")"

echo "== Typing indicator =="
OUT="$(req POST "$SUPA_URL/rest/v1/typing_status" "$BOB_TOKEN" "[{\"conversation_id\":\"$CONV\",\"user_id\":\"$BOB_ID\"}]")"
check "bob upsert typing 201" "201" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" vynk_sync '{"p_since":"2000-01-01T00:00:00Z"}')"
check "alice sees bob typing" "True" "$(bodyof "$OUT" | jqpy "any(t['user_id']=='$BOB_ID' for t in d['typing'])")"

echo "== Groups and admin enforcement =="
OUT="$(rpc "$ALICE_TOKEN" create_group "{\"p_name\":\"Retro Phones\",\"p_member_ids\":[\"$BOB_ID\"]}")"
GROUP="$(bodyof "$OUT" | tr -d '"')"
check "group created" "36" "${#GROUP}"
OUT="$(rpc "$BOB_TOKEN" add_group_member "{\"p_conversation\":\"$GROUP\",\"p_user\":\"$CAROL_ID\"}")"
check "non-admin add member rejected (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" update_group_info "{\"p_conversation\":\"$GROUP\",\"p_name\":\"Hijacked\"}")"
check "non-admin group update rejected (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" add_group_member "{\"p_conversation\":\"$GROUP\",\"p_user\":\"$CAROL_ID\"}")"
check "admin adds carol 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" set_group_admin "{\"p_conversation\":\"$GROUP\",\"p_user\":\"$BOB_ID\",\"p_is_admin\":true}")"
check "creator promotes bob 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" get_conversation_members "{\"p_conversation\":\"$GROUP\"}")"
check "group has 3 members" "3" "$(bodyof "$OUT" | jqpy "len(d)")"
check "bob is admin" "admin" "$(bodyof "$OUT" | jqpy "[x for x in d if x['user_id']=='$BOB_ID'][0]['role']")"
OUT="$(rpc "$BOB_TOKEN" update_group_info "{\"p_conversation\":\"$GROUP\",\"p_name\":\"Retro Phones Club\"}")"
check "second admin can update group info 204" "204" "$(codeof "$OUT")"
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$CAROL_TOKEN" "[{\"conversation_id\":\"$GROUP\",\"sender_id\":\"$CAROL_ID\",\"client_uuid\":\"smoke-$RUN_ID-3\",\"kind\":\"text\",\"body\":\"Group hello\"}]")"
check "group member sends message 201" "201" "$(codeof "$OUT")"
OUT="$(rpc "$CAROL_TOKEN" leave_group "{\"p_conversation\":\"$GROUP\"}")"
check "carol leaves group 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$CAROL_TOKEN" get_conversation_members "{\"p_conversation\":\"$GROUP\"}")"
check "former member cannot read group members (403)" "403" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/messages?conversation_id=eq.$GROUP&select=id" "$CAROL_TOKEN")"
check "former member cannot read group messages" "[]" "$(echo "$OUT" | head -n1)"

echo "== Pin / mute / archive / unread flags =="
OUT="$(req PATCH "$SUPA_URL/rest/v1/conversation_members?conversation_id=eq.$CONV&user_id=eq.$ALICE_ID" "$ALICE_TOKEN" '{"pinned":true,"muted":true,"archived":true,"marked_unread":true}')"
check "member flags update 204" "204" "$(codeof "$OUT")"
OUT="$(req PATCH "$SUPA_URL/rest/v1/conversation_members?conversation_id=eq.$CONV&user_id=eq.$ALICE_ID" "$ALICE_TOKEN" '{"role":"admin","last_read_at":"2000-01-01T00:00:00Z"}')"
OUT="$(req GET "$SUPA_URL/rest/v1/conversation_members?conversation_id=eq.$CONV&user_id=eq.$ALICE_ID&select=pinned,role,last_read_at" "$ALICE_TOKEN")"
check "flags stored (pinned)" "True" "$(bodyof "$OUT" | jqpy "d[0]['pinned']")"
check "guard blocks role escalation" "member" "$(bodyof "$OUT" | jqpy "d[0]['role']")"
check "guard blocks last_read_at tampering" "True" "$(bodyof "$OUT" | jqpy "d[0]['last_read_at'] != '2000-01-01T00:00:00+00:00'")"

echo "== Status and privacy =="
OUT="$(rpc "$ALICE_TOKEN" create_status '{"p_kind":"text","p_body":"Testing on Froyo","p_privacy":"contacts","p_background":"#176BFF"}')"
STATUS_ID="$(bodyof "$OUT" | jqpy "d['id']")"
check "status created" "36" "${#STATUS_ID}"
check "status expires in 24h" "24" "$(bodyof "$OUT" | jqpy "round((__import__('datetime').datetime.fromisoformat(d['expires_at'].replace('Z','+00:00')) - __import__('datetime').datetime.fromisoformat(d['created_at'].replace('Z','+00:00'))).total_seconds()/3600)")"
OUT="$(req GET "$SUPA_URL/rest/v1/statuses?id=eq.$STATUS_ID&select=id" "$BOB_TOKEN")"
check "contact bob sees contacts status" "1" "$(bodyof "$OUT" | jqpy "len(d)")"
OUT="$(req GET "$SUPA_URL/rest/v1/statuses?id=eq.$STATUS_ID&select=id" "$CAROL_TOKEN")"
check "non-contact carol cannot see contacts status" "0" "$(bodyof "$OUT" | jqpy "len(d)")"
OUT="$(rpc "$CAROL_TOKEN" view_status "{\"p_status\":\"$STATUS_ID\"}")"
check "carol cannot view hidden status (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" view_status "{\"p_status\":\"$STATUS_ID\"}")"
check "bob records status view 204" "204" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/status_views?status_id=eq.$STATUS_ID&select=viewer_id" "$ALICE_TOKEN")"
check "owner sees viewer list" "$BOB_ID" "$(bodyof "$OUT" | jqpy "d[0]['viewer_id']")"
OUT="$(rpc "$ALICE_TOKEN" create_status "{\"p_kind\":\"text\",\"p_body\":\"Selected only\",\"p_privacy\":\"selected\",\"p_audience\":[\"$CAROL_ID\"]}")"
check "selected audience must be contacts (400)" "400" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" create_status "{\"p_kind\":\"text\",\"p_body\":\"Selected only\",\"p_privacy\":\"selected\",\"p_audience\":[\"$BOB_ID\"]}")"
STATUS_SEL="$(bodyof "$OUT" | jqpy "d['id']")"
OUT="$(req GET "$SUPA_URL/rest/v1/statuses?id=eq.$STATUS_SEL&select=id" "$BOB_TOKEN")"
check "selected contact sees status" "1" "$(bodyof "$OUT" | jqpy "len(d)")"
OUT="$(req GET "$SUPA_URL/rest/v1/statuses?id=eq.$STATUS_SEL&select=id" "$CAROL_TOKEN")"
check "unselected user cannot see status" "0" "$(bodyof "$OUT" | jqpy "len(d)")"
OUT="$(req DELETE "$SUPA_URL/rest/v1/statuses?id=eq.$STATUS_SEL" "$ALICE_TOKEN")"
check "owner deletes own status 204" "204" "$(codeof "$OUT")"

echo "== Blocking and reports =="
OUT="$(rpc "$CAROL_TOKEN" get_or_create_direct_conversation "{\"p_other\":\"$ALICE_ID\"}")"
CAROL_CONV="$(bodyof "$OUT" | tr -d '"')"
OUT="$(req POST "$SUPA_URL/rest/v1/blocks" "$ALICE_TOKEN" "[{\"blocker_id\":\"$ALICE_ID\",\"blocked_id\":\"$CAROL_ID\"}]")"
check "alice blocks carol 201" "201" "$(codeof "$OUT")"
OUT="$(rpc "$CAROL_TOKEN" get_or_create_direct_conversation "{\"p_other\":\"$ALICE_ID\"}")"
check "blocked user cannot open direct chat (403)" "403" "$(codeof "$OUT")"
OUT="$(req POST "$SUPA_URL/rest/v1/messages" "$CAROL_TOKEN" "[{\"conversation_id\":\"$CAROL_CONV\",\"sender_id\":\"$CAROL_ID\",\"client_uuid\":\"smoke-$RUN_ID-4\",\"kind\":\"text\",\"body\":\"Blocked message\"}]")"
check "blocked user cannot send message (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$CAROL_TOKEN" search_users "{\"p_query\":\"$ALICE_USER\"}")"
check "blocked user cannot find alice" "0" "$(bodyof "$OUT" | jqpy "len(d)")"
OUT="$(rpc "$ALICE_TOKEN" list_blocked_users '{}')"
check "alice lists blocked users" "$CAROL_ID" "$(bodyof "$OUT" | jqpy "d[0]['user_id']")"
OUT="$(rpc "$CAROL_TOKEN" start_call "{\"p_callee\":\"$ALICE_ID\",\"p_kind\":\"voice\"}")"
check "blocked user cannot call (403)" "403" "$(codeof "$OUT")"
OUT="$(req DELETE "$SUPA_URL/rest/v1/blocks?blocker_id=eq.$ALICE_ID&blocked_id=eq.$CAROL_ID" "$ALICE_TOKEN")"
check "alice unblocks carol 204" "204" "$(codeof "$OUT")"
OUT="$(req POST "$SUPA_URL/rest/v1/reports" "$CAROL_TOKEN" "[{\"reporter_id\":\"$CAROL_ID\",\"reported_user_id\":\"$ALICE_ID\",\"category\":\"spam\",\"details\":\"Test report\"}]")"
check "report created 201" "201" "$(codeof "$OUT")"
OUT="$(req POST "$SUPA_URL/rest/v1/reports" "$CAROL_TOKEN" "[{\"reporter_id\":\"$CAROL_ID\",\"reported_user_id\":\"$ALICE_ID\",\"category\":\"spam\",\"details\":\"Forged\",\"status\":\"resolved\"}]")"
check "reporter cannot self-resolve report (403)" "403" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/reports?select=id,status" "$ALICE_TOKEN")"
check "other user cannot read reports" "[]" "$(echo "$OUT" | head -n1)"

echo "== Calls signaling =="
OUT="$(rpc "$ALICE_TOKEN" start_call "{\"p_callee\":\"$BOB_ID\",\"p_kind\":\"video\",\"p_relay\":{\"room\":\"smoke-room\",\"token\":\"abc\"}}")"
CALL_ID="$(bodyof "$OUT" | jqpy "d['id']")"
check "call started ringing" "ringing" "$(bodyof "$OUT" | jqpy "d['status']")"
OUT="$(rpc "$BOB_TOKEN" start_call "{\"p_callee\":\"$CAROL_ID\",\"p_kind\":\"voice\"}")"
check "busy caller gets 400 (you_are_busy)" "400" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" vynk_sync "{\"p_since\":\"$SERVER_TIME\"}")"
check "bob sync sees ringing call" "True" "$(bodyof "$OUT" | jqpy "any(c['id']=='$CALL_ID' and c['status']=='ringing' for c in d['calls'])")"
OUT="$(rpc "$CAROL_TOKEN" respond_call "{\"p_call\":\"$CALL_ID\",\"p_accept\":true}")"
check "non-callee cannot answer (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" respond_call "{\"p_call\":\"$CALL_ID\",\"p_accept\":true,\"p_relay\":{\"room\":\"smoke-room\",\"callee\":\"ready\"}}")"
check "callee accepts call" "accepted" "$(bodyof "$OUT" | jqpy "d['status']")"
check "callee relay merged" "ready" "$(bodyof "$OUT" | jqpy "d['relay']['callee']")"
OUT="$(rpc "$ALICE_TOKEN" post_call_signal "{\"p_call\":\"$CALL_ID\",\"p_kind\":\"renegotiate\",\"p_payload\":{\"bitrate\":\"pcmu\"}}")"
check "call signal posted" "True" "$(bodyof "$OUT" | jqpy "int(d) > 0")"
SIG_TIME="$(date -u +%Y-%m-%dT%H:%M:%S.000Z)"
OUT="$(rpc "$BOB_TOKEN" post_call_signal "{\"p_call\":\"$CALL_ID\",\"p_kind\":\"stats\",\"p_payload\":{\"rtt\":120}}")"
check "second call signal posted" "True" "$(bodyof "$OUT" | jqpy "int(d) > 0")"
OUT="$(rpc "$ALICE_TOKEN" vynk_sync '{"p_since":"2000-01-01T00:00:00Z"}')"
check "sync returns call signals" "2" "$(bodyof "$OUT" | jqpy "len([s for s in d['call_signals'] if s['call_id']=='$CALL_ID'])")"
OUT="$(rpc "$CAROL_TOKEN" end_call "{\"p_call\":\"$CALL_ID\"}")"
check "non-participant cannot end call (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" end_call "{\"p_call\":\"$CALL_ID\",\"p_reason\":\"hangup\"}")"
check "caller ends call" "ended" "$(bodyof "$OUT" | jqpy "d['status']")"
OUT="$(rpc "$BOB_TOKEN" respond_call "{\"p_call\":\"$CALL_ID\",\"p_accept\":true}")"
check "answered call cannot be answered again (400)" "400" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" start_call "{\"p_callee\":\"$CAROL_ID\",\"p_kind\":\"voice\"}")"
CALL2="$(bodyof "$OUT" | jqpy "d['id']")"
OUT="$(rpc "$ALICE_TOKEN" end_call "{\"p_call\":\"$CALL2\"}")"
OUT="$(rpc "$BOB_TOKEN" end_call "{\"p_call\":\"$CALL2\"}")"
check "caller cancels ringing call" "cancelled" "$(bodyof "$OUT" | jqpy "d['status']")"

echo "== PATCH-free mutation RPCs =="
OUT="$(rpc "$ALICE_TOKEN" update_my_profile '{"p_display_name":"Alice Updated","p_bio":"Froyo fan","p_privacy_profile":"contacts"}')"
check "update_my_profile returns profile" "Alice Updated" "$(bodyof "$OUT" | jqpy "d['display_name']")"
OUT="$(rpc "$CAROL_TOKEN" get_public_profile "{\"p_user\":\"$ALICE_ID\"}")"
check "profile privacy contacts hides bio from non-contact" "None" "$(bodyof "$OUT" | jqpy "d['bio']")"
OUT="$(rpc "$ALICE_TOKEN" update_my_profile '{"p_display_name":"Alice Vynk","p_bio":"","p_privacy_profile":"everyone"}')"
check "update_my_profile restores profile" "everyone" "$(bodyof "$OUT" | jqpy "d['privacy_profile']")"
OUT="$(rpc "$BOB_TOKEN" set_contact "{\"p_contact\":\"$ALICE_ID\",\"p_add\":true,\"p_favorite\":true}")"
check "set_contact add 204" "204" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/contacts?owner_id=eq.$BOB_ID&contact_id=eq.$ALICE_ID&select=favorite" "$BOB_TOKEN")"
check "contact favorite stored" "True" "$(bodyof "$OUT" | jqpy "d[0]['favorite']")"
rpc "$BOB_TOKEN" set_contact "{\"p_contact\":\"$ALICE_ID\",\"p_add\":false}" > /dev/null
OUT="$(req GET "$SUPA_URL/rest/v1/contacts?owner_id=eq.$BOB_ID&contact_id=eq.$ALICE_ID&select=favorite" "$BOB_TOKEN")"
check "set_contact remove deletes contact" "0" "$(bodyof "$OUT" | jqpy "len(d)")"
rpc "$ALICE_TOKEN" set_contact "{\"p_contact\":\"$BOB_ID\",\"p_add\":true,\"p_favorite\":true}" > /dev/null
OUT="$(rpc "$BOB_TOKEN" update_message "{\"p_message\":\"$REPLY_ID\",\"p_body\":\"Reply edited via rpc\"}")"
check "update_message edits own message" "Reply edited via rpc" "$(bodyof "$OUT" | jqpy "d['body']")"
check "update_message sets edited_at" "True" "$(bodyof "$OUT" | jqpy "d['edited_at'] is not None")"
OUT="$(rpc "$ALICE_TOKEN" update_message "{\"p_message\":\"$REPLY_ID\",\"p_body\":\"Hijack\"}")"
check "update_message rejects other user (403)" "403" "$(codeof "$OUT")"
OUT="$(rpc "$BOB_TOKEN" update_message "{\"p_message\":\"$REPLY_ID\",\"p_delete\":true}")"
check "update_message soft deletes" "True" "$(bodyof "$OUT" | jqpy "d['deleted_at'] is not None and d['body'] is None")"
OUT="$(rpc "$ALICE_TOKEN" set_conversation_flags "{\"p_conversation\":\"$CONV\",\"p_muted\":true,\"p_pinned\":true}")"
check "set_conversation_flags 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" vynk_sync '{"p_since":"2000-01-01T00:00:00Z"}')"
check "flags visible in sync" "True" "$(bodyof "$OUT" | jqpy "[c for c in d['conversations'] if c['id']=='$CONV'][0]['muted'] and [c for c in d['conversations'] if c['id']=='$CONV'][0]['pinned']")"
rpc "$ALICE_TOKEN" set_conversation_flags "{\"p_conversation\":\"$CONV\",\"p_muted\":false,\"p_pinned\":false,\"p_archived\":false,\"p_marked_unread\":false}" > /dev/null
OUT="$(rpc "$ALICE_TOKEN" block_user "{\"p_user\":\"$CAROL_ID\"}")"
check "block_user 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" list_blocked_users '{}')"
check "block_user appears in blocked list" "$CAROL_ID" "$(bodyof "$OUT" | jqpy "[x for x in d if x['user_id']=='$CAROL_ID'][0]['user_id']")"
OUT="$(rpc "$ALICE_TOKEN" unblock_user "{\"p_user\":\"$CAROL_ID\"}")"
check "unblock_user 204" "204" "$(codeof "$OUT")"
OUT="$(rpc "$CAROL_TOKEN" report_user "{\"p_reported\":\"$ALICE_ID\",\"p_category\":\"abuse\",\"p_details\":\"RPC report\"}")"
check "report_user returns id" "36" "$(printf '%s' "$(bodyof "$OUT" | tr -d '"')" | wc -c | tr -d ' ')"
OUT="$(rpc "$ALICE_TOKEN" report_user "{\"p_reported\":\"$ALICE_ID\"}")"
check "report_user rejects self report (400)" "400" "$(codeof "$OUT")"
OUT="$(rpc "$ALICE_TOKEN" create_status '{"p_kind":"text","p_body":"Delete me","p_privacy":"contacts"}')"
DSID="$(bodyof "$OUT" | jqpy "d['id']")"
OUT="$(rpc "$ALICE_TOKEN" delete_my_status "{\"p_status\":\"$DSID\"}")"
check "delete_my_status 204" "204" "$(codeof "$OUT")"
OUT="$(req GET "$SUPA_URL/rest/v1/statuses?id=eq.$DSID&select=id" "$ALICE_TOKEN")"
check "deleted status is gone" "0" "$(bodyof "$OUT" | jqpy "len(d)")"

echo "== Storage (private buckets) =="
TMPD="$(mktemp -d)"
printf '\xff\xd8\xff\xe0VYNK-SMOKE-TEST-JPEG' > "$TMPD/avatar.jpg"
printf 'VYNK-SMOKE-MEDIA-%s' "$RUN_ID" > "$TMPD/note.txt"
UP="$(curl -s -X POST "$SUPA_URL/storage/v1/object/avatars/$ALICE_ID/avatar.jpg" -H "apikey: $ANON" -H "Authorization: Bearer $ALICE_TOKEN" -H "Content-Type: image/jpeg" -H "x-upsert: true" --data-binary @"$TMPD/avatar.jpg" -w $'\n%{http_code}')"
check "alice uploads avatar" "200" "$(codeof "$UP")"
UP="$(curl -s -X POST "$SUPA_URL/storage/v1/object/avatars/$BOB_ID/avatar.jpg" -H "apikey: $ANON" -H "Authorization: Bearer $ALICE_TOKEN" -H "Content-Type: image/jpeg" -H "x-upsert: true" --data-binary @"$TMPD/avatar.jpg" -w $'\n%{http_code}')"
check "alice cannot upload into bob avatar folder (400)" "400" "$(codeof "$UP")"
DL="$(curl -s "$SUPA_URL/storage/v1/object/authenticated/avatars/$ALICE_ID/avatar.jpg" -H "apikey: $ANON" -H "Authorization: Bearer $BOB_TOKEN" -w $'\n%{http_code}')"
check "bob downloads alice avatar" "200" "$(codeof "$DL")"
DL_PUB="$(curl -s "$SUPA_URL/storage/v1/object/public/avatars/$ALICE_ID/avatar.jpg" -w $'\n%{http_code}')"
check "private bucket not public (400/404)" "400" "$(codeof "$DL_PUB")"
LOGIN_PATH="$CONV/smoke-$RUN_ID/note.txt"
UP="$(curl -s -X POST "$SUPA_URL/storage/v1/object/media/$LOGIN_PATH" -H "apikey: $ANON" -H "Authorization: Bearer $ALICE_TOKEN" -H "Content-Type: text/plain" --data-binary @"$TMPD/note.txt" -w $'\n%{http_code}')"
check "alice uploads media to conversation folder" "200" "$(codeof "$UP")"
DL="$(curl -s "$SUPA_URL/storage/v1/object/authenticated/media/$LOGIN_PATH" -H "apikey: $ANON" -H "Authorization: Bearer $BOB_TOKEN" -w $'\n%{http_code}')"
check "conversation member downloads media" "200" "$(codeof "$DL")"
DL="$(curl -s "$SUPA_URL/storage/v1/object/authenticated/media/$LOGIN_PATH" -H "apikey: $ANON" -H "Authorization: Bearer $CAROL_TOKEN" -w $'\n%{http_code}')"
check "non-member cannot download conversation media (400/403/404)" "400" "$(codeof "$DL")"
DL="$(curl -s "$SUPA_URL/storage/v1/object/authenticated/media/$LOGIN_PATH" -H "apikey: $ANON" -w $'\n%{http_code}')"
check "anonymous cannot download conversation media (400/401)" "400" "$(codeof "$DL")"
UP="$(curl -s -X POST "$SUPA_URL/storage/v1/object/media/$LOGIN_PATH" -H "apikey: $ANON" -H "Authorization: Bearer $CAROL_TOKEN" -H "Content-Type: text/plain" --data-binary @"$TMPD/note.txt" -w $'\n%{http_code}')"
check "non-member cannot upload to conversation folder" "400" "$(codeof "$UP")"
rm -rf "$TMPD"

echo "== Refresh token, logout, password change =="
REFRESH="$(curl -s -X POST "$SUPA_URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$CAROL_EMAIL\",\"password\":\"VynkTest#2026\"}" | jqpy "d['refresh_token']")"
NEW_TOKEN="$(curl -s -X POST "$SUPA_URL/auth/v1/token?grant_type=refresh_token" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"refresh_token\":\"$REFRESH\"}" | jqpy "d['access_token']")"
check "refresh token returns new access token" "True" "$([ ${#NEW_TOKEN} -gt 50 ] && echo True || echo False)"
OUT="$(req PUT "$SUPA_URL/auth/v1/user" "$NEW_TOKEN" '{"password":"VynkTest#2026b"}')"
check "password change 200" "200" "$(codeof "$OUT")"
OUT="$(curl -s -X POST "$SUPA_URL/auth/v1/token?grant_type=password" -H "apikey: $ANON" -H "Content-Type: application/json" -d "{\"email\":\"$CAROL_EMAIL\",\"password\":\"VynkTest#2026b\"}" | jqpy "'access_token' in d")"
check "login with new password" "True" "$OUT"
REVERT_TOKEN="$(login_pw "$CAROL_EMAIL" "VynkTest#2026b")"
req PUT "$SUPA_URL/auth/v1/user" "$REVERT_TOKEN" '{"password":"VynkTest#2026"}' > /dev/null
OUT="$(req POST "$SUPA_URL/auth/v1/logout" "$REVERT_TOKEN" '')"
check "logout 204" "204" "$(codeof "$OUT")"

echo
echo "RESULT: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
