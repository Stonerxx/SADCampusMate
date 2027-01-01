# 02 状态机与并发（P0）

> 状态：Draft v0.1 · 2026-12-13 · 关联 SRS v1.3（需求基线 v1.2 + 插图）图 5-6、BR-23~25
> 原则：状态只增不改；"失效"是终态，不物理删除；所有写操作可幂等重试。

---

## 1. 总览

| 状态机 | 枚举 | 对应表 |
|---|---|---|
| 招募帖 | `RECRUITING/PAUSED/FILLED/CLOSED/EXPIRED` | `team_post.status` |
| 求组帖 | `ACTIVE/PAUSED/CLOSED/EXPIRED` | `seek_post.status` |
| 申请 | `PENDING/APPROVED/REJECTED/INVALIDATED/WITHDRAWN` | `application.status` |
| 邀请 | `PENDING/ACCEPTED/REJECTED/INVALIDATED/WITHDRAWN` | `invitation.status` |
| 成员关系 | `ACTIVE/ENDED` | `membership.status` |
| 搭子帖 | `OPEN/CLOSED` | `buddy_post.status`（V5 新增，MVP） |

`PENDING` 是唯一"可操作"状态；`INVALIDATED` 是系统批量失效的结果，和用户主动 `REJECTED` 区分，便于统计与文案。

---

## 2. 招募帖状态机

```mermaid
stateDiagram-v2
    state "正在寻找 RECRUITING" as RECRUITING
    state "暂停 PAUSED" as PAUSED
    state "已找到 FILLED" as FILLED
    state "已关闭 CLOSED" as CLOSED
    state "已过期 EXPIRED" as EXPIRED

    [*] --> RECRUITING : 发布
    RECRUITING --> PAUSED : 作者暂停
    PAUSED --> RECRUITING : 作者恢复
    RECRUITING --> FILLED : 名额满（确认事务）
    RECRUITING --> CLOSED : 作者关闭（保留成员）
    PAUSED --> CLOSED : 作者关闭（保留成员）
    FILLED --> CLOSED : 发起者结束组队（解散）
    FILLED --> RECRUITING : 成员退出且未满
    RECRUITING --> EXPIRED : 定时任务到期
    PAUSED --> EXPIRED : 定时任务到期
    CLOSED --> RECRUITING : 重新打开（团队仍在）
    EXPIRED --> RECRUITING : 重新发布（保留团队）
```

### 2.1 转换表

| From | 事件 | 守卫 | To | 副作用 |
|---|---|---|---|---|
| — | 发布 | 课程有效；`2≤capacity≤20`；`deadline≤expires_at` | `RECRUITING` | 插入发起者 `membership(INITIATOR, ACTIVE)`；`member_count=1` |
| `RECRUITING` | 暂停 | 作者 | `PAUSED` | 停止新申请/邀请；停止审批/接受；**不失效**待处理项 |
| `PAUSED` | 恢复 | 作者；未到期 | `RECRUITING` | 待处理项恢复可操作 |
| `RECRUITING` | 满员 | `member_count == capacity` | `FILLED` | 同事务 BR-23：其余 PENDING 申请/邀请置 `INVALIDATED` 并通知 |
| `RECRUITING` | 关闭招募 | 作者 | `CLOSED` | 所有 PENDING 申请/邀请 `INVALIDATED`；**保留 ACTIVE membership**；`member_count` 不变；通知 |
| `PAUSED` | 关闭招募 | 作者 | `CLOSED` | 同上 |
| `FILLED` | 结束组队（解散） | 发起者 | `CLOSED` | 所有 `membership` 置 `ENDED`；`member_count=0`；通知相关人员 |
| `FILLED` | 成员退出 | 任意 ACTIVE 成员（非发起者）；退出后未满 | `RECRUITING` | 该 membership `ENDED`；`member_count-1`；通知发起者 |
| `RECRUITING` | 到期 | `now >= expires_at`（定时任务） | `EXPIRED` | PENDING 申请/邀请 `INVALIDATED`；通知 |
| `PAUSED` | 到期 | 同上 | `EXPIRED` | 同上 |
| `CLOSED` | 重新打开 | 作者；未到期；`0 < member_count < capacity`（团队仍在） | `RECRUITING` | 保留现有 membership；不新建成员；`member_count` 不变 |
| `EXPIRED` | 重新发布 | 作者；`member_count>0`（团队仍在） | `RECRUITING` | 重设 `deadline`、`expires_at`；保留 ACTIVE membership；失效残留 PENDING；旧失效项不恢复 |

