# 03 API、权限、事件与匹配（P0）

> 状态：Draft v0.1 · 2026-12-13 · 关联 SRS v1.3（需求基线 v1.2 + 插图）
> 契约冻结版本：v0；前端可据此并行开发，变更走"加字段/加接口"，不破坏旧字段。

---

## 1. API 约定

- Base path：`/api/v1`
- 鉴权：`Authorization: Bearer <accessToken>`；登录/刷新/健康检查/公开列表可匿名。
- 请求/响应：`application/json; charset=utf-8`；文件上传用 `multipart/form-data`。
- 时间：ISO-8601 带时区，如 `2026-12-20T23:59:59+08:00`；服务端按 `Asia/Shanghai` 处理。
- 分页：`page`（1 起）、`size`（默认 20，最大 50）；响应 `{ items, page, size, total, hasNext }`。
- 统一响应：

```json
{
  "code": "OK",
  "message": "success",
  "data": {},
  "traceId": "c0a8012e..."
}
```

- 错误：HTTP 状态码 + `code`；`data` 为 `null`，`message` 可直接给用户看；`traceId` 便于日志排查。
- 幂等：靠唯一索引 + 条件更新；首版不做 `Idempotency-Key` 请求头。
- 版本：`/api/v1`；新增字段向后兼容；废弃字段至少保留一个迭代。

---

## 2. 接口清单

### 2.1 认证与个人资料

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/auth/login` | 公开 | 云托管网关注入 openid；首次自动建号；返回令牌 |
| POST | `/auth/refresh` | 持 refreshToken | 轮换令牌 |
| POST | `/auth/logout` | 登录 | 撤销 refreshToken |
| GET | `/me` | 登录 | 当前用户 + 资料完整度 + 默认时段 `timeSlots` |
| PATCH | `/me` | 登录 | 改昵称/年级/专业/默认时段 `timeSlots`（**新增**，补 SRS 缺口；`timeSlots` 传 null 表示不改，空数组表示清空） |
| PUT | `/me/skills` | 登录 | 全量替换技能标签 |
| GET | `/me/contact` | 登录 | 自己的手机号/QQ + 可见开关 |
| PUT | `/me/contact` | 登录 | 改联系方式/开关 |
| GET | `/me/posts` | 登录 | 我的招募帖 + 求组帖 |
| GET | `/me/applications` | 登录 | 我发出的申请 |
| GET | `/me/invitations` | 登录 | 我收到的邀请 |

### 2.2 课程目录

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/courses` | 公开 | `q, academicYear, term, page, size` |
| GET | `/courses/{id}` | 公开 | 课程详情 |
| POST | `/admin/courses/import` | 管理员 | CSV 上传（≤2MB），返回汇总 |
| GET | `/admin/courses/imports` | 管理员 | 导入历史 |

### 2.3 招募帖

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/team-posts` | 公开 | 列表：`courseId, grade, major, skill, status, hasSlots, timeSlot, deadlineBefore, q, sort, page` |
| GET | `/team-posts/{id}` | 公开 | 详情；登录时可带 `seekPostId` 返回匹配 |
| POST | `/team-posts` | 登录 | 发布（课程必须来自目录） |
| PATCH | `/team-posts/{id}` | 作者 | 首版只允许改 `expiresAt`（延长有效期，需满足 BR-5） |
| POST | `/team-posts/{id}/pause` | 作者 | 暂停 |
| POST | `/team-posts/{id}/resume` | 作者 | 恢复 |
| POST | `/team-posts/{id}/close` | 作者 | 关闭招募（保留团队） |
| POST | `/team-posts/{id}/end` | 作者 | 结束组队/解散（收回联系方式） |
| POST | `/team-posts/{id}/reopen` | 作者 | 重新打开（团队仍在时） |
| POST | `/team-posts/{id}/republish` | 作者 | 重置为 `RECRUITING`（保留团队） |
| GET | `/team-posts/{id}/applications` | 作者 | 待处理/历史申请（不含联系方式） |
| POST | `/team-posts/{id}/applications` | 登录 | 申请加入 |
| GET | `/team-posts/{id}/invite-candidates` | 作者 | 搜索有效求组帖（同课程、开关开启） |
| POST | `/team-posts/{id}/invitations` | 作者 | 邀请学生 |
| GET | `/team-posts/{id}/invitations` | 作者 | 已发邀请 |
| GET | `/team-posts/{id}/members` | 公开 | 成员公开信息（不含联系方式） |
| GET | `/team-posts/{id}/contacts` | 该帖 ACTIVE 成员/作者 | 课程组队中返回队友手机号/QQ 的专用接口 |
| POST | `/team-posts/{id}/leave` | ACTIVE 成员 | 成员退出（BR-25，释放名额；发起者退出视为 end） |

> `keyword` 默认匹配标题、课程、角色要求（招募帖）或期望角色（求组帖）；**不匹配简介/自我介绍**，技能用 `skill` 参数过滤（后端实现口径）。`timeSlot`（单个时间片，如 `MON_EVENING`）在 `/team-posts` 与 `/seek-posts` 均支持。

### 2.4 求组帖

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/seek-posts` | 公开 | 列表：`courseId, grade, major, skill, expectedRole, timeSlot, acceptInvitation, q, sort`；作者视角可带 `teamPostId` 返回匹配 |
| GET | `/seek-posts/{id}` | 公开 | 详情；可带 `teamPostId` |
| POST | `/seek-posts` | 登录 | 发布（**新增** `targetCourseId`、`timeSlots`） |
| PATCH | `/seek-posts/{id}` | 作者 | 编辑/调整有效期/开关 |
| POST | `/seek-posts/{id}/pause` | 作者 | 暂停 |
| POST | `/seek-posts/{id}/resume` | 作者 | 恢复 |
| POST | `/seek-posts/{id}/close` | 作者 | 关闭 |
| POST | `/seek-posts/{id}/reopen` | 作者 | 重新打开 |
| POST | `/seek-posts/{id}/republish` | 作者 | 重置为 `ACTIVE`（同一帖） |
| POST | `/seek-posts/{id}/polish` | 作者 | AI 润色（建议，不写入） |

