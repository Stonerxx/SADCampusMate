# 00 架构与部署设计（P0）

> 状态：Draft v0.1 · 2026-12-13 · 关联 SRS v1.3（需求基线 v1.2 + 插图）
> 技术选型：**微信云托管（CloudRun）**，不是微信云开发（CloudBase）。
> 本文只解决"怎么落地"，不重复 SRS 的需求描述。

---

## 1. 决策（ADR-001）

**采用：微信小程序原生 + 微信云托管（容器）+ Spring Boot 3 + MySQL 8。**

| 方案 | 保留 SRS 的 Spring Boot + MySQL | 域名/备案 | 运维成本 | 结论 |
|---|---|---|---|---|
| 微信云托管 | ✅ 官方有 Spring Boot + MySQL 模板 | 小程序端走 `wx.cloud.callContainer`，不依赖把服务域名配成 `request` 合法域名 | 低 | **采用** |
| 微信云开发 | ❌ 云函数 + 文档数据库，后端要重写 | `callFunction` 同样免域名 | 低 | 不采用 |
| 自建服务器 | ✅ | 需要 HTTPS 域名 + ICP 备案，周期以周计 | 高 | 不采用 |

选择理由：

1. SRS 三处已写死 Spring Boot 3 + MySQL 8（§3.1、§5.2、§7.3），云托管是唯一不改后端形态的托管方案。
2. 云托管官方提供 Spring Boot + MySQL 模板，`低改造成本`，并自带 Serverless MySQL。
3. 小程序端用 `wx.cloud.callContainer`，走微信专有链路，绕开 DNS/公网波动，也不需要把服务域名配到小程序 `request` 合法域名里；`code2session` 也省了，网关直接注入 `X-WX-OPENID`。
4. 云托管提供"云调用/微信令牌"，调订阅消息、内容安全不用自己维护 `access_token`，也就不用把 AppSecret 写进代码。
5. 新用户有 3 个月、价值约 ¥400 的免费额度；课程项目用量远低于额度。

> 注意：云托管仍是"容器"，不是"云函数"。需要 Dockerfile、服务端口、环境变量；本地仍用 Docker Compose 跑 MySQL。这些和 SRS §7.3 的 M-5 一致，只需把"部署到服务器"改成"部署到云托管"。

### 1.1 不采用云开发的原因

云开发 = 云函数（Node.js）+ 文档数据库 + 云存储，和 SRS 的 Java/Spring Boot/MySQL/事务/索引设计不兼容。选它等于重写后端、重写 SRS 第 5 章、放弃 BR-13/P-4 的数据库事务方案。除非团队决定放弃 Java 后端，否则不建议。

---

## 2. 逻辑架构

```mermaid
flowchart LR
    subgraph MP["微信小程序（原生 WXML/WXSS/JS）"]
        P["学生端 pages/"]
        A["管理端 pages/admin/"]
        S["services/api.js<br/>wx.cloud.callContainer"]
    end

    subgraph CR["微信云托管"]
        G["网关<br/>注入 X-WX-OPENID"]
        API["campusmate-api<br/>Spring Boot 3"]
        DB[("MySQL 8<br/>Serverless")]
        T["定时触发<br/>到期 / 提醒 / 清理"]
    end

    WX["微信开放接口<br/>订阅消息 / 内容安全"]
    LLM["LLM API<br/>DeepSeek / 通义"]

    P --> S
    A --> S
    S -->|"callContainer<br/>X-WX-SERVICE: campusmate-api"| G
    G --> API
    API --> DB
    T -->|"POST /internal/jobs/*"| API
    API -->|"云调用 / 微信令牌"| WX
    API -->|"HTTPS，仅非敏感文本"| LLM
```

模块边界（服务端按用例分包，对应 SRS M-1）：