### 2.2 关键规则

- **`FILLED` 不因到期转为 `EXPIRED`**：已组好的队不应因为帖子有效期到了而"过期"；到期任务只处理 `RECRUITING/PAUSED`。
- **"已截止但未过期"不是状态**：`deadline` 过后、`expires_at` 之前，帖子仍是 `RECRUITING`，但 `canApply=false`，UI 显示"已截止"。审批仍可进行（申请在截止前提交），直到 `expires_at`。这样不新增枚举，也符合 UC-09 的"未截止"前置。
- **暂停语义**：`PAUSED` 停止新申请/邀请、停止审批/接受；待处理项保留，恢复后可继续。避免"暂停期间突然满员"的歧义。
- **关闭 ≠ 解散**：`close` 只停止招募，已有 ACTIVE 成员保留、联系方式继续可见；`end` 才解散团队、结束所有 membership、收回联系方式。`reopen` 只在团队仍在（`member_count>0`）时可用；已解散的帖子不能 reopen，只能新建帖子。
- **关闭/过期不复活待处理项**：`CLOSED/EXPIRED` 的待处理项已失效，重新打开/重新发布不会恢复；需要重新申请/邀请。
- **重新发布是重置同一帖子**：保留 ACTIVE 团队与历史，只重设截止/有效期；旧 PENDING 已失效，不恢复；若团队已解散（`member_count=0`）则不能重置，需新建帖子。
- **到期只下架帖子，不自动解散团队**：`EXPIRED` 后 ACTIVE membership 保留，联系方式仍可见；作者可重新发布或结束组队。

---

## 3. 求组帖状态机

```mermaid
stateDiagram-v2
    state "有效 ACTIVE" as ACTIVE
    state "暂停 PAUSED" as PAUSED
    state "已关闭 CLOSED" as CLOSED
    state "已过期 EXPIRED" as EXPIRED

    [*] --> ACTIVE : 发布
    ACTIVE --> PAUSED : 作者暂停
    PAUSED --> ACTIVE : 作者恢复
    ACTIVE --> CLOSED : 作者关闭
    PAUSED --> CLOSED : 作者关闭
    ACTIVE --> EXPIRED : 定时任务到期
    PAUSED --> EXPIRED : 定时任务到期
    CLOSED --> ACTIVE : 重新打开（未到期）
    EXPIRED --> ACTIVE : 重新发布（重置同一帖）
```

| From | 事件 | 守卫 | To | 副作用 |
|---|---|---|---|---|
| — | 发布 | 目标课程有效；技能 ≥1；`time_slots` ≥1；有效期 7/15/30 天 | `ACTIVE` | 写入 `post_skill` |
| `ACTIVE` | 暂停 | 作者 | `PAUSED` | 停止被邀请；已发出的 PENDING 邀请仍可处理（见下） |
| `PAUSED` | 恢复 | 作者；未到期 | `ACTIVE` | 可被邀请 |
| `ACTIVE` | 关闭 | 作者 | `CLOSED` | 停止被邀请；已发出的 PENDING 邀请不自动失效 |
| `PAUSED` | 关闭 | 作者 | `CLOSED` | 同上 |
| `ACTIVE` | 到期 | 定时任务 | `EXPIRED` | 已发出的 PENDING 邀请不自动失效 |
| `PAUSED` | 到期 | 定时任务 | `EXPIRED` | 同上 |
| `CLOSED` | 重新打开 | 作者；未到期 | `ACTIVE` | — |
| `EXPIRED` | 重新发布 | 作者 | `ACTIVE` | 重设 `expires_at`；保留内容；已发出的 PENDING 邀请仍可处理 |

### 3.1 求组帖与邀请的关系

- `accept_invitation=false` 只阻止**新邀请**；已发出的 PENDING 邀请仍可接受/拒绝。否则邀请方会陷入"发出后对方一关开关就卡住"的状态。
- 求组帖 `PAUSED/CLOSED/EXPIRED` 后，已发出的 PENDING 邀请不自动失效；接受时只校验邀请本身和招募帖状态，不要求求组帖仍为 `ACTIVE`。这是为了不让"双方已谈好、临门一脚关帖"导致流程断裂。如果团队希望更严格，可改为邀请创建时快照、接受时校验快照，见 D19。
- 学生被确认加入团队后，不自动关闭其求组帖；由用户手动关闭（或后续版本做"同课程自动标记已找到"）。

---

## 4. 申请状态机

