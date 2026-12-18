#!/usr/bin/env bash
# AI 切片冒烟（本地 mock 模式，AI_MOCK=true 默认；03-api-permissions-events.md §2.8）：
#   润色 / 求组帖润色（作者校验）/ 推荐理由 / 每日配额 429 / 缓存命中不占配额
# 前置：服务已启动（cd server && mvn spring-boot:run），本地 MySQL 已迁移
# 用法：bash scripts/smoke/ai/ai-smoke.sh
# 注意：Git Bash 控制台按 GBK 编码，中文请求体一律走 UTF-8 文件（--data-binary @file）
set -e
cd "$(dirname "$0")/../../.."
BASE=http://localhost:8080/api/v1
CT='Content-Type: application/json; charset=utf-8'

login() { curl -s -H "X-DEV-OPENID: $1" -X POST "$BASE/auth/login" | grep -o '"accessToken":"[^"]*"' | cut -d'"' -f4; }
post_json() { curl -s -H "Authorization: Bearer $2" -H "$CT" --data-binary @"$3" -X POST "$BASE$1"; }

# 时间戳 openid：脚本可重复运行，不受前一轮每日配额/发帖数影响
TS=$(date +%s)
TOKEN_A=$(login smoke-ai-a-$TS)
TOKEN_B=$(login smoke-ai-b-$TS)

echo "== 1. /ai/polish（mock，期望 source=MOCK）"
post_json /ai/polish "$TOKEN_A" scripts/smoke/ai/polish.json
echo

echo "== 2. 建求组帖(A)与招募帖(B)，取 id"
SEEK=$(post_json /seek-posts "$TOKEN_A" scripts/smoke/create-seek-post.json)
TEAM=$(post_json /team-posts "$TOKEN_B" scripts/smoke/create-team-post.json)
SEEK_ID=$(echo "$SEEK" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
TEAM_ID=$(echo "$TEAM" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
echo "SEEK_ID=$SEEK_ID TEAM_ID=$TEAM_ID"

echo "== 3. /seek-posts/{id}/polish：作者本人 → 200；他人 → 403"
post_json "/seek-posts/$SEEK_ID/polish" "$TOKEN_A" scripts/smoke/ai/polish.json
echo
post_json "/seek-posts/$SEEK_ID/polish" "$TOKEN_B" scripts/smoke/ai/polish.json
echo

echo "== 4. /ai/match-reason（带本人求组帖，mock 期望 reasonSource=TEMPLATE）"
printf '{"teamPostId":%s,"seekPostId":%s}' "$TEAM_ID" "$SEEK_ID" > /tmp/cm-ai-match.json
post_json /ai/match-reason "$TOKEN_A" /tmp/cm-ai-match.json
echo

echo "== 5. /ai/match-reason（用他人求组帖 → 403）"
post_json /ai/match-reason "$TOKEN_B" /tmp/cm-ai-match.json
echo

echo "== 6. 每日配额：新用户润色 10 次（不同文本）→ 第 11 次 429"
TOKEN_C=$(login smoke-ai-c-$TS)
for i in 1 2 3 4 5 6 7 8 9 10; do
  # 文本带时间戳：ai_cache 是全局缓存，固定文本会被前一轮命中而不计量
  printf '{"text":"我是第%s号测试文本，来自%s，熟悉 Java"}' "$i" "$TS" > /tmp/cm-ai-p$i.json
  CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $TOKEN_C" -H "$CT" \
    --data-binary @/tmp/cm-ai-p$i.json -X POST "$BASE/ai/polish")
  [ "$CODE" = "200" ] || { echo "第 $i 次期望 200 实得 $CODE"; exit 1; }
done
CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $TOKEN_C" -H "$CT" \
  --data-binary @/tmp/cm-ai-p1.json -X POST "$BASE/ai/polish")
echo "第 11 次（已缓存文本）→ 200（缓存命中不占配额）：$CODE"
printf '{"text":"我是全新文本，来自%s，应被拒"}' "$TS" > /tmp/cm-ai-new.json
CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $TOKEN_C" -H "$CT" \
  --data-binary @/tmp/cm-ai-new.json -X POST "$BASE/ai/polish")
echo "新文本 → 429：$CODE"

echo "== 完成：预期 1-5 全 200/403，6 中 10 次 200 + 缓存命中 200 + 新文本 429"
