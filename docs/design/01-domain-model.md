# 01 数据模型（P0）

> 状态：Draft v0.1 · 2026-12-13 · 关联 SRS v1.3（需求基线 v1.2 + 插图）
> 数据库：MySQL 8.0 / InnoDB / utf8mb4 / `DATETIME(3)`；迁移用 Flyway。
> 约定：表名、字段名 `snake_case`；主键 `BIGINT AUTO_INCREMENT`；时间统一按 `Asia/Shanghai` 存取。

---

## 1. ER 图

```mermaid
erDiagram
    USER ||--o{ USER_SESSION : has
    USER ||--o{ TEAM_POST : authors
    USER ||--o{ SEEK_POST : authors
    USER ||--o{ BUDDY_POST : posts
    COURSE ||--o{ TEAM_POST : targets
    COURSE ||--o{ SEEK_POST : targets
    TEAM_POST ||--o{ APPLICATION : receives
    TEAM_POST ||--o{ INVITATION : receives
    TEAM_POST ||--o{ MEMBERSHIP : has
    USER ||--o{ APPLICATION : submits
    USER ||--o{ INVITATION : receives
    USER ||--o{ MEMBERSHIP : joins
    USER ||--o{ MESSAGE : receives
    USER ||--o{ USER_SUBSCRIPTION : authorizes
    USER ||--o{ AI_USAGE : consumes
```

> V4 轻量化整改后技能/联系方式已并入主表（见 §2、§3.11），ER 图不再画 `USER_SKILL`/`USER_CONTACT`/`POST_SKILL`。

---

## 2. 表清单

| 表 | 作用 | 关键约束 |
|---|---|---|
| `user` | 账号、角色、公开资料、技能标签（JSON 列）、联系方式与可见开关 | `openid` 唯一 |
| `user_session` | 刷新令牌 | `refresh_token_hash` 唯一 |
| `course` | 标准课程目录 | `(code, academic_year, term)` 唯一（BR-21） |
| `course_import` | CSV 导入记录/幂等 | `file_hash` 唯一（BR-22） |
| `team_post` | 团队招募帖（含技能标签 JSON 列） | 作者、课程、名额、状态、版本号 |
| `seek_post` | 个人求组帖（含技能标签 JSON 列） | 作者、目标课程、状态、版本号 |
| `buddy_contact_exchange` | 搭子交换授权（V6） | 帖子、申请人、共享类型、双方授权状态 |
| `buddy_post` | 校园搭子帖（V5 新增，MVP） | 作者、分类、状态 OPEN/CLOSED |
| `application` | 申请 | 同一人同一帖最多 1 条 PENDING（BR-12） |
| `invitation` | 邀请 | 同一人同一帖最多 1 条 PENDING |
| `membership` | 确认后的成员关系 | 同一人同一帖最多 1 条 ACTIVE |
| `message` | 站内消息（兜底通道） | 所有事件必须落库（BR-18） |
| `user_subscription` | 订阅消息授权计数 | `(user_id, template_id)` 唯一 |
| `ai_cache` | LLM 结果缓存 | `cache_key` 唯一 |
| `ai_usage` | LLM 调用计量/限流 | 按用户按天统计 |

**首版不建**：`report`（举报）、`draft`（草稿）、`file`（附件/头像上传）。理由见 `04-open-decisions.md`。

> **V4 轻量化整改（2026-12-29，答辩反馈）**：17 表 → 13 表。`user_contact` 并入 `user`（phone/qq/phone_visible/qq_visible 列）、`user_skill` 并入 `user.skills`（JSON 列）、`post_skill` 并入 `team_post.skills` / `seek_post.skills`（JSON 列）、`audit_log` 删除（无代码引用，纯预留）。API 契约不变（skills/contacts 仍为 JSON 数组），前端零改动。取舍见 02-refined-design.md 变更日志。

---

## 3. 核心表结构

