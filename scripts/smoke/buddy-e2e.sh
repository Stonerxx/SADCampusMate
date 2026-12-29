#!/usr/bin/env bash
# 校园搭子 MVP 冒烟（GitHub #17）：真实 MySQL + local profile。
# 前置：MySQL 已启动；server 已启动（cd server && mvn spring-boot:run，默认 local profile）
# 用法：bash scripts/smoke/buddy-e2e.sh
# 注意：
# - 控制台 GBK 无法显示中文，所有断言在 python 内部完成，bash 层只比对 ASCII；
# - Windows curl 内联 -d 中文会按 GBK 发送导致 JSON 解析失败，请求体一律走 UTF-8 文件（--data-binary @file）。
set -u
BASE="${BASE:-http://localhost:8080/api/v1}"
TMP=$(mktemp -d)
PASS=0; FAIL=0
TS=$(date +%s)
A="smoke-buddy-a-$TS"; B="smoke-buddy-b-$TS"

ok()  { PASS=$((PASS+1)); echo "  ok   $1"; }
bad() { FAIL=$((FAIL+1)); echo "  FAIL $1 -- got [$2] want [$3]"; }
eq()  { [ "$2" = "$3" ] && ok "$1" || bad "$1" "$2" "$3"; }

cat > "$TMP/py.py" <<'PY'
import json, sys
def g(d, p):
    for k in p.split("."):
        if isinstance(d, dict) and k in d: d = d[k]
        elif isinstance(d, list) and k.isdigit() and int(k) < len(d): d = d[int(k)]
        else: return None
    return d
def out(v):
    if v is None: return "NULL"
    if isinstance(v, str): return v
    return json.dumps(v, ensure_ascii=False)
mode, f = sys.argv[1], sys.argv[2]
d = json.load(open(f, encoding="utf-8"))
if mode == "get":
    print(out(g(d, sys.argv[3])))
elif mode == "total-ge":
    print("yes" if (g(d, "data.total") or 0) >= int(sys.argv[3]) else "no")
elif mode == "no-id":
    items = g(d, "data.items") or []
    print("no" if any(str(i.get("id")) == sys.argv[3] for i in items) else "yes")
elif mode == "author-nick":
    a = g(d, "data.author") or {}
    print("yes" if a.get("nickname") else "no")
elif mode == "eq-str":
    v = g(d, sys.argv[3])
    print("yes" if v == sys.argv[4] else "no")
PY
py() { python "$TMP/py.py" "$@"; }

# ---- 登录两个用户 ----
curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $A" > "$TMP/a-login.json"
TA=$(py get "$TMP/a-login.json" data.accessToken)
eq "A 登录" "$(py get "$TMP/a-login.json" code)" "OK"

curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $B" > "$TMP/b-login.json"
TB=$(py get "$TMP/b-login.json" data.accessToken)
eq "B 登录" "$(py get "$TMP/b-login.json" code)" "OK"

# ---- A 发布搭子帖 ----
cat > "$TMP/create.json" <<'JSON'
{"category":"STUDY","description":"期末周图书馆自习搭子，互相监督","place":"图书馆三楼","meetTime":"2027-01-05T19:00:00","capacity":4}
JSON
curl -s -X POST "$BASE/buddy-posts" -H "Authorization: Bearer $TA" \
  -H "Content-Type: application/json" --data-binary @"$TMP/create.json" > "$TMP/create-resp.json"
eq "发布搭子帖 code=OK" "$(py get "$TMP/create-resp.json" code)" "OK"
BP=$(py get "$TMP/create-resp.json" data.id)
eq "发布响应 status=OPEN" "$(py get "$TMP/create-resp.json" data.status)" "OPEN"
eq "发布响应 isAuthor=true" "$(py get "$TMP/create-resp.json" data.isAuthor)" "true"
eq "发布响应 category=STUDY" "$(py get "$TMP/create-resp.json" data.category)" "STUDY"

# ---- 校验：过去的 meetTime 拒绝 ----
cat > "$TMP/badtime.json" <<'JSON'
{"category":"MEAL","description":"一起吃晚饭","meetTime":"2020-01-01T12:00:00"}
JSON
curl -s -X POST "$BASE/buddy-posts" -H "Authorization: Bearer $TA" \
  -H "Content-Type: application/json" --data-binary @"$TMP/badtime.json" > "$TMP/badtime-resp.json"
eq "过去时间发布被拒 code=VALIDATION_ERROR" "$(py get "$TMP/badtime-resp.json" code)" "VALIDATION_ERROR"

# ---- 校验：非法分类拒绝 ----
cat > "$TMP/badcat.json" <<'JSON'
{"category":"GAMING","description":"一起开黑"}
JSON
curl -s -X POST "$BASE/buddy-posts" -H "Authorization: Bearer $TA" \
  -H "Content-Type: application/json" --data-binary @"$TMP/badcat.json" > "$TMP/badcat-resp.json"
eq "非法分类被拒 code=VALIDATION_ERROR" "$(py get "$TMP/badcat-resp.json" code)" "VALIDATION_ERROR"

# ---- B 浏览搭子广场 ----
curl -s "$BASE/buddy-posts?category=STUDY" -H "Authorization: Bearer $TB" > "$TMP/list.json"
eq "列表 code=OK" "$(py get "$TMP/list.json" code)" "OK"
eq "列表 total>=1" "$(py total-ge "$TMP/list.json" 1)" "yes"
eq "列表第一条 isAuthor=false（B 视角）" "$(py get "$TMP/list.json" data.items.0.isAuthor)" "false"

# ---- 详情 ----
curl -s "$BASE/buddy-posts/$BP" -H "Authorization: Bearer $TB" > "$TMP/detail.json"
eq "详情 description" "$(py eq-str "$TMP/detail.json" data.description "期末周图书馆自习搭子，互相监督")" "yes"
eq "详情 author.nickname 非空" "$(py author-nick "$TMP/detail.json")" "yes"
eq "详情不含联系方式字段" "$(py get "$TMP/detail.json" data.phone)" "NULL"

# ---- 关键词搜索 ----
curl -s "$BASE/buddy-posts?q=%E5%9B%BE%E4%B9%A6%E9%A6%86" -H "Authorization: Bearer $TB" > "$TMP/search.json"
eq "关键词搜索 total>=1" "$(py total-ge "$TMP/search.json" 1)" "yes"

# ---- B 不能关 A 的帖 ----
curl -s -X POST "$BASE/buddy-posts/$BP/close" -H "Authorization: Bearer $TB" > "$TMP/b-close.json"
eq "非作者关闭被拒 code=FORBIDDEN" "$(py get "$TMP/b-close.json" code)" "FORBIDDEN"

# ---- A 关闭 ----
curl -s -X POST "$BASE/buddy-posts/$BP/close" -H "Authorization: Bearer $TA" > "$TMP/a-close.json"
eq "作者关闭 status=CLOSED" "$(py get "$TMP/a-close.json" data.status)" "CLOSED"

# ---- 关闭后默认列表不再返回（默认只看 OPEN） ----
curl -s "$BASE/buddy-posts" -H "Authorization: Bearer $TB" > "$TMP/list2.json"
eq "默认列表不含已关闭帖" "$(py no-id "$TMP/list2.json" "$BP")" "yes"

echo ""
echo "buddy smoke: PASS=$PASS FAIL=$FAIL"
[ "$FAIL" = "0" ]