### 2.5 申请与邀请操作

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/applications/{id}` | 申请人/作者/管理员 | 单条详情（不含联系方式） |
| POST | `/applications/{id}/approve` | 帖子作者 | 通过（名额事务） |
| POST | `/applications/{id}/reject` | 帖子作者 | 拒绝 |
| POST | `/applications/{id}/withdraw` | 申请人 | 撤回（P1） |
| GET | `/invitations/{id}` | 邀请人/被邀请人 | 单条详情 |
| POST | `/invitations/{id}/accept` | 被邀请人 | 接受（名额事务） |
| POST | `/invitations/{id}/reject` | 被邀请人 | 拒绝 |
| POST | `/invitations/{id}/withdraw` | 邀请人 | 撤回（P1） |

### 2.6 消息、订阅、AI、内部任务

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/messages` | 登录 | `unreadOnly, page, size`；按时间倒序 |
| GET | `/messages/unread-count` | 登录 | 未读数 |
| POST | `/messages/{id}/read` | 本人 | 标记已读 |
| POST | `/messages/read-all` | 登录 | 全部已读 |
| DELETE | `/messages/{id}` | 本人 | 移除单条已读消息（未读 409，只删消息副本不动业务记录） |
| POST | `/notifications/subscribe` | 登录 | 客户端授权后上报模板 ID + 次数 |
| GET | `/notifications/settings` | 登录 | 各模板剩余授权次数 |
| POST | `/ai/polish` | 登录 | 润色；10 次/日/人 |
| POST | `/ai/match-reason` | 登录 | 推荐理由；30 次/日/人 |
| POST | `/internal/jobs/expire-posts` | 定时任务 | `X-JOB-TOKEN` |
| POST | `/internal/jobs/expiry-reminders` | 定时任务 | `X-JOB-TOKEN` |
| POST | `/internal/jobs/cleanup` | 定时任务 | `X-JOB-TOKEN` |
| GET | `/health` | 公开 | 健康检查 |

> `report`（举报）、`admin/stats`、`admin/audit-logs` 首版不排期；如果要保留举报，见 D13，需要补 FR/UC 与接口。

### 2.7 实现增量（2026-12-17，向后兼容）

- 帖子列表接口同时接受 `q` 与 `keyword`（前端 Mock 历史参数名，服务端兼容）。
- `GET /seek-posts` 新增可选 `status` 参数（默认 `ACTIVE`，与 `/team-posts` 对齐）。
- `POST /seek-posts/{id}/republish` 用 query 参数 `validityDays`（7/15/30）重设有效期。

### 2.8 实现增量（2026-12-18，AI 切片）

- `POST /ai/polish`：请求 `{ text }`（≤500 字，仅用户草稿）；响应 `{ suggestion, source }`，`source ∈ LLM | MOCK`。建议不写入（AI-AUT）。
- `POST /seek-posts/{id}/polish`：仅作者，请求/响应同上；帖子 id 只做归属校验。
- `POST /ai/match-reason`：请求 `{ teamPostId, seekPostId? }`；响应 `{ reason, reasonSource }`，`reasonSource ∈ LLM | TEMPLATE`。与详情页同口径取 facts（`seekPostId` 必须本人，不传则按个人资料简化匹配）；无正向事实时直接模板，不调 LLM。
- 配额（§9 一致）：POLISH 10 次/日/人、MATCH_REASON 30 次/日/人；`ai_usage` 按天计数 + `GET_LOCK` 命名锁防并发超发；超限 429 `RATE_LIMITED`。
- 缓存：`ai_cache` 按场景和输入生成缓存键，润色缓存键也包含系统提示词和模型标识。TTL 24h，**缓存命中不计量、不占配额**（AI-LAT-2）。
- 模式（`app.ai.mock`）：`true`（默认）完全离线——润色返回清理稿（`source=MOCK`）、推荐理由返回模板句式（`reasonSource=TEMPLATE`），仍完整走配额/缓存/计量链路，适合本地与演示；`false` 走 OpenAI 兼容 `chat/completions`（`AI_BASE_URL`/`AI_API_KEY`/`AI_MODEL`），超时 `AI_TIMEOUT`（默认 3s，AI-LAT-1）。
- 降级（AI-LAT-3）：推荐理由 LLM 失败 → 模板文案（`TEMPLATE`）；润色无模板可降 → 503 `LLM_UNAVAILABLE`。
- 润色目标：按求组意向与期望分工、技能与实践经历、可投入时间的顺序合并同类信息，未提及的内容跳过。用第一人称区分实际经历与意愿，保留能力程度、技术术语、数字和时间限制。冗长草稿建议精简至原文的 60%～80%，优先保留有效信息，短稿不强制压缩。仅返回建议正文。
- 隐私：只发送用户草稿与匿名化匹配事实（AI-PRI-1）；提示词固定模板（AI-PRI-2）；日志不含请求/响应内容（AI-PRI-3）。
- 隐私修正（2026-12-21，POC 语料 P05 审查发现）：润色发送前对联系方式**打码**（手机号/QQ/微信/邮箱 → `【已隐藏联系方式N】`），缓存 key/内容均为打码版，输出按请求方原文**恢复**；LLM 永不见原文联系方式（`AiService.maskContacts`/`restoreContacts`）。
- 回填前核对占位符的编号和出现次数，允许调整顺序。占位符缺失、重复或编号变化时按润色失败处理，保留用户草稿。