### 3.1 `user`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | 用户 ID |
| `openid` | VARCHAR(64) | NOT NULL, UNIQUE | 微信 openid，不对外 |
| `unionid` | VARCHAR(64) | NULL | 预留 |
| `role` | VARCHAR(16) | NOT NULL, DEFAULT `STUDENT` | `STUDENT` / `ADMIN` |
| `nickname` | VARCHAR(32) | NOT NULL | 默认"微信用户xxxx"，可改 |
| `avatar_url` | VARCHAR(512) | NULL | 首版用默认头像，不开放上传 |
| `grade` | VARCHAR(16) | NULL | 如 `2024级` / `大二` |
| `major` | VARCHAR(64) | NULL | 专业 |
| `phone` / `qq` | VARCHAR(20) | NULL | 联系方式（V4 由 `user_contact` 并入） |
| `phone_visible` / `qq_visible` | TINYINT(1) | NOT NULL, DEFAULT 0 | 逐项可见开关（V4 并入） |
| `skills` | JSON | NULL | 个人技能标签数组（V4 由 `user_skill` 并入） |
| `time_slots` | VARCHAR(255) | NULL | 个人默认可用时间片，JSON 数组（§5）；无求组帖时参与匹配（V3 新增） |
| `status` | VARCHAR(16) | NOT NULL, DEFAULT `ACTIVE` | `ACTIVE` / `DISABLED` |
| `last_login_at` | DATETIME(3) | NULL | 最近登录 |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | 审计 |

索引：`uk_user_openid(openid)`、`idx_user_role(role)`。

### 3.2 联系方式列（V4 由 `user_contact` 并入 `user`）

`phone` / `qq` / `phone_visible` / `qq_visible` 现在是 `user` 表列（见 §3.1），不再有独立表。

**安全约定不变**：任何列表/详情接口不得直接返回这些列；只有 `ContactService` 在"同一帖 ACTIVE 成员"校验通过后，按可见开关映射为 `ContactDTO`。这是 SEC-3 的服务端强制点。`UserService` 读这些列只服务于「本人」（GET/PUT /me/contact）。

### 3.3 `course`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `code` | VARCHAR(32) | NOT NULL | 课程代码 |
| `name` | VARCHAR(128) | NOT NULL | 课程名称 |
| `academic_year` | VARCHAR(16) | NOT NULL | 如 `2026-2027` |
| `term` | VARCHAR(8) | NOT NULL | `1` / `2` |
| `target_grade` | VARCHAR(32) | NULL | 目标年级 |
| `target_major` | VARCHAR(64) | NULL | 目标专业 |
| `teacher` | VARCHAR(64) | NULL | 教师 |
| `campus` | VARCHAR(64) | NULL | 校区 |
| `is_active` | TINYINT(1) | NOT NULL, DEFAULT 1 | 目录是否可选 |
| `created_by` | BIGINT | NULL | 导入管理员 |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

唯一键：`uk_course_code_term(code, academic_year, term)`（BR-21）。

### 3.4 `team_post`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `author_id` | BIGINT | NOT NULL, FK→user | 发起者 |
| `course_id` | BIGINT | NOT NULL, FK→course | 必须来自标准目录 |
| `title` | VARCHAR(100) | NOT NULL | |
| `description` | TEXT | NOT NULL | 简介 |
| `capacity` | TINYINT | NOT NULL | 团队总人数上限，2–20，**含发起者** |
| `member_count` | TINYINT | NOT NULL, DEFAULT 1 | ACTIVE 成员数，**含发起者** |
| `role_requirements` | VARCHAR(255) | NULL | 角色/技能要求（文本） |
| `skills` | JSON | NULL | 技能标签数组（V4 由 `post_skill` 并入） |
| `time_slots` | JSON | NULL | 结构化时间片，见 §5 |
| `location` | VARCHAR(128) | NULL | 地点 |
| `deadline` | DATETIME(3) | NOT NULL | 申请截止，≤ `expires_at`（BR-5） |
| `expires_at` | DATETIME(3) | NOT NULL | 有效期到期（7/15/30 天） |
| `status` | VARCHAR(16) | NOT NULL | `RECRUITING` / `PAUSED` / `FILLED` / `CLOSED` / `EXPIRED` |
| `version` | INT | NOT NULL, DEFAULT 0 | 乐观锁 |
| `expiry_reminded_at` | DATETIME(3) | NULL | 到期提醒幂等 |
| `closed_at` | DATETIME(3) | NULL | |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

索引：`idx_team_status_expires(status, expires_at)`、`idx_team_course_status(course_id, status)`、`idx_team_author(author_id, status)`。

