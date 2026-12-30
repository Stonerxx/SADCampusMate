#!/usr/bin/env bash
# PR #10 联调冒烟（后端侧）：验证前端 #10 依赖的全部契约点，真实 MySQL + local profile。
# 前置：MySQL 已启动；server 已启动（cd server && mvn spring-boot:run，默认 local profile）
# 用法：bash scripts/smoke/pr10-e2e.sh
# 注意：控制台 GBK 无法显示中文，所有断言在 python 内部完成，bash 层只比对 ASCII。
set -u
BASE="${BASE:-http://localhost:8080/api/v1}"
TMP=$(mktemp -d)
PASS=0; FAIL=0
TS=$(date +%s)
A="smoke-pr10-a-$TS"; B="smoke-pr10-b-$TS"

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
def item_field(items, iid, field):
    for it in (items or []):
        if isinstance(it, dict) and str(it.get("id")) == iid:
            return g(it, field)
    return "ABSENT"
def any_code(facts, code):
    for f in (facts or []):
        if isinstance(f, dict) and f.get("code") == code:
            return f.get("weight")
    return "MISSING"
def find_msg(items, appid):
    for it in (items or []):
        p = it.get("payload") or {}
        if str(p.get("applicationId")) == appid:
            return it
    return "ABSENT"
cmd, args = sys.argv[1], sys.argv[2:]
if cmd == "get":
    print(out(g(json.load(open(args[0], encoding="utf-8")), args[1])))
elif cmd == "item":
    f, ipath, iid, field = args
    items = g(json.load(open(f, encoding="utf-8")), ipath)
    print(out(item_field(items, iid, field)))
elif cmd == "hasitem":
    f, ipath, iid = args
    items = g(json.load(open(f, encoding="utf-8")), ipath)
    print("yes" if item_field(items, iid, "id") != "ABSENT" else "no")
elif cmd == "code":
    f, ipath, code = args
    facts = g(json.load(open(f, encoding="utf-8")), ipath)
    print(out(any_code(facts, code)))
elif cmd == "msg":
    f, ipath, appid, field = args
    items = g(json.load(open(f, encoding="utf-8")), ipath)
    m = find_msg(items, appid)
    print("ABSENT" if m == "ABSENT" else out(g(m, field)))
PY
py() { python "$TMP/py.py" "$@"; }

cat > "$TMP/patch-a.json" <<'JSON'
{"nickname":"张三甲","grade":"2023级","major":"计算机科学与技术","timeSlots":["MON_EVENING","WED_EVENING","SAT_AM"]}
JSON
# 截止时间取「现在 + 6 天」：不依赖运行日期，且恒满足 deadline ≤ now+7d（BR-5）
DEADLINE=$(python -c "from datetime import datetime,timedelta,timezone; print((datetime.now(timezone(timedelta(hours=8)))+timedelta(days=6)).strftime('%Y-%m-%dT%H:%M:%S+08:00'))")
cat > "$TMP/team.json" <<JSON
{"courseId":1,"title":"数据库课设招后端","description":"已有前端和文档，缺一名熟悉 Spring Boot 的同学","capacity":4,"roleRequirements":"后端 1 人，熟悉 Spring Boot / MySQL","skills":["Java","Spring Boot","MySQL"],"timeSlots":["MON_EVENING","WED_EVENING","SAT_AM"],"location":"图书馆 3 楼","deadline":"$DEADLINE","validityDays":7}
JSON
cat > "$TMP/patch-b.json" <<'JSON'
{"nickname":"李四乙","grade":"2022级","major":"软件工程","timeSlots":["MON_EVENING","SAT_AM"]}
JSON
cat > "$TMP/skills-b.json" <<'JSON'
{"skills":["Java","MySQL"]}
JSON
cat > "$TMP/apply.json" <<'JSON'
{"reason":"希望加入，一起做课设","expectedRole":"后端"}
JSON
cat > "$TMP/seek.json" <<'JSON'
{"targetCourseId":1,"title":"求数据库课设队伍","intro":"学过数据库和 Java，周一周六晚上有空","expectedRole":"后端","skills":["Java"],"timeSlots":["MON_EVENING","TUE_AM"],"acceptInvitation":true,"validityDays":7}
JSON
cat > "$TMP/patch-b-clear.json" <<'JSON'
{"nickname":"李四乙","grade":"2022级","major":"软件工程","timeSlots":[]}
JSON