```mermaid
stateDiagram-v2
    state "待处理 PENDING" as PENDING
    state "已通过 APPROVED" as APPROVED
    state "已拒绝 REJECTED" as REJECTED
    state "已失效 INVALIDATED" as INVALIDATED
    state "已撤回 WITHDRAWN" as WITHDRAWN

    [*] --> PENDING : 提交申请
    PENDING --> APPROVED : 发起者通过
    PENDING --> REJECTED : 发起者拒绝
    PENDING --> INVALIDATED : 帖子满/关闭/过期；BR-24
    PENDING --> WITHDRAWN : 申请人撤回（P1）
    APPROVED --> [*]
    REJECTED --> [*]
    INVALIDATED --> [*]
    WITHDRAWN --> [*]
```

| From | 事件 | 守卫 | To | 副作用 |
|---|---|---|---|---|
| — | 申请 | 登录；非作者；非成员；帖子 `RECRUITING`；`now<deadline`；未满；无 PENDING 申请；无 PENDING 邀请（BR-24） | `PENDING` | 插入申请；插入消息给发起者 |
| `PENDING` | 通过 | 发起者；帖子 `RECRUITING`；未满；未过期；未暂停 | `APPROVED` | 插入 `membership(ACTIVE)`；`member_count+1`；失效同帖该申请人的 PENDING 邀请（BR-24）；若满→`FILLED`+BR-23；通知双方 |
| `PENDING` | 拒绝 | 发起者；帖子未关闭/过期 | `REJECTED` | 通知申请人 |
| `PENDING` | 失效 | 帖子 `CLOSED/EXPIRED`；或 BR-23 满员；或 BR-24 对方流程确认 | `INVALIDATED` | 记录 `invalid_reason`；通知申请人 |
| `PENDING` | 撤回 | 申请人（P1） | `WITHDRAWN` | 通知发起者（可选） |

### 4.1 通过时的并发控制

```text
BEGIN;
SELECT * FROM team_post WHERE id=? FOR UPDATE;
  -- 校验 status='RECRUITING' AND member_count < capacity
  -- 校验 application.status='PENDING'
UPDATE application SET status='APPROVED', decided_by=?, decided_at=NOW(3)
  WHERE id=? AND status='PENDING';
INSERT INTO membership(...) VALUES (...);
UPDATE team_post SET member_count=member_count+1, version=version+1 WHERE id=?;
  -- 若 member_count == capacity:
  --   UPDATE team_post SET status='FILLED'
  --   UPDATE application/invitation SET status='INVALIDATED'
  --     WHERE team_post_id=? AND status='PENDING' AND id<>?;
INSERT INTO message(...);
COMMIT;
```

- 行锁保证"名额校验—插入成员—计数"原子；唯一索引 `uk_member_active` 防重复成员。
- `UPDATE ... WHERE status='PENDING'` 保证重复点击只有一次生效；第二次影响 0 行，返回 409/当前状态。
- 事务隔离用 MySQL 默认 `REPEATABLE READ`；`FOR UPDATE` 已足够。不要在事务里调 LLM/微信接口。

---

## 5. 邀请状态机

```mermaid
stateDiagram-v2
    state "待处理 PENDING" as PENDING
    state "已接受 ACCEPTED" as ACCEPTED
    state "已拒绝 REJECTED" as REJECTED
    state "已失效 INVALIDATED" as INVALIDATED
    state "已撤回 WITHDRAWN" as WITHDRAWN

    [*] --> PENDING : 发出邀请
    PENDING --> ACCEPTED : 学生接受
    PENDING --> REJECTED : 学生拒绝
    PENDING --> INVALIDATED : 帖子满/关闭/过期；BR-24
    PENDING --> WITHDRAWN : 发起者撤回（P1）
    ACCEPTED --> [*]
    REJECTED --> [*]
    INVALIDATED --> [*]
    WITHDRAWN --> [*]
```

| From | 事件 | 守卫 | To | 副作用 |
|---|---|---|---|---|
| — | 邀请 | 发起者；帖子 `RECRUITING`；`now<deadline`；未满；被邀请人有 `ACTIVE` 求组帖且 `accept_invitation=true`；同课程（D19，默认）；无 PENDING 申请；无 PENDING 邀请；非成员 | `PENDING` | 插入邀请；通知被邀请人 |
| `PENDING` | 接受 | 被邀请人；帖子 `RECRUITING`；未满；未过期；未暂停 | `ACCEPTED` | 插入 `membership(ACTIVE)`；`member_count+1`；失效同帖该学生的 PENDING 申请（BR-24）；若满→`FILLED`+BR-23；通知双方 |
| `PENDING` | 拒绝 | 被邀请人；帖子未关闭/过期 | `REJECTED` | 通知发起者 |
| `PENDING` | 失效 | 帖子 `CLOSED/EXPIRED`；BR-23；BR-24 | `INVALIDATED` | 通知被邀请人 |
| `PENDING` | 撤回 | 发起者（P1） | `WITHDRAWN` | 通知被邀请人 |