### 3.5 `seek_post`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `author_id` | BIGINT | NOT NULL, FK→user | |
| `target_course_id` | BIGINT | NOT NULL, FK→course | **新增**：求组的目标课程，匹配/筛选必需 |
| `title` | VARCHAR(100) | NOT NULL | |
| `intro` | TEXT | NOT NULL | 自我介绍 |
| `expected_role` | VARCHAR(64) | NOT NULL | 期望角色 |
| `skills` | JSON | NULL | 技能标签数组（V4 由 `post_skill` 并入） |
| `time_slots` | JSON | NOT NULL | 可用时间片，见 §5 |
| `accept_invitation` | TINYINT(1) | NOT NULL, DEFAULT 1 | 接受邀请开关（BR-8） |
| `expires_at` | DATETIME(3) | NOT NULL | 有效期 |
| `status` | VARCHAR(16) | NOT NULL | `ACTIVE` / `PAUSED` / `CLOSED` / `EXPIRED` |
| `version` | INT | NOT NULL, DEFAULT 0 | 乐观锁 |
| `expiry_reminded_at` | DATETIME(3) | NULL | |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

索引：`idx_seek_status_expires(status, expires_at)`、`idx_seek_course_status(target_course_id, status)`、`idx_seek_author(author_id, status)`。

> **这是对 SRS 的补强**：SRS §5.4 UC-06 的求组帖没有课程字段，但 FR-6/UC-08 要求按课程筛选和匹配。没有 `target_course_id`，求组帖无法与招募帖按课程对齐。建议 SRS v1.4 补上。

### 3.6 `application`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `team_post_id` | BIGINT | NOT NULL, FK→team_post | |
| `applicant_id` | BIGINT | NOT NULL, FK→user | |
| `reason` | VARCHAR(500) | NOT NULL | 申请理由，过内容安全 |
| `expected_role` | VARCHAR(64) | NOT NULL | 期望角色 |
| `status` | VARCHAR(16) | NOT NULL | `PENDING` / `APPROVED` / `REJECTED` / `INVALIDATED` / `WITHDRAWN`(P1) |
| `pending_flag` | TINYINT | 生成列 | `PENDING` 时为 1，否则 NULL |
| `decided_by` | BIGINT | NULL | 审核人 |
| `decided_at` | DATETIME(3) | NULL | |
| `invalid_reason` | VARCHAR(64) | NULL | `POST_FULL` / `POST_CLOSED` / `POST_EXPIRED` / `BR24` |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

```sql
pending_flag TINYINT GENERATED ALWAYS AS
  (CASE WHEN status = 'PENDING' THEN 1 ELSE NULL END) STORED,
UNIQUE KEY uk_app_pending (team_post_id, applicant_id, pending_flag)
```

MySQL 唯一索引允许多个 NULL，因此"同一人同一帖最多 1 条 PENDING"由数据库兜底；历史 APPROVED/REJECTED/INVALIDATED 可保留多条。

> 生成列只由数据库维护；MyBatis-Plus 实体用 `@TableField(exist = false)` 忽略，避免 insert/update 带入。`version` 字段用 `@Version` 做乐观锁。

### 3.7 `invitation`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `team_post_id` | BIGINT | NOT NULL, FK→team_post | |
| `inviter_id` | BIGINT | NOT NULL, FK→user | 发起者 |
| `invitee_id` | BIGINT | NOT NULL, FK→user | 被邀请人 |
| `seek_post_id` | BIGINT | NULL, FK→seek_post | 被邀请时使用的求组帖（上下文） |
| `role` | VARCHAR(64) | NOT NULL | 邀请角色 |
| `message` | VARCHAR(500) | NULL | 邀请说明，过内容安全 |
| `status` | VARCHAR(16) | NOT NULL | `PENDING` / `ACCEPTED` / `REJECTED` / `INVALIDATED` / `WITHDRAWN`(P1) |
| `pending_flag` | TINYINT | 生成列 | 同申请 |
| `decided_at` | DATETIME(3) | NULL | |
| `invalid_reason` | VARCHAR(64) | NULL | |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

唯一键：`uk_inv_pending(team_post_id, invitee_id, pending_flag)`。

### 3.8 `membership`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `team_post_id` | BIGINT | NOT NULL, FK→team_post | |
| `user_id` | BIGINT | NOT NULL, FK→user | |
| `role` | VARCHAR(16) | NOT NULL | `INITIATOR` / `MEMBER` |
| `status` | VARCHAR(16) | NOT NULL | `ACTIVE` / `ENDED` |
| `active_flag` | TINYINT | 生成列 | `ACTIVE` 时为 1，否则 NULL |
| `joined_at` | DATETIME(3) | NOT NULL | |
| `ended_at` | DATETIME(3) | NULL | |
| `ended_by` | BIGINT | NULL | 本人/发起者 |
| `end_reason` | VARCHAR(64) | NULL | `LEFT` / `TEAM_ENDED` |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