echo "== 1. 登录与 /me timeSlots =="
curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $A" > "$TMP/a-login.json"
eq "A 登录 code=OK" "$(py get "$TMP/a-login.json" code)" "OK"
eq "A 登录响应 user.timeSlots 为数组(空)" "$(py get "$TMP/a-login.json" data.user.timeSlots)" "[]"
TA=$(py get "$TMP/a-login.json" data.accessToken)
AH="Authorization: Bearer $TA"

curl -s -X PATCH "$BASE/me" -H "$AH" -H "Content-Type: application/json" --data-binary @"$TMP/patch-a.json" > "$TMP/a-patch.json"
eq "PATCH /me code=OK" "$(py get "$TMP/a-patch.json" code)" "OK"
eq "PATCH /me 返回 timeSlots 3 项" "$(py get "$TMP/a-patch.json" data.timeSlots)" '["MON_EVENING", "WED_EVENING", "SAT_AM"]'

curl -s "$BASE/me" -H "$AH" > "$TMP/a-me.json"
eq "GET /me 持久化 timeSlots" "$(py get "$TMP/a-me.json" data.timeSlots)" '["MON_EVENING", "WED_EVENING", "SAT_AM"]'

curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $A" > "$TMP/a-relogin.json"
eq "重新登录响应也带 timeSlots" "$(py get "$TMP/a-relogin.json" data.user.timeSlots)" '["MON_EVENING", "WED_EVENING", "SAT_AM"]'

echo "== 2. 发帖与首页 timeSlot 筛选 =="
curl -s -X POST "$BASE/team-posts" -H "$AH" -H "Content-Type: application/json" --data-binary @"$TMP/team.json" > "$TMP/team-create.json"
eq "发布招募帖 code=OK" "$(py get "$TMP/team-create.json" code)" "OK"
TEAM=$(py get "$TMP/team-create.json" data.id)

curl -s "$BASE/team-posts?timeSlot=MON_EVENING&size=50" -H "$AH" > "$TMP/t-mon.json"
eq "team-posts timeSlot=MON_EVENING 含新帖" "$(py hasitem "$TMP/t-mon.json" data.items "$TEAM")" "yes"
curl -s "$BASE/team-posts?timeSlot=TUE_AM&size=50" -H "$AH" > "$TMP/t-tue.json"
eq "team-posts timeSlot=TUE_AM 不含新帖" "$(py hasitem "$TMP/t-tue.json" data.items "$TEAM")" "no"

echo "== 3. 首页列表匹配字段（matchScore/matchSource/matchMax） =="
MS=$(py item "$TMP/t-mon.json" data.items "$TEAM" matchScore)
[ "$MS" != "NULL" ] && [ "$MS" != "ABSENT" ] && ok "列表项 matchScore 有值 ($MS)" || bad "列表项 matchScore 有值" "$MS" "number"
MSRC=$(py item "$TMP/t-mon.json" data.items "$TEAM" matchSource)
[ "$MSRC" = "SEEK_POST" ] || [ "$MSRC" = "PROFILE" ] && ok "列表项 matchSource=$MSRC" || bad "列表项 matchSource 合法" "$MSRC" "SEEK_POST|PROFILE"
MMAX=$(py item "$TMP/t-mon.json" data.items "$TEAM" matchMax)
[ "$MMAX" = "35" ] || [ "$MMAX" = "50" ] || [ "$MMAX" = "100" ] && ok "列表项 matchMax=$MMAX" || bad "列表项 matchMax 合法" "$MMAX" "35|50|100"

echo "== 4. 详情匹配（facts/source/maxScore/reasonSource） =="
curl -s "$BASE/team-posts/$TEAM" -H "$AH" > "$TMP/detail.json"
eq "详情 code=OK" "$(py get "$TMP/detail.json" code)" "OK"
DSRC=$(py get "$TMP/detail.json" data.match.source)
[ "$DSRC" = "SEEK_POST" ] || [ "$DSRC" = "PROFILE" ] && ok "详情 match.source=$DSRC" || bad "详情 match.source 合法" "$DSRC" "SEEK_POST|PROFILE"
DMAX=$(py get "$TMP/detail.json" data.match.maxScore)
[ "$DMAX" = "35" ] || [ "$DMAX" = "50" ] || [ "$DMAX" = "100" ] && ok "详情 match.maxScore=$DMAX" || bad "详情 match.maxScore 合法" "$DMAX" "35|50|100"
eq "详情 match.reasonSource=TEMPLATE" "$(py get "$TMP/detail.json" data.match.reasonSource)" "TEMPLATE"
FW=$(py code "$TMP/detail.json" data.match.facts FRESHNESS)
[ "$FW" != "MISSING" ] && ok "详情 facts 含 FRESHNESS (weight=$FW)" || bad "详情 facts 含 FRESHNESS" "$FW" "weight"
eq "facts 含 TIME_OVERLAP" "$(py code "$TMP/detail.json" data.match.facts TIME_OVERLAP)" "15"
FSUM=$(py get "$TMP/detail.json" data.match.score)
[ "$FSUM" != "NULL" ] && ok "详情 match.score 有值 ($FSUM)" || bad "详情 match.score 有值" "$FSUM" "number"

