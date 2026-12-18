#!/usr/bin/env bash
# 订阅消息冒烟（本地 mock 模式，WX_MOCK=true；模板占位见 application-local.yml）：
#   授权上报 / 申请触发 T1 推送并扣减 / 审批触发 T2 推送并扣减 / 无授权时 SKIPPED（站内消息仍在）
# 前置：服务已启动（cd server && mvn spring-boot:run），本地 MySQL 已迁移
# 用法：bash scripts/smoke/notify/notify-smoke.sh
set -e
cd "$(dirname "$0")/../../.."
BASE=http://localhost:8080/api/v1
CT='Content-Type: application/json; charset=utf-8'

login() { curl -s -H "X-DEV-OPENID: $1" -X POST "$BASE/auth/login" | grep -o '"accessToken":"[^"]*"' | cut -d'"' -f4; }
post_json() { curl -s -H "Authorization: Bearer $2" -H "$CT" --data-binary @"$3" -X POST "$BASE$1"; }
remaining() { curl -s -H "Authorization: Bearer $1" "$BASE/notifications/settings" \
  | grep -o "\"code\":\"$2\",\"templateId\":[^,]*,\"remainingCount\":[0-9]*" | grep -o '[0-9]*$'; }

TS=$(date +%s)
TOKEN_A=$(login sub-a-$TS)
TOKEN_B=$(login sub-b-$TS)
TOKEN_C=$(login sub-c-$TS)

echo "== 1. A 订阅 T1 x1；B 订阅 T2 x1"
printf '{"templates":[{"code":"T1","count":1}]}' > /tmp/cm-sub-a.json
post_json /notifications/subscribe "$TOKEN_A" /tmp/cm-sub-a.json | head -c 120; echo
printf '{"templates":[{"code":"T2","count":1}]}' > /tmp/cm-sub-b.json
post_json /notifications/subscribe "$TOKEN_B" /tmp/cm-sub-b.json | head -c 120; echo

echo "== 2. A 发帖，B 申请 → T1 推送并扣减，A 的 T1 剩 0"
TEAM=$(post_json /team-posts "$TOKEN_A" scripts/smoke/create-team-post.json)
TEAM_ID=$(echo "$TEAM" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
printf '{"reason":"想加入","expectedRole":"后端"}' > /tmp/cm-sub-apply.json
APP=$(post_json "/team-posts/$TEAM_ID/applications" "$TOKEN_B" /tmp/cm-sub-apply.json)
APP_ID=$(echo "$APP" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
T1_LEFT=$(remaining "$TOKEN_A" T1)
echo "TEAM_ID=$TEAM_ID APP_ID=$APP_ID  A T1 remaining=$T1_LEFT（期望 0）"
[ "$T1_LEFT" = "0" ]

echo "== 3. A 通过申请 → T2 推送并扣减，B 的 T2 剩 0"
curl -s -o /dev/null -H "Authorization: Bearer $TOKEN_A" -X POST "$BASE/applications/$APP_ID/approve"
T2_LEFT=$(remaining "$TOKEN_B" T2)
echo "B T2 remaining=$T2_LEFT（期望 0）"
[ "$T2_LEFT" = "0" ]

echo "== 4. C（无订阅）申请 → 推送 SKIPPED，站内消息仍在（A 消息列表含两条 APPLICATION_CREATED）"
curl -s -o /dev/null -H "Authorization: Bearer $TOKEN_C" -H "$CT" --data-binary @/tmp/cm-sub-apply.json \
  -X POST "$BASE/team-posts/$TEAM_ID/applications"
curl -s -H "Authorization: Bearer $TOKEN_A" "$BASE/messages" | grep -o '"type":"APPLICATION_CREATED"' | wc -l | xargs echo "A 的 APPLICATION_CREATED 消息数："

echo "== 完成：1-3 计数全 0，4 站内消息不受推送影响；push_status 可用 SQL 核对（SENT/SKIPPED）"
