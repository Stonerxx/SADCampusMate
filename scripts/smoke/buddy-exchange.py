"""Local Spring Boot + MySQL. Run with python3 scripts/smoke/buddy-exchange.py."""
import json
import os
import uuid
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = os.environ.get("BASE", "http://localhost:8080/api/v1")
tokens = {}


def call(who, path, method="GET", data=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if who in tokens:
        headers["Authorization"] = "Bearer " + tokens[who]
    elif who:
        headers["X-DEV-OPENID"] = "exchange-" + uuid.uuid4().hex
    body = None if data is None else json.dumps(data).encode()
    try:
        response = urlopen(Request(base + path, body, headers, method=method), timeout=10)
    except HTTPError as exc:
        response = exc
    with response:
        result = json.load(response)
        if expected is None:
            return response.status
        assert response.status == expected, (method, path, response.status, result["code"])
        return result.get("data")


def profile(who, qq):
    call(who, "/me/contact", "PUT", dict(qq=qq, phone="13800000000", phoneVisible=False, qqVisible=False))


for user in "ABC":
    tokens[user] = call(user, "/auth/login", "POST")["accessToken"]
profile("B", "12345678")
post = call("A", "/buddy-posts", "POST", dict(category="STUDY", description="一起调试微信 WebView 页面吗？"))
thread = "/buddy-posts/" + str(post["id"])
records = "/buddy-exchanges"
request = dict(channel="QQ", message="周末方便一起讨论吗？")


def latest(who):
    return call(who, records + "?postId=" + str(post["id"]))["items"][0]


call(None, records, expected=401)
call("C", thread + "/contact", "POST", request, 400)
call("B", thread + "/contact", "POST", dict(request, channel="OTHER"), 400)
for sample in ["QQ号码：12345678", "微信 ID：demo_123", "加我微信，demo_123"]:
    call("B", thread + "/contact", "POST", dict(request, message=sample), 400)
assert not call("A", records)["items"]
with ThreadPoolExecutor(2) as pool:
    results = pool.map(lambda _: call("B", thread + "/contact", "POST", request, None), range(2))
    assert sorted(results) == [200, 409]
incoming = latest("A")
assert incoming["incoming"] and not latest("B")["incoming"]
assert not call("C", records)["items"]
path = records + "/" + str(incoming["id"])
assert incoming["status"] == "PENDING"
notifications = call("A", "/messages")["items"]
assert len(notifications) == 1 and notifications[0]["payload"]["exchangeId"] == incoming["id"]
assert "12345678" not in json.dumps([notifications, incoming, call("C", thread)])
msg = "/messages/" + str(notifications[0]["id"])
call("A", msg + "/read", "POST")
call("A", msg, "DELETE")
for actor in "AB":
    call(actor, path + "/contact", expected=403)
for actor in "BC":
    call(actor, path + "/accept", "POST", {"channel": "QQ"}, 403)
call("A", path + "/accept", "POST", {"channel": "QQ"}, 400)
profile("A", "87654321")
call("A", path + "/accept", "POST", {"channel": "PHONE"}, 400)
call("A", path + "/accept", "POST", {"channel": "QQ"})
call("A", path + "/reject", "POST", expected=409)
call("C", path + "/contact", expected=403)
call("C", path + "/revoke", "POST", expected=403)
for who, qq in [("A", "12345678"), ("B", "87654321")]:
    peer = call(who, path + "/contact")
    assert peer["qq"] == qq and not peer.get("phone")
print("PASS consent, concurrency, deleted notification, field isolation, third-party rejection")
profile("B", "12345679")
call("A", path + "/contact", expected=403)
assert latest("B")["status"] == "REVOKED"
for action in ["reject", "revoke", "accept"]:
    call("B", thread + "/contact", "POST", request)
    current = records + "/" + str(latest("B")["id"])
    if action == "accept":
        call("A", current + "/accept", "POST", {"channel": "QQ"})
        call("B", current + "/revoke", "POST")
    else:
        call("A" if action == "reject" else "B", current + "/" + action, "POST")
    call("A", current + "/contact", expected=403)
call("B", thread + "/contact", "POST", dict(request, channel="PHONE"))
accepted = records + "/" + str(latest("B")["id"])
call("A", accepted + "/accept", "POST", {"channel": "PHONE"})
profile("C", "55555555")
call("C", thread + "/contact", "POST", request)
pending = records + "/" + str(latest("C")["id"])
call("A", thread + "/close", "POST")
call("A", pending + "/accept", "POST", {"channel": "QQ"}, 409)
assert latest("C")["status"] == "REVOKED"
peer = call("B", accepted + "/contact")
assert peer["phone"] and not peer.get("qq")
call("A", accepted + "/revoke", "POST")
call("B", accepted + "/contact", expected=403)
print("PASS number changes, rejection, withdrawal, stop sharing, post closure")