echo "== 5. 申请审核 match（ApplicationDTO.match） =="
curl -s -X POST "$BASE/auth/login" -H "X-DEV-OPENID: $B" > "$TMP/b-login.json"
TB=$(py get "$TMP/b-login.json" data.accessToken)
BH="Authorization: Bearer $TB"
curl -s -X PATCH "$BASE/me" -H "$BH" -H "Content-Type: application/json" --data-binary @"$TMP/patch-b.json" > /dev/null
curl -s -X PUT "$BASE/me/skills" -H "$BH" -H "Content-Type: application/json" --data-binary @"$TMP/skills-b.json" > "$TMP/b-skills.json"
eq "B 设置技能 code=OK" "$(py get "$TMP/b-skills.json" code)" "OK"

curl -s -X POST "$BASE/team-posts/$TEAM/applications" -H "$BH" -H "Content-Type: application/json" --data-binary @"$TMP/apply.json" > "$TMP/apply-resp.json"
eq "B 提交申请 code=OK" "$(py get "$TMP/apply-resp.json" code)" "OK"
APP=$(py get "$TMP/apply-resp.json" data.id)

curl -s "$BASE/team-posts/$TEAM/applications" -H "$AH" > "$TMP/apps.json"
AS=$(py item "$TMP/apps.json" data "$APP" match.score)
[ "$AS" != "NULL" ] && [ "$AS" != "ABSENT" ] && ok "审核列表 match.score 有值 ($AS)" || bad "审核列表 match.score 有值" "$AS" "number"
ASRC=$(py item "$TMP/apps.json" data "$APP" match.source)
[ "$ASRC" = "SEEK_POST" ] || [ "$ASRC" = "PROFILE" ] && ok "审核列表 match.source=$ASRC" || bad "审核列表 match.source 合法" "$ASRC" "SEEK_POST|PROFILE"
AMAX=$(py item "$TMP/apps.json" data "$APP" match.maxScore)
[ "$AMAX" = "35" ] || [ "$AMAX" = "50" ] || [ "$AMAX" = "100" ] && ok "审核列表 match.maxScore=$AMAX" || bad "审核列表 match.maxScore 合法" "$AMAX" "35|50|100"
[ -n "$(py item "$TMP/apps.json" data "$APP" match.reason)" ] && ok "审核列表 match.reason 非空" || bad "审核列表 match.reason 非空" "empty" "text"
FW2=$(py code "$TMP/apps.json" data.0.match.facts FRESHNESS)
[ "$FW2" != "MISSING" ] && ok "审核列表 facts 含 FRESHNESS (weight=$FW2)" || bad "审核列表 facts 含 FRESHNESS" "$FW2" "weight"

echo "== 6. 消息：仅本人、仅已读可删除 =="
curl -s -X POST "$BASE/applications/$APP/approve" -H "$AH" > "$TMP/approve.json"
eq "通过申请 code=OK" "$(py get "$TMP/approve.json" code)" "OK"

curl -s "$BASE/messages?size=50" -H "$BH" > "$TMP/b-msgs.json"
MID=$(py msg "$TMP/b-msgs.json" data.items "$APP" id)
# 消息 type 契约 = 枚举全名（前端 records 跳转 modes 表用 APPLICATION_APPROVED 等）；T1–T5 仅用于订阅模板 code
eq "B 收到通过消息(APPLICATION_APPROVED)" "$(py msg "$TMP/b-msgs.json" data.items "$APP" type)" "APPLICATION_APPROVED"

curl -s -X DELETE "$BASE/messages/$MID" -H "$BH" > "$TMP/del-unread.json"
DC1=$(py get "$TMP/del-unread.json" code)
[ "$DC1" != "OK" ] && ok "未读消息不可删除（code=$DC1）" || bad "未读消息应拒绝删除" "$DC1" "!= OK"