| 包 | 职责 | 对应用例 |
|---|---|---|
| `auth` | 登录、JWT、刷新令牌、角色 | UC-01/02 |
| `user` | 个人资料、技能、联系方式与可见性 | UC-04 + 新增 UC-20 |
| `course` | 课程目录、CSV 导入 | UC-15 |
| `post` | 招募帖、求组帖、状态机、有效期 | UC-05/06/14/18 |
| `match` | 规则匹配、推荐理由 | UC-08/17 |
| `application` | 申请、审核、名额事务 | UC-09/10 |
| `invitation` | 邀请、接受/拒绝 | UC-11/12 |
| `membership` | 确认关系、联系方式可见、结束组队 | UC-13、BR-25 |
| `message` | 站内消息、订阅消息、事件 | UC-19 |
| `ai` | 润色、推荐理由、缓存与限流 | UC-16/17 |
| `admin` | 课程导入、审计、统计 | UC-15 |
| `job` | 到期、提醒、清理 | UC-18 |

---

## 3. 部署架构

```mermaid
flowchart TB
    subgraph WeChat["微信"]
        MP["小程序<br/>体验版 / 线上版"]
        WXAPI["微信开放接口"]
    end

    subgraph CloudRun["微信云托管（按环境隔离）"]
        SVC["服务 campusmate-api<br/>容器 8080"]
        MYSQL[("MySQL 8<br/>campusmate")]
        TIMER["定时触发器"]
        LOG["日志 / 监控"]
    end

    DEV["开发者本地<br/>Spring Boot + Docker MySQL"]

    MP -->|"callContainer"| SVC
    SVC --> MYSQL
    TIMER -->|"HTTP + X-JOB-TOKEN"| SVC
    SVC --> LOG
    SVC -->|"云调用"| WXAPI
    DEV -.->|"本地联调 wx.request"| MP
```

### 3.1 环境划分

| 环境 | 小程序侧 | 后端 | 数据库 | 微信能力 | 用途 |
|---|---|---|---|---|---|
| local | 开发者工具，勾选"不校验合法域名" | `localhost:8080` | Docker MySQL 8 | Mock 或测试号 | 日常开发 |
| dev | 开发版/体验版，`env=dev` | 云托管 dev 服务 | 云托管 dev MySQL | 真实 AppID | 联调、真机 |
| prod | 体验版/线上版，`env=prod` | 云托管 prod 服务 | 云托管 prod MySQL | 真实 AppID | 演示、答辩 |

小程序端用一个 `config/env.js` 切换 `envId` 和 `apiMode`（`local` 用 `wx.request`，`cloud` 用 `callContainer`），禁止把环境写死在页面里。

### 3.2 云托管配置要点

- 服务名：`campusmate-api`；容器端口 `8080`；健康检查 `GET /health`。
- 最小实例：日常 `0`，演示周设为 `1`，避免冷启动影响答辩。
- 环境变量（在云托管控制台配置，不入库）：
  - `SPRING_PROFILES_ACTIVE=prod`
  - `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_DATABASE` / `MYSQL_USER` / `MYSQL_PASSWORD`
  - `JWT_SECRET`（≥32 字节随机）
  - `WX_APPID` / `WX_SECRET`（仅本地/兜底用；云托管优先走云调用）
  - `WX_TEMPLATE_APPLICATION` / `WX_TEMPLATE_RESULT` / `WX_TEMPLATE_INVITATION` / `WX_TEMPLATE_INVITATION_RESULT` / `WX_TEMPLATE_EXPIRY`
  - `LLM_BASE_URL` / `LLM_API_KEY` / `LLM_MODEL`
  - `ADMIN_OPENIDS`（逗号分隔，管理员白名单）
  - `JOB_TOKEN`（定时任务共享密钥）
  - `CONTENT_SECURITY_FAIL_OPEN=true`（演示期；上线前改 `false`）
- 定时触发（云托管"定时触发"）：
  - 每小时：`POST /internal/jobs/expire-posts`
  - 每天 09:00：`POST /internal/jobs/expiry-reminders`
  - 每天 03:00：`POST /internal/jobs/cleanup`
  - 请求头带 `X-JOB-TOKEN`，接口只接受内网/定时触发，不暴露给小程序。