```sql
active_flag TINYINT GENERATED ALWAYS AS
  (CASE WHEN status = 'ACTIVE' THEN 1 ELSE NULL END) STORED,
UNIQUE KEY uk_member_active (team_post_id, user_id, active_flag)
```

同一人可以"退出—重新加入"同一帖子，历史行保留，新行 `ACTIVE`。

### 3.9 `message`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `user_id` | BIGINT | NOT NULL, FK→user | 收件人 |
| `type` | VARCHAR(32) | NOT NULL | 事件类型，见 §4 |
| `title` | VARCHAR(100) | NOT NULL | 不含联系方式（BR-19） |
| `content` | VARCHAR(500) | NOT NULL | 不含联系方式 |
| `payload` | JSON | NULL | 跳转所需 id，不含敏感字段 |
| `is_read` | TINYINT(1) | NOT NULL, DEFAULT 0 | |
| `push_status` | VARCHAR(16) | NOT NULL, DEFAULT `PENDING` | `PENDING` / `SENT` / `FAILED` / `SKIPPED` |
| `push_attempts` | TINYINT | NOT NULL, DEFAULT 0 | 最多 3 次 |
| `created_at` / `read_at` | DATETIME(3) | | |

索引：`idx_msg_user_read(user_id, is_read, created_at)`。

### 3.10 其余表

| 表 | 字段要点 |
|---|---|
| `user_session` | `id, user_id, refresh_token_hash CHAR(64), expires_at, revoked_at, created_at`；`UNIQUE(refresh_token_hash)` |
| `course_import` | `id, admin_id, file_name, file_hash CHAR(64), total_rows, inserted_rows, skipped_rows, error_rows, error_detail JSON, created_at`；`UNIQUE(file_hash)` |
| `user_subscription` | `id, user_id, template_id, remaining_count INT, last_authorized_at, updated_at`；`UNIQUE(user_id, template_id)` |
| `ai_cache` | `id, cache_key CHAR(64) UNIQUE, scene, output_text, model, expires_at, created_at` |
| `ai_usage` | `id, user_id, scene, status, tokens, cost DECIMAL(10,4), created_at`；`KEY(user_id, created_at)` |

> V4 起 `user_skill` / `post_skill` / `audit_log` 已删除，`user_contact` 已并入 `user`（见 §3.1/§3.2）。

### 3.11 实现补充（2026-12-14，随 V1 迁移入库）

- 为满足 `/me/applications`、`/me/invitations`、成员列表与清理任务等查询，新增索引：
  `idx_app_applicant(application.applicant_id, status)`、`idx_inv_invitee(invitation.invitee_id, status)`、
  `idx_member_user(membership.user_id, status)`、`idx_audit_created(audit_log.created_at)`、
  `idx_ai_cache_expires(ai_cache.expires_at)`、`idx_user_session_user(user_session.user_id)`。
- `created_at` / `updated_at` 列加 `DEFAULT CURRENT_TIMESTAMP(3)`，便于种子数据与运维 SQL 直接插入；
  应用内仍由 MyBatis-Plus `MetaObjectHandler` 填充，语义不变。
- 全部业务外键使用真实 `FOREIGN KEY ... REFERENCES`（`fk_` 前缀），`post_skill` 按原设计保持无外键（V4 已随标签表一并移除）。

### 3.12 `buddy_post`（V5 新增，校园搭子 MVP）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT | PK, AI | |
| `author_id` | BIGINT | NOT NULL, FK→user | 发起人 |
| `category` | VARCHAR(16) | NOT NULL | `MEAL`/`STUDY`/`SPORT`/`RIDE`/`SHOPPING`/`OTHER` |
| `description` | VARCHAR(500) | NOT NULL | 内容说明（不含联系方式，BR-19） |
| `place` | VARCHAR(128) | NULL | 集合地点 |
| `meet_time` | DATETIME(3) | NULL | 约定时间 |
| `capacity` | TINYINT | NULL | 人数上限，NULL=不限 |
| `status` | VARCHAR(16) | NOT NULL, DEFAULT `OPEN` | `OPEN` / `CLOSED` |
| `created_at` / `updated_at` | DATETIME(3) | NOT NULL | |

索引：`idx_buddy_status_created(status, created_at)`、`idx_buddy_author(author_id, status)`。

**V5 初版取舍**：只新增 1 张表；不建申请/成员/审批表，感兴趣的同学经「私信作者」接口（`POST /buddy-posts/{id}/contact`）向作者落一条 `BUDDY_CONTACT` 站内消息（复用 `message`，不建回复链路），搭子关系线下确认；不关联课程、不建技能标签；不做过期自动流转（搭子时间性强，作者自行关闭）。