### 2.9 实现增量（2026-12-18，订阅消息切片）

- `POST /notifications/subscribe`：请求 `{ templates: [{ code, count }] }`，`code ∈ T1–T5`，`count` 1–3；服务端 `user_subscription.remaining_count` 累加（upsert 幂等）。
- `GET /notifications/settings`：返回 5 个模板的 `{ code, templateId, remainingCount }`；`templateId` 来自配置 `WX_TEMPLATE_*`（未配置为 null）；消息中心「接收通知」据此对剩余 0 的模板重新授权（§7.3）。
- 推送时机：站内消息落库后、**业务事务提交后**触发（afterCommit），不阻塞业务事务（§7.2、P-7）。
- 推送收敛：`PENDING → SENT`（成功，`remaining_count--` 条件更新防超扣）/ `FAILED`（微信调用失败，`push_attempts+1`，重试最多 3 次指数退避由切片③任务复用 `NotificationPushService.attemptPush`）/ `SKIPPED`（模板未配置、无授权或次数用尽；站内消息仍可见，BR-18）。
- 模式：`WX_MOCK=true`（默认）不访问网络视为发送成功，完整走「扣减 + SENT」链路，适合本地与演示；`false` 走真实 `subscribe/send`（`WX_APPID`/`WX_SECRET`，access_token 内存缓存提前 60s 过期）。
- 内容与隐私：推送内容仅标题/正文（thing1/thing2），不含手机号/QQ/openid（BR-19）；跳转 `pages/post-detail/post-detail?teamPostId|seekPostId=…`；字段名以公众平台实际模板为准，联调时调整。

### 2.10 实现增量（2026-12-18，定时任务/CSV 导入/限流/内容安全切片）

- 内部任务（`X-JOB-TOKEN` 头，配置 `JOB_TOKEN`；令牌错误 403；全部幂等可重复触发，R-2）：
  - `POST /internal/jobs/expire-posts` → `{teamPosts, seekPosts}`：过期流转 EXPIRED；招募帖同时失效待处理申请/邀请并通知（BR-23），求组帖不失效已发邀请（02 §3.1）。
  - `POST /internal/jobs/expiry-reminders` → 24h 内到期且未提醒的帖子 → POST_EXPIRING 消息（`expiry_reminded_at` 条件更新幂等）。
  - `POST /internal/jobs/cleanup` → 过期 ai_cache / 30 天已读消息（未读保留，UC-19 A4）/ 过期或撤销超 7 天会话。
  - `POST /internal/jobs/retry-pushes`（§7.2 重试落地，新增）→ FAILED 且 attempts<3，指数退避 5min/30min，复用 `NotificationPushService.attemptPush`。
- 管理员 CSV（§2.2）：`POST /admin/courses/import`（multipart ≤2MB，ADMIN_OPENIDS 白名单）；列 = 课程代码,课程名称,学年,学期[,目标年级,目标专业]，首行表头可选；BR-21 文件内去重 + 目录唯一键双重兜底；BR-22 file_hash 幂等（重传返回原汇总）；逐行容错，错误行给出行号与原因。`GET /admin/courses/imports` 历史分页。
- 限流（§9 落地，Caffeine 固定窗口，超限 429 + Retry-After）：登录 20/min、发帖 5/min、申请/邀请 10/min、管理员导入 3/h、GET 列表类 120/min；身份维度登录用户 > IP（生产登录请求匿名走 IP；local 下 `X-DEV-OPENID` 会先认证，登录限流按用户维度）；`/internal/**` 与 `/health` 不拦截；AI 的每日 10/30 仍由 `ai_usage` 实现。
- 内容安全（§10 落地）：`mode=wechat` 真实调用 `wxa/msg_sec_check`（v1），errcode 87014 → 422 `CONTENT_BLOCKED`；网络/额度/权限失败按 fail-open（D18）放行+告警，`fail-open=false` 时 502；access_token 与订阅推送共用内存缓存（提前 60s 过期）；检查在业务方法开头、任何 DB 写入前执行（不持行锁）。