- 日志：Spring Boot 输出 JSON 到 stdout，云托管日志检索；`traceId` 贯穿请求。
- 回滚：云托管按版本回滚；数据库迁移必须向后兼容（先加列/加表，再删旧列）。

### 3.3 本地开发

```text
server/                     Spring Boot
  src/main/resources/application-local.yml
  docker-compose.yml        MySQL 8 +（可选）Redis
miniprogram/                小程序
docs/                       文档
```

- 本地跑 `docker compose up -d mysql`，Spring Boot 用 `local` profile。
- 小程序 `apiMode=local` 时走 `wx.request('http://localhost:8080/api/v1/...')`，开发者工具勾选"不校验合法域名"。
- 本地登录用 `X-DEV-OPENID` 请求头（仅 `local` profile 生效）；**生产环境必须忽略该头**，只信任云托管网关注入的 `X-WX-OPENID`。
- 本地没有订阅消息/内容安全时，用 `app.wechat.mock=true` 走 Mock；不要因为 Mock 通过就认为线上通过。

---

## 4. 认证与会话

### 4.1 登录流程

```mermaid
sequenceDiagram
    participant MP as 小程序
    participant CR as 云托管网关
    participant API as Spring Boot
    participant DB as MySQL

    MP->>CR: wx.cloud.callContainer(POST /api/v1/auth/login)
    CR->>API: 注入 X-WX-OPENID（可信）
    API->>DB: 按 openid upsert user
    API->>DB: 写入 refresh_token_hash
    API-->>MP: accessToken(2h) + refreshToken(7d) + user
    MP->>API: Authorization: Bearer accessToken
    API-->>MP: 业务数据
```

要点：

- **不调用 `code2session`**：云托管网关已完成微信身份校验并注入 `X-WX-OPENID`；服务端不保存 AppSecret 也能拿到 openid。
- **openid 不下发前端**（SEC-1）；JWT 的 `sub` 是 `user.id`，`role` 是 `STUDENT/ADMIN`。
- access token：JWT，2 小时；refresh token：256-bit 随机串，SHA-256 后存 `user_session`，7 天，使用即轮换，登出即撤销。
- 401 时小程序先尝试 `/auth/refresh`；刷新失败再静默 `/auth/login`（`callContainer` 始终带 openid，所以可无感重登）。
- 本地开发：`local` profile 下允许 `X-DEV-OPENID`；`prod` profile 下该头一律忽略，并记录告警日志。
- 角色：默认 `STUDENT`；`ADMIN_OPENIDS` 命中时登录后置为 `ADMIN`。首个管理员不靠手工改库。

### 4.2 与 SRS 的差异

SRS §7.2 SEC-1 写的是"code2session 换取 openid + 短时令牌 + 刷新令牌"。云托管下第一段由网关注入替代，令牌/刷新令牌保留。建议 SRS v1.4 改为："云托管网关注入 openid；服务端签发 2h JWT 与 7d 刷新令牌；openid 不下发前端。"

---

## 5. 技术栈

| 层次 | 选型 | 说明 |
|---|---|---|
| 小程序 | 原生 WXML/WXSS/JS + Vant Weapp 1.x | 与 SRS 一致；npm 构建 `miniprogram_npm` |
| 服务端 | Java 17 + Spring Boot 3.x | 云托管 Java 模板；Maven |
| Web | Spring Web (REST) + Jakarta Validation | 统一响应/异常处理 |
| 安全 | Spring Security + JWT | 过滤器链 + `@PreAuthorize` |
| ORM | MyBatis-Plus 3.5.x | CRUD、分页、条件构造；复杂查询写 XML |
| 迁移 | Flyway | `V1__init.sql` 起，禁止手工改表 |
| 数据库 | MySQL 8.0 | utf8mb4；InnoDB；`DATETIME(3)` |
| 连接池 | HikariCP | 最大 10，演示期足够 |
| 文档 | springdoc-openapi | 仅 dev 开启 Swagger UI；契约以 `03-api-permissions-events.md` 为准 |
| 测试 | JUnit 5 + Mockito + Testcontainers MySQL + MockMvc | 状态机/匹配/CSV/确认事务必须单测 |
| 构建 | Maven + Docker 多阶段 | `maven:3.9-eclipse-temurin-17` → `eclipse-temurin:17-jre` |
| LLM | OpenAI 兼容 HTTP API | DeepSeek/通义可切换；3s 超时；模板降级 |
| CI | GitHub Actions | 编译 + 单测；部署先用云托管控制台/CLI，P1 再做自动部署 |