### 3.13 `buddy_contact_exchange`（V6）

V6 共 15 张表。申请人和帖子作者就单个帖子双向授权，授权独立于可删除的站内消息。只增加这一张关系表，不引入聊天、成员或名额审批表。表中保存 id、post_id、requester_id、channel（PHONE 或 QQ）、status、创建和更新时间。作者由原帖确定，号码仅保存在用户表。每帖每申请人最多存在一条待处理或已同意记录。停止后重新申请会产生新 id，旧消息不能操作新授权。

---

## 4. 枚举

| 枚举 | 值 |
|---|---|
| `UserRole` | `STUDENT`, `ADMIN` |
| `TeamPostStatus` | `RECRUITING`, `PAUSED`, `FILLED`, `CLOSED`, `EXPIRED` |
| `SeekPostStatus` | `ACTIVE`, `PAUSED`, `CLOSED`, `EXPIRED` |
| `ApplicationStatus` | `PENDING`, `APPROVED`, `REJECTED`, `INVALIDATED`, `WITHDRAWN`(P1) |
| `InvitationStatus` | `PENDING`, `ACCEPTED`, `REJECTED`, `INVALIDATED`, `WITHDRAWN`(P1) |
| `MembershipStatus` | `ACTIVE`, `ENDED` |
| `MembershipRole` | `INITIATOR`, `MEMBER` |
| `MessageType` | `APPLICATION_CREATED`, `APPLICATION_APPROVED`, `APPLICATION_REJECTED`, `APPLICATION_INVALIDATED`, `INVITATION_CREATED`, `INVITATION_ACCEPTED`, `INVITATION_REJECTED`, `INVITATION_INVALIDATED`, `POST_EXPIRING`, `POST_EXPIRED`, `MEMBERSHIP_ENDED`, `BUDDY_CONTACT`, `SYSTEM` |
| `PushStatus` | `PENDING`, `SENT`, `FAILED`, `SKIPPED` |
| `AiScene` | `MATCH_REASON`, `POLISH` |

数据库用 `VARCHAR(16/32)` 而不是 MySQL `ENUM`，便于加值；Java 侧用 `enum` + MyBatis-Plus `@EnumValue`。

---

## 5. 时间片结构

`time_slots` 用 JSON 数组，元素为固定枚举，便于计算交集：

```json
["MON_EVENING", "WED_EVENING", "SAT_AM"]
```

| 枚举 | 含义 |
|---|---|
| `MON_AM` … `SUN_AM` | 周一至周日 上午 |
| `MON_PM` … `SUN_PM` | 下午 |
| `MON_EVENING` … `SUN_EVENING` | 晚上 |

首版不存自由文本时间；`time_slots` 之外可以保留一段"补充说明"文本（可选）。匹配时用 Jaccard 计算交集。

---

## 6. 事务边界（关键）

| 操作 | 锁 | 同一事务内 | 失败处理 |
|---|---|---|---|
| 创建招募帖 | 无 | 插入 `team_post`；插入发起者 `membership(INITIATOR, ACTIVE)`；`member_count=1` | 回滚 |
| 申请 | `SELECT team_post FOR UPDATE` | 校验状态/截止/名额/BR-24；插入 `application(PENDING)`；插入 `message` | 409，回滚 |
| 邀请 | `SELECT team_post FOR UPDATE` | 校验状态/截止/名额/BR-24/求组帖；插入 `invitation(PENDING)`；插入 `message` | 409，回滚 |
| 通过申请 | `SELECT team_post FOR UPDATE` | 校验 PENDING/名额/状态；更新申请 `APPROVED`；插入 `membership(ACTIVE)`；`member_count+1`；若满→`FILLED` + BR-23 批量失效；插入消息 | 409，回滚 |
| 接受邀请 | `SELECT team_post FOR UPDATE` | 校验 PENDING/名额/状态；更新邀请 `ACCEPTED`；插入 `membership(ACTIVE)`；`member_count+1`；BR-24 失效同帖待处理申请；若满→`FILLED` + BR-23；插入消息 | 409，回滚 |
| 拒绝申请/邀请 | `SELECT ... FOR UPDATE`（或条件更新） | 校验 PENDING；更新状态；插入消息 | 幂等 |
| 关闭招募 | `SELECT team_post FOR UPDATE` | 帖子 `CLOSED`；失效 PENDING 申请/邀请；**保留 ACTIVE membership**；`member_count` 不变；插入消息 | 幂等 |
| 结束组队（解散） | `SELECT team_post FOR UPDATE` | 全员 `membership` → `ENDED`；`member_count=0`；帖子 `CLOSED`；插入消息 | 409，回滚 |
| 成员退出 | `SELECT team_post FOR UPDATE` | 该 membership → `ENDED`；`member_count-1`；若原 `FILLED`→`RECRUITING`；插入消息 | 409，回滚 |
| 到期任务 | 无（批量条件更新） | `UPDATE ... WHERE status IN ('RECRUITING','PAUSED') AND expires_at<=NOW()`；失效 PENDING；插入消息 | 幂等，可重跑 |
| CSV 导入 | 无 | 按 `file_hash` 幂等；逐行 upsert/跳过；写 `course_import` | 部分成功也要落汇总 |