### 2.11 实现增量（2026-12-26，前端 #7/#8 联调缺口补丁）

- `GET /team-posts` 新增 `timeSlot` 筛选（JSON 数组包含匹配，与 `/seek-posts` 同口径；格式非法 400）。
- `GET/PATCH /me` 新增 `timeSlots`（个人默认可用时段）：`user.time_slots` 列（Flyway V3）；PATCH 传 null=不改、空数组=清空、非法格式 400；发布新帖可预填，不覆盖已有帖子。
- `ApplicationDTO` 新增 `match`（UC-10 匹配度）：申请审核列表/详情返回与首页/详情/推荐理由同口径的 `MatchDTO`；同时修复申请人技能批量加载（此前恒为空数组，PR #7 指出）。
- `MatchDTO` 新增 `source ∈ SEEK_POST | PROFILE` 与 `maxScore`（该来源下理论满分：100 / 35（无默认时段）/ 50（有默认时段））；`PostSummaryDTO` 新增 `matchSource`/`matchMax`（与 `matchScore` 同生共死）。
- 匹配来源统一（§8.4 落地，PR #7 三方确认口径）：学生看团队方向（首页列表/详情/推荐理由/申请审核）一律按「本人指定求组帖 → 本人最近有效同课程求组帖 → 个人资料」取数；课程/角色只来自求组帖，年级/专业只来自个人资料，技能/时间优先求组帖、缺失用个人默认值，时段不合并。
- 分数解释补全（§8.2）：`facts` 补列 `FRESHNESS`，明细合计恒等于总分；角色维度区分「未填写（信息不足）」与「填写后不匹配」。
- `DELETE /messages/{id}`：仅本人、仅已读（未读 409 `INVALID_STATE_TRANSITION`）；只删消息副本，申请/邀请等业务记录不受影响。

### 2.12 实现增量（2026-12-29，答辩反馈整改：表精简 + 校园搭子）

**数据库轻量化（17 → 13 表，Flyway V4）**：`user_contact` 并入 `user`（phone/qq/phone_visible/qq_visible 列）、`user_skill` 并入 `user.skills`（JSON 列）、`post_skill` 并入 `team_post.skills` / `seek_post.skills`（JSON 列）、删除无引用的 `audit_log`。**API 契约零变化**（skills/contacts 仍为 JSON 数组），前端无需改动；技能筛选与 timeSlot 筛选同口径（JSON 数组文本包含匹配）。

**校园搭子 MVP（Flyway V5，单表 `buddy_post`）**：

| 接口 | 说明 |
|---|---|
| `POST /buddy-posts` | 发布搭子帖：`category ∈ MEAL/STUDY/SPORT/RIDE/SHOPPING/OTHER`、`description`（≤500，过内容安全）、`place`、`meetTime`（可选，须晚于当前）、`capacity`（可选 2–20，空=不限） |
| `GET /buddy-posts` | 搭子广场（匿名可看）：`category`/`status`（默认 OPEN）/`q`（匹配 description/place）筛选，分页（size ≤50） |
| `GET /buddy-posts/{id}` | 详情（匿名可看，含 `isAuthor`） |
| `POST /buddy-posts/{id}/contact` | 登录；感兴趣者私信作者（`message` ≤200，过内容安全）：落一条 `BUDDY_CONTACT` 站内消息给作者；仅 OPEN 帖、非作者本人；不推送订阅消息 |
| `POST /buddy-posts/{id}/close` | 仅作者；OPEN → CLOSED（幂等，已关闭直接返回详情） |

**V6 可选交换**（均需登录，课程组队权限保持不变）

| 请求 | 约束 |
|---|---|
| `POST /buddy-posts/{id}/contact` | 原留言请求可选 `channel` 为 PHONE 或 QQ。填写时本人须有该号码，事务内创建交换和一条通知。已有待处理或共享记录则返回 409。 |
| `GET /buddy-exchanges` | 仅本人参与的交换，支持 page、size、postId、id，含对方昵称、帖子摘要、共享类型、状态，不含号码。 |
| `POST /buddy-exchanges/{id}/accept` | 仅作者，须明确提交与申请一致的 channel 并已填写对应号码。 |
| `POST /buddy-exchanges/{id}/reject` | 仅作者拒绝待处理申请。 |
| `POST /buddy-exchanges/{id}/revoke` | 申请人撤回待处理申请或任一方停止共享。 |
| `GET /buddy-exchanges/{id}/contact` | 仅已同意的双方经 ContactService 读取对方此次授权的单项，其他人 403。详情、消息、列表和持久缓存均不带号码。 |

`BUDDY_EXCHANGE` 站内消息只携带业务 ID 和提示，删除不影响授权。号码更改后原授权失效。个人资料里的可见开关只用于课程队友。关帖规则见 02 §11.1。

搭子帖正文、地点和留言不得包含联系方式（BR-19）。服务端在通用内容审核前独立校验常见手机号、带标识的 QQ 和微信号，兼容全角、空格与常见分隔符。命中时返回 HTTP 400 `VALIDATION_ERROR`，不写入帖子或消息。此规则在内容审核为 Mock 时同样生效。