curl -s -X DELETE "$BASE/messages/$MID" -H "$AH" > "$TMP/del-other.json"
DC2=$(py get "$TMP/del-other.json" code)
[ "$DC2" != "OK" ] && ok "他人消息不可删除（code=$DC2）" || bad "他人消息应拒绝删除" "$DC2" "!= OK"

curl -s -X POST "$BASE/messages/$MID/read" -H "$BH" > /dev/null
curl -s -X DELETE "$BASE/messages/$MID" -H "$BH" > "$TMP/del-ok.json"
eq "本人已读消息删除 code=OK" "$(py get "$TMP/del-ok.json" code)" "OK"
curl -s -X DELETE "$BASE/messages/$MID" -H "$BH" > "$TMP/del-again.json"
eq "重复删除返回 NOT_FOUND" "$(py get "$TMP/del-again.json" code)" "NOT_FOUND"

echo "== 7. 求组帖 timeSlot 筛选 + timeSlots 清空 =="
curl -s -X POST "$BASE/seek-posts" -H "$BH" -H "Content-Type: application/json" --data-binary @"$TMP/seek.json" > "$TMP/seek-create.json"
eq "发布求组帖 code=OK" "$(py get "$TMP/seek-create.json" code)" "OK"
SEEK=$(py get "$TMP/seek-create.json" data.id)

curl -s "$BASE/seek-posts?timeSlot=TUE_AM&size=50" -H "$BH" > "$TMP/s-tue.json"
eq "seek-posts timeSlot=TUE_AM 含新帖" "$(py hasitem "$TMP/s-tue.json" data.items "$SEEK")" "yes"
curl -s "$BASE/seek-posts?timeSlot=WED_AM&size=50" -H "$BH" > "$TMP/s-wed.json"
eq "seek-posts timeSlot=WED_AM 不含新帖" "$(py hasitem "$TMP/s-wed.json" data.items "$SEEK")" "no"

curl -s -X PATCH "$BASE/me" -H "$BH" -H "Content-Type: application/json" --data-binary @"$TMP/patch-b-clear.json" > /dev/null
curl -s "$BASE/me" -H "$BH" > "$TMP/b-me2.json"
eq "PATCH timeSlots=[] 清空生效" "$(py get "$TMP/b-me2.json" data.timeSlots)" "[]"

echo "== 8. 匿名详情不返回 match =="
curl -s "$BASE/team-posts/$TEAM" > "$TMP/anon.json"
eq "匿名详情 match 为 null" "$(py get "$TMP/anon.json" data.match)" "NULL"

echo "== 9. 联系方式：保存后清空（显式 set null，PR #19 评审） =="
cat > "$TMP/contact-set.json" <<'JSON'
{"phone":"13800000000","qq":"12345678","phoneVisible":true,"qqVisible":false}
JSON
curl -s -X PUT "$BASE/me/contact" -H "$AH" -H "Content-Type: application/json" --data-binary @"$TMP/contact-set.json" > "$TMP/contact-set-resp.json"
eq "保存联系方式 code=OK" "$(py get "$TMP/contact-set-resp.json" code)" "OK"
eq "保存后返回 phone" "$(py get "$TMP/contact-set-resp.json" data.phone)" "13800000000"

cat > "$TMP/contact-clear.json" <<'JSON'
{"phone":null,"qq":null,"phoneVisible":false,"qqVisible":false}
JSON
curl -s -X PUT "$BASE/me/contact" -H "$AH" -H "Content-Type: application/json" --data-binary @"$TMP/contact-clear.json" > "$TMP/contact-clear-resp.json"
eq "清空联系方式 code=OK" "$(py get "$TMP/contact-clear-resp.json" code)" "OK"
eq "清空后返回 phone=null" "$(py get "$TMP/contact-clear-resp.json" data.phone)" "NULL"
eq "清空后返回 qq=null" "$(py get "$TMP/contact-clear-resp.json" data.qq)" "NULL"
curl -s "$BASE/me/contact" -H "$AH" > "$TMP/contact-me.json"
eq "GET /me/contact 持久化清空 phone=null" "$(py get "$TMP/contact-me.json" data.phone)" "NULL"

echo
echo "结果：$PASS 通过 / $FAIL 失败"
[ "$FAIL" -eq 0 ] || exit 1