> ORM 如果团队更熟 JPA，可换成 Spring Data JPA；本文的约束（唯一索引、`FOR UPDATE`、Flyway）不变。不要在项目中途换。

---

## 6. 外部依赖与降级

| 依赖 | 用途 | 失败时 |
|---|---|---|
| 云托管网关 | 注入 openid | 小程序提示"服务暂时不可用"，不清空本地登录态 |
| 微信订阅消息 | 事件触达 | 落站内消息（BR-18），不阻塞业务事务 |
| 微信内容安全 `msgSecCheck` | 文本审核 | 演示期 fail-open + 告警；上线前改 fail-close（见开放决策 D18） |
| LLM API | 推荐理由/润色 | 固定模板文案；不影响发帖/申请/确认 |
| 云托管 MySQL | 数据 | 事务回滚；健康检查失败告警 |
| 定时触发 | 到期/提醒/清理 | 任务幂等，可手动补跑；到期判断同时用 `expires_at` 兜底 |

---

## 7. 风险与缓解

| 风险 | 缓解 |
|---|---|
| 云托管冷启动导致首屏慢 | 演示周最小实例 1；健康检查预热 |
| `callContainer` 真机/体验版联调踩坑 | 第 1 周就打通"登录 + 一个列表"链路；不要等到最后 |
| 订阅消息模板未申请/审核不过 | 第 1 周在公众平台申请 5 个模板；没有模板时只走消息中心 |
| 内容安全接口额度/权限不足 | 测试号可能不支持；尽早用真实 AppID 验证；保留 fail-open 开关 |
| MySQL Serverless 连接数/冷启动 | Hikari 最大 10；避免长事务；确认云托管 MySQL 规格 |
| 本地与线上行为不一致 | 同一套 Flyway、同一套 DTO；本地 Mock 只用于外部接口 |
| 密钥泄露 | 只放云托管环境变量；`.env` 入 `.gitignore`；泄露立即轮换 |
| 费用超预期 | 免费额度 3 个月；日常最小实例 0；LLM 日限 10 次/人、月预算 ¥50 |
| 微信主体/类目/认证未完成 | 第 1 周确认 AppID 状态；体验版先跑，别等上线 |

---

## 8. 对 SRS 的修改清单（v1.4）

| SRS 位置 | 现状 | 改为 |
|---|---|---|
| §3.1 S4 | 原生小程序 + Spring Boot3 + MySQL | 原生小程序 + **微信云托管** + Spring Boot3 + MySQL |
| §4.1 | 服务器域名备案、审核预留 3–5 天 | 去掉"服务器域名备案"；保留主体认证、服务类目、订阅消息模板；补"云托管环境/服务配置" |
| §5.2 上下文图 | 小程序 → HTTPS+JSON → 服务端 | 小程序 → **callContainer（微信专有链路）** → 云托管服务端 |
| §7.3 M-5 | Docker Compose 一键起后端 | 本地 Docker Compose + **云托管部署**；保留 MySQL/Nginx 说明中与现状相符的部分 |
| §7.2 SEC-1 | code2session + 令牌 | 云托管网关注入 openid + JWT/刷新令牌 |
| §2.8 | v1.3 | 增加 v1.4 修订记录 |

---

## 9. 待确认

见 `04-open-decisions.md`。其中与本文件直接相关的是：D1 云托管（已定）、D9 管理员白名单、D18 内容安全失败策略、D19 邀请是否限同课程。