搭子关系由双方线下确认，联系方式交换不产生组队成员关系。搭子帖不产生订阅事件，无过期自动流转，由作者主动关帖。作者公开信息沿用 `PublicUserDTO`（SEC-3）。小程序在本机按环境、账号和帖子记录留言成功标记，允许再次留言，不代表作者已读或确认参加。

---

## 3. 关键请求/响应示例

### 3.1 登录

```http
POST /api/v1/auth/login
```

```json
{
  "code": "OK",
  "data": {
    "accessToken": "eyJhbGciOi...",
    "refreshToken": "rt_7f3c...",
    "expiresIn": 7200,
    "user": {
      "id": 1,
      "nickname": "微信用户3f2a",
      "role": "STUDENT",
      "grade": null,
      "major": null,
      "skills": [],
      "profileCompleted": false
    }
  }
}
```

### 3.2 发布招募帖

```http
POST /api/v1/team-posts
Authorization: Bearer ...
```

```json
{
  "courseId": 12,
  "title": "数据库课程设计找后端",
  "description": "已有前端和文档，缺一名熟悉 Spring Boot 的同学",
  "capacity": 4,
  "roleRequirements": "后端 1 人，了解 MySQL 事务与索引",
  "skills": ["Java", "Spring Boot", "MySQL"],
  "timeSlots": ["MON_EVENING", "WED_EVENING", "SAT_AM"],
  "location": "图书馆 3 楼",
  "deadline": "2026-12-20T23:59:59+08:00",
  "validityDays": 15
}
```

```json
{
  "code": "OK",
  "data": {
    "id": 101,
    "status": "RECRUITING",
    "memberCount": 1,
    "capacity": 4,
    "expiresAt": "2026-12-28T16:30:00+08:00"
  }
}
```

### 3.3 申请

```http
POST /api/v1/team-posts/101/applications
```

```json
{ "reason": "做过两次课程项目，熟悉 Spring Boot 和 MySQL", "expectedRole": "后端" }
```

失败示例：

```json
{ "code": "POST_FULL", "message": "该团队名额已满", "data": null, "traceId": "..." }
```

### 3.4 通过申请

```http
POST /api/v1/applications/9001/approve
```

```json
{
  "code": "OK",
  "data": {
    "application": { "id": 9001, "status": "APPROVED" },
    "membership": { "id": 501, "role": "MEMBER", "status": "ACTIVE" },
    "post": { "id": 101, "status": "RECRUITING", "memberCount": 2 }
  }
}
```

### 3.5 课程组队联系方式（搭子交换见 §2.12）

```http
GET /api/v1/team-posts/101/contacts
```

```json
{
  "code": "OK",
  "data": {
    "members": [
      { "userId": 1, "nickname": "张弛", "role": "INITIATOR", "phone": "138****1234", "qq": null },
      { "userId": 2, "nickname": "李雨桐", "role": "MEMBER", "phone": null, "qq": "12345678" }
    ]
  }
}
```

> 真实返回值是完整号码，这里仅示意。`phone`/`qq` 为 `null` 表示对方未公开或未填写；全隐藏时 `data.members[].phone/qq` 均为 `null`，并返回 `contactStatus=NOT_SHARED`。

### 3.6 匹配详情

```json
{
  "match": {
    "score": 82,
    "facts": [
      { "code": "COURSE_SAME", "weight": 30, "detail": "目标课程相同" },
      { "code": "SKILL_OVERLAP", "weight": 19, "detail": "技能匹配 3/4" },
      { "code": "ROLE_MATCH", "weight": 20, "detail": "期望角色与团队需求一致" },
      { "code": "TIME_OVERLAP", "weight": 13, "detail": "可用时间有 2 个交集" }
    ],
    "reason": "你们目标课程相同，你的 Java、MySQL 和 Spring Boot 技能符合团队 3/4 项要求，期望角色也一致。",
    "reasonSource": "LLM"
  }
}
```

### 3.7 消息

```json
{
  "items": [
    {
      "id": 3001,
      "type": "APPLICATION_CREATED",
      "title": "收到新的加入申请",
      "content": "李雨桐申请加入《数据库课程设计找后端》",
      "payload": { "teamPostId": 101, "applicationId": 9001 },
      "isRead": false,
      "createdAt": "2026-12-13T16:40:00+08:00"
    }
  ],
  "page": 1,
  "size": 20,
  "total": 1,
  "hasNext": false
}
```

---

## 4. 权限矩阵

角色：`GUEST`（未登录）、`STUDENT`（与资源无关）、`INITIATOR`（该帖作者）、`MEMBER`（该帖 ACTIVE 成员）、`ADMIN`。

