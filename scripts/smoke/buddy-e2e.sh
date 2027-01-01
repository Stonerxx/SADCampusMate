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
elif mode == "msg-buddy":
    items = g(d, "data.items") or []
    for it in items:
        p = it.get("payload") or {}
        if str(p.get("buddyPostId")) == sys.argv[3]:
            print(out(it.get(sys.argv[4])))
            break
    else:
        print("ABSENT")
elif mode == "msg-buddy-title":
    # 标题含中文昵称：昵称从登录响应读入、比较在 python 内完成，bash 层只收 yes/no（GBK 控制台安全）
    items = g(d, "data.items") or []
    login = json.load(open(sys.argv[4], encoding="utf-8"))
    nickname = g(login, "data.user.nickname")
    want = "【" + (nickname or "") + "】对你的搭子帖感兴趣"
    for it in items:
        p = it.get("payload") or {}
        if str(p.get("buddyPostId")) == sys.argv[3]:
            print("yes" if (it.get("title") or "") == want else "no")
            break
    else:
        print("no")
PY
py() { python "$TMP/py.py" "$@"; }

# ---- 登录两个用户 ----
curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $A" > "$TMP/a-login.json"
TA=$(py get "$TMP/a-login.json" data.accessToken)
eq "A 登录" "$(py get "$TMP/a-login.json" code)" "OK"

curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $B" > "$TMP/b-login.json"
TB=$(py get "$TMP/b-login.json" data.accessToken)
eq "B 登录" "$(py get "$TMP/b-login.json" code)" "OK"

# ---- A 发布搭子帖（meetTime 取「现在 + 2 天」，不依赖运行日期） ----
MEET=$(python -c "from datetime import datetime,timedelta; print((datetime.now()+timedelta(days=2)).strftime('%Y-%m-%dT%H:%M:%S'))")
cat > "$TMP/create.json" <<JSON
{"category":"STUDY","description":"期末周图书馆自习搭子，互相监督","place":"图书馆三楼","meetTime":"$MEET","capacity":4}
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

# ---- 直接请求服务端，确认内容审核为 mock 时仍会拦截联系方式 ----
reject_contact() {
    printf '%s' "$2" > "$TMP/privacy.json"
    local status
    status=$(curl -s -X POST "$BASE/buddy-posts$1" -H "Authorization: Bearer $TB" \
      -H "Content-Type: application/json" --data-binary @"$TMP/privacy.json" \
      -o "$TMP/privacy-resp.json" -w '%{http_code}')
    eq "$3拦截联系方式" "$status/$(py get "$TMP/privacy-resp.json" code)" "400/VALIDATION_ERROR"
}
reject_contact "" '{"category":"SPORT","description":"打球，我的Q Q：12345678"}' "正文"
reject_contact "" '{"category":"SPORT","description":"打球","place":"东门 １３８－００００ ０００１"}' "地点"
reject_contact "/$BP/contact" '{"message":"微 信 号：test_123"}' "留言"

# ---- 匿名浏览（03 §2.12：搭子广场/详情匿名可看，PR #19 评审） ----
curl -s "$BASE/buddy-posts" > "$TMP/anon-list.json"
eq "匿名列表 code=OK" "$(py get "$TMP/anon-list.json" code)" "OK"
eq "匿名列表 total>=1" "$(py total-ge "$TMP/anon-list.json" 1)" "yes"
curl -s "$BASE/buddy-posts/$BP" > "$TMP/anon-detail.json"
eq "匿名详情 code=OK" "$(py get "$TMP/anon-detail.json" code)" "OK"
eq "匿名详情 isAuthor=false" "$(py get "$TMP/anon-detail.json" data.isAuthor)" "false"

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

# ---- B 私信作者（BUDDY_CONTACT，PR #19 评审：搭子联系闭环） ----
cat > "$TMP/contact.json" <<'JSON'
{"message":"你好，我也在准备期末周，一起吗"}
JSON
curl -s -X POST "$BASE/buddy-posts/$BP/contact" -H "Authorization: Bearer $TB" \
  -H "Content-Type: application/json" --data-binary @"$TMP/contact.json" > "$TMP/contact-resp.json"
eq "B 私信作者 code=OK" "$(py get "$TMP/contact-resp.json" code)" "OK"

curl -s "$BASE/buddy-posts/$BP/contact" -X POST -H "Authorization: Bearer $TA" \
  -H "Content-Type: application/json" --data-binary @"$TMP/contact.json" > "$TMP/self-contact.json"
eq "作者私信自己被拒 code=FORBIDDEN" "$(py get "$TMP/self-contact.json" code)" "FORBIDDEN"

curl -s "$BASE/messages?size=50" -H "Authorization: Bearer $TA" > "$TMP/a-msgs.json"
eq "A 收到私信 type=BUDDY_CONTACT" "$(py msg-buddy "$TMP/a-msgs.json" "$BP" type)" "BUDDY_CONTACT"
eq "A 收到私信标题含 B 昵称" "$(py msg-buddy-title "$TMP/a-msgs.json" "$BP" "$TMP/b-login.json")" "yes"

# ---- B 不能关 A 的帖 ----
curl -s -X POST "$BASE/buddy-posts/$BP/close" -H "Authorization: Bearer $TB" > "$TMP/b-close.json"
eq "非作者关闭被拒 code=FORBIDDEN" "$(py get "$TMP/b-close.json" code)" "FORBIDDEN"

# ---- A 关闭 ----
curl -s -X POST "$BASE/buddy-posts/$BP/close" -H "Authorization: Bearer $TA" > "$TMP/a-close.json"
eq "作者关闭 status=CLOSED" "$(py get "$TMP/a-close.json" data.status)" "CLOSED"

# ---- 关闭后不能再私信作者 ----
curl -s -X POST "$BASE/buddy-posts/$BP/contact" -H "Authorization: Bearer $TB" \
  -H "Content-Type: application/json" --data-binary @"$TMP/contact.json" > "$TMP/contact-closed.json"
eq "关闭帖私信被拒 code=INVALID_STATE_TRANSITION" "$(py get "$TMP/contact-closed.json" code)" "INVALID_STATE_TRANSITION"

# ---- 关闭后默认列表不再返回（默认只看 OPEN） ----
curl -s "$BASE/buddy-posts" -H "Authorization: Bearer $TB" > "$TMP/list2.json"
eq "默认列表不含已关闭帖" "$(py no-id "$TMP/list2.json" "$BP")" "yes"

echo ""
echo "buddy smoke: PASS=$PASS FAIL=$FAIL"
[ "$FAIL" = "0" ]