**为什么申请/邀请也要锁帖子**：BR-24 要保证"同一学生对同一帖不能同时存在待处理申请与待处理邀请"。只靠两个唯一索引无法跨表约束；锁住帖子行后串行化，逻辑简单且课程项目并发量足够。唯一索引作为第二道防线。

---

## 7. DTO 投影（防泄露）

| DTO | 字段 | 使用场景 |
|---|---|---|
| `PublicUserDTO` | id, nickname, avatarUrl, grade, major, skills | 帖子作者、申请人、成员公开信息 |
| `ContactDTO` | userId, phone?, qq? | 仅 `GET /team-posts/{id}/contacts` |
| `PostSummaryDTO` | id, type, title, course, author(Public), skills, timeSlots, location, memberCount, capacity, deadline, expiresAt, status, matchScore?, createdAt | 列表 |
| `PostDetailDTO` | Summary + description/intro, roleRequirements/expectedRole, match, contactStatus, actions | 详情 |
| `ApplicationDTO` | id, applicant(Public), reason, expectedRole, status, createdAt | 审核列表 |
| `InvitationDTO` | id, invitee(Public), role, message, status, createdAt | 邀请列表 |
| `MatchDTO` | score, facts[], reason, reasonSource | 详情/推荐 |
| `MessageDTO` | id, type, title, content, payload, isRead, createdAt | 消息中心 |

规则：

- 实体类不直接序列化给前端；Controller 返回 DTO。
- `ContactDTO` 只由 `ContactService` 构造；其他 Service 不允许 import。
- `PostDetailDTO.contactStatus` 只返回 `LOCKED`（未确认）/`AVAILABLE`（已确认且至少一项可见）/`NOT_SHARED`（已确认但对方全隐藏），不返回号码。
- 日志、消息、LLM 输入都不得包含手机号/QQ/openid（AI-PRI-1、BR-19）。

---

## 8. 数据保留与清理

| 数据 | 策略 |
|---|---|
| `message` | 已读且超过 30 天的删除；未读保留（SRS UC-19 A4） |
| `ai_cache` | 过期即删；任务每天清理 |
| `user_session` | 过期/撤销超过 7 天的删除 |
| `application` / `invitation` / `membership` | 保留历史，不物理删除 |
| `buddy_post` | CLOSED 后保留；课程项目可先不清理 |
| `course_import` | 保留，作为导入审计 |

**未覆盖**：账号注销/数据删除。首版不做；如果课程要求隐私合规，需补"注销账号"用例（P1）。

---

## 9. Flyway 迁移顺序

```text
V1__init_schema.sql        # 全部表 + 索引（17 表）
V2__seed_courses.sql       # 可选：演示课程（非管理员导入）
V3__user_time_slots.sql    # user.time_slots（个人默认时段）
V4__lightweight_schema.sql # 轻量化整改：并入 user_contact/user_skill/post_skill，删 audit_log（17→13 表）
V5__buddy_post.sql         # 校园搭子 MVP
V6__buddy_contact_exchange.sql # 搭子联系方式授权
```

禁止 `flyway repair` 后手改线上表；所有结构变更走新迁移。

---

## 10. 待确认

- `report` / `draft` 是否首版需要（见 D12/D13）。
- 联系方式全隐藏时的流程（见 D14）。
- 邀请是否限同课程（见 D19，本模型默认限同课程）。

已定（2026-12-13）：

- D3：求组帖强制 `target_course_id`、`time_slots`。
- D4：`capacity` 含发起者，`member_count` 从 1 开始。
- D2：新增个人资料字段（昵称/年级/专业/技能）。