| 资源/动作 | GUEST | STUDENT | INITIATOR | MEMBER | ADMIN |
|---|---|---|---|---|---|
| 浏览课程目录 | ✅ | ✅ | ✅ | ✅ | ✅ |
| 浏览帖子列表/公开详情 | ✅ | ✅ | ✅ | ✅ | ✅ |
| 查看联系方式（同一帖） | ❌ | ❌ | ✅ | ✅ | ❌ |
| 发布招募帖/求组帖 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 申请加入 | ❌ | ✅（非作者/非成员） | ❌ | ❌ | ✅ |
| 查看申请列表 | ❌ | ❌ | ✅ | ❌ | ❌ |
| 通过/拒绝申请 | ❌ | ❌ | ✅ | ❌ | ❌ |
| 邀请学生 | ❌ | ❌ | ✅ | ❌ | ❌ |
| 接受/拒绝邀请 | ❌ | ✅（被邀请人） | ❌ | ❌ | ❌ |
| 暂停/关闭招募/重开帖子 | ❌ | ❌ | ✅ | ❌ | ❌ |
| 结束组队（解散） | ❌ | ❌ | ✅ | ❌ | ❌ |
| 成员退出 | ❌ | ❌ | ❌ | ✅（仅自己） | ❌ |
| 编辑个人资料/联系方式 | ❌ | ✅（自己） | ✅ | ✅ | ✅ |
| 消息中心 | ❌ | ✅（自己） | ✅ | ✅ | ✅ |
| AI 润色/推荐理由 | ❌ | ✅（限流） | ✅ | ✅ | ✅ |
| CSV 导入课程 | ❌ | ❌ | ❌ | ❌ | ✅ |
| 浏览搭子广场/详情 | ✅ | ✅ | ✅ | ✅ | ✅ |
| 发布搭子帖 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 私信搭子作者 | ❌ | ✅（非自己帖子） | ✅（非自己帖子） | ✅（非自己帖子） | ✅（非自己帖子） |
| 关闭搭子帖 | ❌ | ❌ | ✅（仅自己帖子） | ❌ | ❌ |
| 查看审计日志（P1） | ❌ | ❌ | ❌ | ❌ | ✅ |

补充：

- `ADMIN` 是"课程目录管理员"，不是业务超管；**不允许看学生联系方式**，避免管理员成为隐私泄露面。
- `ADMIN` 是附加角色，不剥夺学生的业务能力：管理员如果是某帖作者/成员，按 `INITIATOR`/`MEMBER` 列执行；上表 `ADMIN` 列只表示"以管理员身份"的能力。
- `INITIATOR`/`MEMBER` 是"相对于某个帖子"的角色，不是全局角色；权限校验必须带 `teamPostId`。
- 写接口统一校验资源归属（SEC-4）；不能只靠前端隐藏按钮。

---

## 5. 联系方式可见性

下表适用于课程组队。校园搭子走 §2.12 的独立双向授权，两个场景均由 `ContactService` 统一读取对方联系方式。

| 阶段 | 列表/详情 | 成员列表 | `/contacts` | 消息/订阅 |
|---|---|---|---|---|
| 未登录 | 昵称/年级/专业/技能 | 公开信息 | 401 | — |
| 已登录，未确认 | 公开信息 | 公开信息 | 403 | 不含联系方式 |
| 申请/邀请处理中 | 公开信息 | 公开信息 | 403 | 不含联系方式 |
| 已确认（ACTIVE） | 公开信息 + `contactStatus=AVAILABLE/NOT_SHARED` | 公开信息 | ✅ 按对方开关返回 | 不含联系方式 |
| 帖子关闭/过期但成员仍 ACTIVE | 公开信息 + `contactStatus=AVAILABLE/NOT_SHARED` | 公开信息 | ✅（关系未结束） | 不含联系方式 |
| 关系结束（ENDED / 解散 / 退出） | 公开信息 + `contactStatus=LOCKED` | 公开信息 | 403 / 空 | 不含联系方式 |
| 管理员 | 公开信息 | 公开信息 | ❌ | — |

实现要点：

- `ContactDTO` 只由 `ContactService` 构造；Controller 其他接口不 import。
- 列表查询 SQL 不 `SELECT` `user.phone/qq` 等联系方式列（V4 起并入 user）；避免"顺手带出来"。
- 关系结束后，前端要清掉本地缓存的联系方式；平台只能"不再展示"，无法收回用户已复制的内容，文案要写"平台不再展示"而不是"已删除"。
- 双方都隐藏时返回 `NOT_SHARED`，前端提示"对方未公开联系方式，建议在站内消息中沟通或提醒对方设置"。

---

## 6. 错误码

| HTTP | code | 场景 |
|---|---|---|
| 200 | `OK` | 成功 |
| 400 | `VALIDATION_ERROR` | 参数/格式错误 |
| 401 | `AUTH_REQUIRED` | 未登录 |
| 401 | `TOKEN_EXPIRED` | 令牌过期，客户端刷新 |
| 403 | `FORBIDDEN` | 无权访问/非作者/非成员 |
| 404 | `NOT_FOUND` | 资源不存在 |
| 409 | `CONFLICT` | 通用冲突 |
| 409 | `POST_NOT_RECRUITING` | 帖子非招募中 |
| 409 | `POST_PAUSED` | 帖子已暂停 |
| 409 | `POST_FULL` | 名额已满 |
| 409 | `POST_DEADLINE_PASSED` | 已过截止日期 |
| 409 | `DUPLICATE_APPLICATION` | 已有待处理申请（BR-12） |
| 409 | `DUPLICATE_INVITATION` | 已有待处理邀请 |
| 409 | `PENDING_CONFLICT` | 同帖同时有待处理申请/邀请（BR-24） |
| 409 | `ALREADY_MEMBER` | 已是成员 |
| 409 | `INVALID_STATE_TRANSITION` | 状态机不允许（重复点击） |
| 422 | `CONTENT_BLOCKED` | 内容安全命中 |
| 429 | `RATE_LIMITED` | 触发限流 |
| 502 | `WECHAT_API_ERROR` | 微信接口失败（订阅消息/内容安全） |
| 503 | `LLM_UNAVAILABLE` | LLM 不可用（可降级时不抛） |
| 500 | `INTERNAL_ERROR` | 未预期错误 |