接受的并发控制与 §4.1 相同，只是把 `application` 换成 `invitation`，并把"失效对方待处理项"换成"失效该学生的 PENDING 申请"。

---

## 6. 成员关系状态机

```mermaid
stateDiagram-v2
    state "在队 ACTIVE" as ACTIVE
    state "已结束 ENDED" as ENDED
    [*] --> ACTIVE : 发布（发起者）/通过/接受
    ACTIVE --> ENDED : 本人退出
    ACTIVE --> ENDED : 发起者结束组队（全员）
    ENDED --> ACTIVE : 重新加入（新行）
```

| From | 事件 | 守卫 | To | 副作用 |
|---|---|---|---|---|
| — | 发布 | 作者 | `ACTIVE` | `role=INITIATOR` |
| — | 通过/接受 | 事务校验 | `ACTIVE` | `role=MEMBER` |
| `ACTIVE` | 本人退出 | 本人；非发起者 | `ENDED` | `member_count-1`；若原 `FILLED`→`RECRUITING`；通知发起者 |
| `ACTIVE` | 发起者结束组队 | 发起者 | `ENDED`（全员） | 帖子 `CLOSED`；`member_count=0`；通知全员 |
| `ACTIVE` | 发起者本人退出 | 发起者 | `ENDED`（全员） | 帖子 `CLOSED`；`member_count=0`；通知全员 |
| `ENDED` | 重新加入 | 新申请/邀请通过 | 新行 `ACTIVE` | 不复活旧行；`uk_member_active` 允许同时存在历史行 |

### 6.1 "结束组队"的语义（D6，已定）

SRS BR-25 写"双方确认后任一方可主动结束组队；结束即刻收回联系方式展示并释放名额，帖子若未满恢复正在寻找"。本设计把它拆成三个动作，避免"关闭招募"和"解散团队"混为一谈：

1. **关闭招募（close）**：作者停止新申请/邀请；已有 ACTIVE 成员保留，联系方式继续可见；帖子 `CLOSED`，`member_count` 不变。之后可 `reopen` 恢复招募。
2. **成员退出（leave）**：普通成员结束自己的 membership，名额释放；帖子若原为 `FILLED`，回到 `RECRUITING`；其他成员不受影响；该成员的联系方式对其他人收回。
3. **发起者结束组队（end）**：发起者解散团队，所有 membership 结束，`member_count=0`，帖子 `CLOSED`；联系方式全部收回；不能 `reopen`，只能新建帖子。

已按此定稿（2026-12-13）。如果后续想改成"任一方结束 = 整队解散"，把 `leave` 改成 `end` 的 Service 逻辑即可；数据模型不用改。

---

## 7. 批量失效规则（BR-23/24）

| 触发 | 失效对象 | 通知 |
|---|---|---|
| 帖子满员（`FILLED`） | 该帖所有 `PENDING` 申请 + 邀请 | 每个被失效人一条 `*_INVALIDATED` |
| 帖子关闭（`CLOSED`） | 该帖所有 `PENDING` 申请 + 邀请 | 同上 |
| 帖子过期（`EXPIRED`） | 该帖所有 `PENDING` 申请 + 邀请 | 同上 |
| 申请通过 | 同一申请人、同一帖的 `PENDING` 邀请 | 被邀请人 |
| 邀请接受 | 同一学生、同一帖的 `PENDING` 申请 | 申请人 |
| 成员退出导致重开 | **不复活**已失效项 | — |

所有失效与消息插入在同一事务内；订阅消息在 `AFTER_COMMIT` 异步发送，失败落站内消息。

---

## 8. 幂等与并发清单