前端约定：

- `401` → 刷新令牌；失败则重新登录。
- `409` → 刷新详情/列表，展示 `message`；不要静默重试。
- `422` → 定位到具体输入框。
- `429` → 展示"操作太频繁，稍后再试"。

---

## 7. 事件与订阅消息

### 7.1 事件清单

| 事件 | 收件人 | 触发 | 站内消息 | 订阅模板 |
|---|---|---|---|---|
| `APPLICATION_CREATED` | 发起者 | 学生提交申请 | ✅ | `T1` |
| `APPLICATION_APPROVED` | 申请人 | 申请通过 | ✅ | `T2` |
| `APPLICATION_REJECTED` | 申请人 | 申请拒绝 | ✅ | `T2` |
| `APPLICATION_INVALIDATED` | 申请人 | 满员/关闭/过期/BR-24 | ✅ | `T5` |
| `INVITATION_CREATED` | 被邀请人 | 发起者发出邀请 | ✅ | `T3` |
| `INVITATION_ACCEPTED` | 发起者 | 学生接受 | ✅ | `T4` |
| `INVITATION_REJECTED` | 发起者 | 学生拒绝 | ✅ | `T4` |
| `INVITATION_INVALIDATED` | 被邀请人 | 满员/关闭/过期/BR-24 | ✅ | `T5` |
| `POST_EXPIRING` | 作者 | 到期前 1 天 | ✅ | `T5` |
| `POST_EXPIRED` | 作者 | 到期任务 | ✅ | `T5` |
| `MEMBERSHIP_ENDED` | 对方/全员 | 退出/结束组队 | ✅ | `T5` |
| `BUDDY_EXCHANGE` | 交换另一方 | 交换申请、处理结果、主动停止 | ✅ | — |
| `BUDDY_CONTACT` | 搭子帖作者 | 感兴趣者私信 | ✅ | —（MVP 不推送） |

### 7.2 模板映射

| 模板 | 用途 | 建议关键词（以公众平台实际模板为准） |
|---|---|---|
| `T1` | 新申请通知 | 帖子标题、申请人、时间 |
| `T2` | 审核结果 | 帖子标题、结果、时间 |
| `T3` | 收到邀请 | 帖子标题、邀请人、角色、时间 |
| `T4` | 邀请结果 | 帖子标题、结果、时间 |
| `T5` | 到期/失效/关系结束 | 帖子标题、原因、时间 |

规则：

- 模板 ID 放配置（`WX_TEMPLATE_*`）；本地/未申请时为空，跳过订阅消息，只落站内消息。
- 订阅消息内容**不含**手机号/QQ/openid（BR-19、AI-PRI-1）。
- 一次授权一次下发：客户端在关键动作时调用 `wx.requestSubscribeMessage`，成功后 `POST /notifications/subscribe` 上报；服务端 `user_subscription.remaining_count++`，发送成功 `--`。
- 发送失败/无授权/次数用尽：`message.push_status=SKIPPED/FAILED`，站内消息仍可见（BR-18）。
- 重试：`FAILED` 最多 3 次，指数退避；不阻塞业务事务。
- 消息中心 30 天清理只删已读；未读保留（SRS UC-19 A4）。

### 7.3 订阅触发点

| 用户动作 | 应请求的模板 |
|---|---|
| 发布招募帖 | `T1`（新申请）、`T5`（到期提醒） |
| 提交申请 | `T2`（审核结果） |
| 发布求组帖 | `T3`（收到邀请）、`T5`（到期提醒） |
| 发出邀请 | `T4`（邀请结果） |
| 消息中心"接收通知" | 重新请求缺失的模板 |

> 微信的订阅授权是"一次授权一次下发"，不要指望一次授权永久有效；UI 要在动作发生时自然弹出，不要一进小程序就骚扰。

---

## 8. 规则匹配

### 8.1 输入

- 招募帖：课程、技能要求、角色要求、时间片、目标年级/专业、创建时间、名额。
- 求组帖：目标课程、技能、期望角色、时间片、作者年级/专业、创建时间。
- 用户资料：年级、专业、技能、默认时段（`user.time_slots`）。

### 8.2 权重（v1，可调）

| 维度 | 权重 | 计算 |
|---|---|---|
| 课程相同 | 30 | 相同得 30，否则 0；推荐列表默认只取同课程 |
| 技能重叠 | 25 | 招募帖：`25 × |交集| / |要求技能|`；求组帖：`25 × Jaccard` |
| 角色匹配 | 20 | 期望角色命中要求 20；部分关键词命中 10；否则 0 |
| 时间重叠 | 15 | `15 × Jaccard(时间片集合)` |
| 年级/专业 | 5 | 课程目标年级/专业与用户资料一致 5；只一致一项 2；否则 0 |
| 新鲜度 | 5 | `5 × (1 - 已过天数 / 有效期天数)`，夹在 0–5 |
| **合计** | **100** | |

规则：

- 缺失字段按 0 分处理，并在 `facts` 里返回"信息不足"，不做隐式归一化，保证可解释。
- 六个维度都有对应 fact（含 `FRESHNESS`），**明细合计恒等于总分**；角色/时间未填写返回「信息不足」，与实际不匹配区分（§2.11）。
- 并列排序：`score DESC, created_at DESC, id DESC`。
- 分数只用于排序和解释，不参与自动通过/拒绝（AI-ACC-2）。

### 8.3 事实与理由

`facts` 是确定性输出，例如：

```json
[
  { "code": "COURSE_SAME", "weight": 30, "detail": "目标课程相同" },
  { "code": "SKILL_OVERLAP", "weight": 19, "detail": "技能匹配 3/4" },
  { "code": "ROLE_MATCH", "weight": 20, "detail": "期望角色与团队需求一致" },
  { "code": "TIME_OVERLAP", "weight": 13, "detail": "可用时间有 2 个交集" },
  { "code": "GRADE_MAJOR", "weight": 0, "detail": "年级/专业未填写" },
  { "code": "FRESHNESS", "weight": 5, "detail": "帖子较新" }
]
```

模板文案（LLM 失败时直接用）：

> 目标课程相同；技能匹配 3/4；期望角色与团队需求一致；可用时间有 2 个交集。

LLM 只做"事实 → 一句话"的转写：

- 输入仅 `facts` + 课程名/角色名，不含昵称、手机号、QQ、openid。
- 输出 ≤80 字，不得新增事实，不得做承诺。
- 超时 3s；失败/超预算用模板。
- 缓存 key：`sha256(scene + facts_json)`；TTL 24h；帖子/资料变更导致 facts 变化，自然换 key。
- `reasonSource` 返回 `LLM` 或 `TEMPLATE`，前端可标注"AI 生成，仅供参考"。

### 8.4 求组帖与招募帖的对齐

- 求组帖新增 `targetCourseId` 后，推荐列表按同课程对齐；跨课程默认不推荐（D19）。
- 发起者浏览求组帖时带 `teamPostId`，服务端用该帖的课程/技能/角色/时间片计算匹配。
- 学生看团队方向（首页列表/详情/推荐理由/申请审核）统一口径（§2.11）：
  - 资料来源优先级：**本人指定求组帖 → 本人最近有效同课程求组帖（ACTIVE 且未过期）→ 个人资料（含默认时段）**；
  - 课程、角色只来自求组帖；年级、专业只来自个人资料；技能、时间优先求组帖、缺失用个人默认值，时段不合并；
  - `MatchDTO.source/maxScore` 标明来源与上限：`SEEK_POST`=100；`PROFILE`=35（无默认时段）/ 50（有默认时段）。

---

## 9. 限流

| 接口 | 限制 | 维度 |
|---|---|---|
| `POST /auth/login` | 20 次/分钟 | IP |
| `POST /team-posts`、`POST /seek-posts` | 5 次/分钟 | 用户 |
| `POST /team-posts/{id}/applications` | 10 次/分钟 | 用户 |
| `POST /team-posts/{id}/invitations` | 10 次/分钟 | 用户 |
| `POST /ai/polish` | 10 次/天 | 用户（SRS AI-LAT-2） |
| `POST /ai/match-reason` | 30 次/天 | 用户 |
| `POST /admin/courses/import` | 3 次/小时 | 管理员 |
| `GET` 列表类 | 120 次/分钟 | 用户/IP |

实现：Caffeine 本地缓存（单实例足够）；多实例时改 Redis。超限返回 429 + `Retry-After`。

---

## 10. 内容安全

| 字段 | 时机 | 失败处理 |
|---|---|---|
| 昵称 | 更新资料 | 命中拦截 |
| 招募帖标题/简介/角色要求 | 发布/编辑 | 命中拦截 |
| 求组帖标题/自我介绍 | 发布/编辑 | 命中拦截 |
| 申请理由 | 提交申请 | 命中拦截 |
| 邀请说明 | 发出邀请 | 命中拦截 |

策略：

- 调 `msgSecCheck`，`errcode=87014` → 422 `CONTENT_BLOCKED`。
- 网络/额度/权限失败：`CONTENT_SECURITY_FAIL_OPEN=true` 时放行 + 告警；演示期默认 true，上线前改 false（D18）。
- 内容安全检查在事务外做，通过后再进事务；不要在事务里等微信接口。
- 本地 `local` profile 用 Mock 直接通过；联调环境用真实接口验证一次。

---

## 11. 待确认

- D11 访客是否可看详情（本设计默认"列表 + 详情只读"）。
- D13 举报是否首版保留（本设计默认不保留）。
- D17 限流数值是否接受（本设计给的是建议值）。
- D18 内容安全 fail-open 策略。

已定（2026-12-13）：D2 个人资料字段、D3 求组帖强制目标课程/时间片、D4 名额语义、D6 结束组队 close/leave/end、D8 BR-7 按用户。
- D19 邀请是否限同课程（本设计默认限）。