| 场景 | 处理 |
|---|---|
| 重复点击"通过" | `UPDATE ... WHERE status='PENDING'`；第二次 0 行 → 409 `INVALID_STATE_TRANSITION` |
| 两个发起者同时通过同一帖的不同申请 | 帖子行锁串行；后一个看到 `member_count==capacity` → 409 `POST_FULL` |
| 申请与邀请同时到达同一学生同一帖 | 帖子行锁串行；后一个看到对方 PENDING → 409 `PENDING_CONFLICT`（BR-24） |
| 到期任务与审批同时 | 行锁；审批先到则帖子可能 `FILLED`，任务跳过；任务先到则审批看到 `EXPIRED` → 409 |
| 成员退出与审批同时 | 行锁；按先后顺序，`member_count` 不会为负 |
| 重复到期任务 | `WHERE status IN (...) AND expires_at<=NOW()` 天然幂等；第二次 0 行 |
| 重复到期提醒 | `expiry_reminded_at IS NULL` 条件更新 |
| 重复 CSV 导入 | `course_import.file_hash` 唯一；已存在则返回上次汇总，`replayed=true` |

### 8.1 事务里不要做的事

- 不调微信订阅消息、内容安全、LLM（网络抖动会拖长事务/死锁）。
- 不发文件、不写日志大对象。
- 消息落库在事务内，推送在 `AFTER_COMMIT` 异步做。

---

## 9. 边界用例

| 场景 | 期望 |
|---|---|
| 作者申请自己的帖子 | 403 `FORBIDDEN` |
| 已是成员再次申请 | 409 `ALREADY_MEMBER` |
| 截止后申请 | 409 `POST_DEADLINE_PASSED` |
| 截止后审批（未过期） | 允许；申请在截止前提交 |
| 暂停期间审批 | 409 `POST_PAUSED`；恢复后可继续 |
| 满员后审批 | 409 `POST_FULL`；该帖其余 PENDING 已失效 |
| 被邀请人关闭求组帖后接受邀请 | 允许（邀请已发出） |
| 被邀请人关掉 `accept_invitation` 后接受旧邀请 | 允许（开关只拦新邀请） |
| 发起者退出 | 视为结束组队：帖子 `CLOSED`，全员结束，联系方式收回 |
| 普通成员退出后原帖满员 | 帖子回 `RECRUITING`，可重新申请；原失效申请不复活 |
| 关闭招募但团队仍在 | 待处理项失效；ACTIVE 成员保留、联系方式仍可见；可 reopen |
| 结束组队后 | `member_count=0`；联系方式收回；不能 reopen，只能新建帖子 |
| 重新发布 | 同一帖恢复 `RECRUITING`；新截止/有效期；保留团队；旧失效项不恢复；`member_count=0` 时 409 |
| 到期但团队仍在 | 帖子 `EXPIRED`；membership 保留；联系方式仍可见；可重新发布或结束组队 |
| 重新打开已关闭帖子 | 保留现有团队，`member_count` 不变；历史失效项不恢复；`member_count=0` 时 409 |

---

## 10. 待确认

- D15 暂停期间是否允许审批（本设计默认不允许）。
- D16 是否首版支持申请/邀请撤回（本设计默认 P1，状态机保留 `WITHDRAWN`）。
- D19 邀请是否限同课程（本设计默认限同课程）。
- D6 已定（close/leave/end），见 §6.1。

---

## 11. 搭子帖状态机（V5 新增，2026-12-29，校园搭子 MVP）

```mermaid
stateDiagram-v2
    [*] --> OPEN : 发布
    OPEN --> CLOSED : 作者关闭（约到人/取消）
    CLOSED --> [*]
```

- 只有 `OPEN`/`CLOSED` 两个状态，转换只允许作者执行；`CLOSED` 后不可重开（重新发布即可，MVP 取舍）。
- **不做过期自动流转**：搭子帖时间性强、价值衰减快，过期帖由作者自行关闭；不引入 `EXPIRED` 状态与定时任务（轻量化取舍，回应"过度设计"反馈）。
- 关帖与发起交换、接受交换按帖子行串行处理。重复关帖幂等，关帖同时终止待处理交换。
- 普通留言仅限开放帖的非作者，关闭后拒绝留言（409）。

### 11.1 搭子联系方式交换（V6）

- 留言时可选一个共享类型发起 PENDING，普通留言不授权。仅作者可同意变为 ACCEPTED 或拒绝变为 REJECTED。
- 申请人撤回、关帖时尚未同意、任一方停止已同意的交换，均进入 REVOKED。修改或删除已授权号码同步终止相关授权。关帖保留已同意的授权，便于双方后续协调。删除消息不改变授权。
- 仅 ACCEPTED 双方可按需查看对方所选类型。请求按原状态条件更新，重复或过时决策返回 409。课程队友可见开关独立。

---
