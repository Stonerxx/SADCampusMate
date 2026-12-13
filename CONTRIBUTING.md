# 团队开发约定与分工（v1.0）

> 状态：已确认 · 2026-12-13
> 适用：CampusMate 课程项目 Part III 实现阶段
> 原则：轻量、可执行、不搞形式主义；3 人项目，规则越少越好，但**主线只有一条**。

## 0. 角色（已确认）

| 成员 | 角色 | 负责 |
|---|---|---|
| 赵恩泽 | 后端 owner / 集成 / 部署 | `server/`、数据库、云托管、微信接口；review 所有后端 PR；AI 生成的 Java 由他把关 |
| 孙铭坤 | 前端 A（建议） | 首页/搜索/帖子发布/详情；与雷凯互补 review |
| 雷凯 | 前端 B（建议） | 申请/邀请/消息/个人中心/管理端；与孙铭坤互补 review |

> 前端 A/B 的具体页面归属可由两人互换，只要在开工前把 §8.1 的模块认领写进看板即可。

---

## 1. 仓库结构

```text
SADCampusMate/
├─ README.md                  # 项目说明（建议重写，见 SRS v1.3 diff §7）
├─ docs/
│  ├─ CampusMate_SRS.md       # 需求基线
│  ├─ CampusMate_SRS_v1.3_diff.md
│  ├─ design/                 # P0 设计（已冻结）
│  └─ proposal.md             # 原 README 选题提案（建议归档）
├─ miniprogram/               # 小程序
│  ├─ app.js / app.json / app.wxss
│  ├─ pages/                  # 学生端 + admin/
│  ├─ components/
│  ├─ services/api.js         # 统一请求封装，页面不直接 wx.request
│  ├─ utils/
│  └─ config/env.js           # local/cloud 切换
├─ server/                    # Spring Boot
│  ├─ src/main/java/com/campusmate/
│  │  ├─ auth/ user/ course/ post/ application/ invitation/
│  │  ├─ membership/ message/ ai/ admin/ job/ common/
│  │  └─ CampusMateApplication.java
│  ├─ src/main/resources/
│  │  ├─ application.yml
│  │  ├─ application-local.yml
│  │  └─ db/migration/        # Flyway
│  └─ src/test/java/...
├─ scripts/                   # 本地脚本、CSV 样例
├─ docker-compose.yml         # 本地 MySQL
└─ .env.example               # 环境变量样例，不含真实密钥
```

规则：

- 一个功能只在一个包/一个页面目录里改，跨模块改动在 PR 里说明。
- `docs/` 与代码同仓；设计变更先改 `docs/design/`，再改代码。
- 不提交 `target/`、`node_modules/`、`miniprogram_npm/`、`.env`、密钥、数据库文件。

---

## 2. 分支与提交

### 2.1 分支

| 分支 | 用途 | 规则 |
|---|---|---|
| `main` | 可运行版本 | 保护分支；只通过 PR 合并 |
| `feat/<module>-<short>` | 新功能 | 例：`feat/post-create`、`feat/app-review` |
| `fix/<module>-<short>` | 修 bug | 例：`fix/contact-leak` |
| `docs/<topic>` | 文档 | 例：`docs/srs-v1.3` |
| `design/<topic>` | 设计 | 例：`design/p0-baseline` |

- 分支从 `main` 拉，合并前先 `rebase main`（或 merge，团队统一一种）。
- 一个 PR 只做一件事；超过 ~400 行（不含生成文件）考虑拆。
- 不直接 push `main`；不 force push 已共享的分支。

### 2.2 提交信息

用 Conventional Commits，中文描述可以：

```text
feat(post): 发布招募帖接口
fix(application): 修复并发通过导致超卖
docs(design): 冻结 P0 数据模型
test(matching): 补技能重叠用例
chore(ci): 加 GitHub Actions 编译
```

- 一个提交一个逻辑变更；不要 `update`、`fix bug` 这种。
- 提交前跑本地检查（见 §6）。

### 2.3 PR

PR 描述模板：

```markdown
## 做了什么
## 为什么
## 怎么验证（命令/页面路径/截图）
## 影响面（API/DB/文档）
## AI 使用（工具、用途、人工改了哪里）
```

- 至少 1 人 review；后端 PR 必须由后端 owner review。
- 合并方式：Squash merge；合并后删分支。
- 涉及 API/DB 变更的 PR，必须同时改 `docs/design/03-api-permissions-events.md` 或 `01-domain-model.md`。

---

## 3. 代码风格

### 3.1 Java / Spring Boot

- 包按功能分（`post`, `application`, ...），不要按 `controller/service/mapper` 全局分层。
- Controller 只做参数校验 + 调 Service + 返回 DTO；业务规则在 Service。
- Entity 不直接返回前端；用 DTO/VO。`ContactDTO` 只由 `ContactService` 构造。
- `@Transactional` 放在 Service 的写方法；事务里不调微信/LLM/文件。
- 统一异常：`BizException(code, message)` + `@RestControllerAdvice`；不要到处 try/catch。
- 参数校验用 Jakarta Validation（`@NotBlank`, `@Min`, `@Max`）。
- 日志用 SLF4J，禁止 `System.out`；不打印手机号/QQ/openid。
- 命名：类 `PascalCase`，方法/字段 `camelCase`，常量 `UPPER_SNAKE`，表/列 `snake_case`。
- 格式化：IntelliJ 默认 + 4 空格；可选 Spotless（P1）。

### 3.2 小程序 / JavaScript

- 页面只做渲染和事件；请求统一走 `services/api.js`。
- `services/api.js` 统一处理：baseURL、token、401 刷新、错误 toast、loading。
- 页面数据字段用 `camelCase`；与后端 DTO 对齐。
- 组件放 `components/`，可复用才抽；不要为 3 个页面造框架。
- 样式用 WXSS + rpx；颜色/字号抽到 `app.wxss` 变量。
- 格式化：Prettier（2 空格、单引号、无分号可按团队习惯统一）；ESLint 基础规则。

---

## 4. 数据库与接口

- 只通过 Flyway 迁移改表；禁止手改线上表。
- 迁移文件：`V<序号>__<snake_case>.sql`，只增不删；删列先停用再删。
- 表/列 `snake_case`；索引 `idx_`，唯一键 `uk_`，外键 `fk_`。
- 写接口必须校验资源归属（SEC-4）；列表不 `SELECT` 联系方式。
- API 契约以 `docs/design/03-api-permissions-events.md` 为准；改接口先改文档，再改代码。
- 新增错误码先加到文档 §6，再实现；前端按 `code` 处理，不靠文案。

---

## 5. 环境与密钥

| 环境 | 用途 | 配置 |
|---|---|---|
| local | 日常开发 | `application-local.yml` + Docker MySQL；`X-DEV-OPENID` |
| dev | 联调 | 云托管 dev 服务 + dev MySQL；真实 AppID |
| prod | 演示/答辩 | 云托管 prod 服务 + prod MySQL |

- 密钥只放云托管环境变量或本地 `.env`；`.env` 已在 `.gitignore`。
- `.env.example` 只放占位符。
- 公开仓库尤其注意：LLM key、微信 secret、JWT secret、数据库密码一律不入库。
- 泄露立即轮换，并在群里说明。

---

## 6. 测试与完成标准

### 6.1 必须有的测试

| 模块 | 测试 |
|---|---|
| 状态机 | 合法/非法迁移、重复点击、满员/过期/关闭 |
| 名额事务 | 并发通过不超卖；BR-23 批量失效 |
| BR-24 | 同帖申请+邀请互斥；一方确认后另一方失效 |
| 匹配 | 权重、缺失字段、并列排序、事实文案 |
| CSV | 去重、错误行、2MB、幂等 |
| 联系方式 | 未确认 403；列表 DTO 无手机号/QQ；结束后 403 |
| 权限 | 非作者不能审批；非成员不能看 contacts |

工具：JUnit 5 + Mockito + Testcontainers MySQL + MockMvc；覆盖率目标 ≥70%（只要求核心模块，不要求全仓）。

### 6.2 本地检查

```bash
# 后端
cd server && ./mvnw test
# 前端
cd miniprogram && npm run lint
```

提交前至少跑一次受影响的测试；PR 里写命令和结果。

### 6.3 Definition of Done

- [ ] 功能按 UC/BR 走通，异常分支有提示。
- [ ] 新增/修改的接口与文档同步。
- [ ] 核心逻辑有测试，CI 绿。
- [ ] 没有联系方式泄露、没有密钥入库。
- [ ] 演示路径能走通（登录→发帖→申请→确认→看联系方式）。
- [ ] PR 已 review 并合并。

---

## 7. 文档与 AI 使用

- 每份文档一个 owner：SRS、00/01/02/03/04、README、AI 日志。
- 文档改动走 PR；编号/术语变更全局搜索。
- AI 生成代码可以，但：
  - PR 里写清用了什么工具、做了什么、人工改了哪里；
  - 生成代码必须能解释关键逻辑，尤其是事务/状态机/权限；
  - 不把密钥、手机号、QQ、openid 贴进 prompt；
  - 建议在 `docs/ai-log.md` 记一行（日期/用途/验证方式），答辩和 SRS §11 都能用。

---

## 8. 分工建议（3 人）

### 8.1 推荐：1 后端 owner + 2 前端 owner

| 角色 | 负责 | 具体 |
|---|---|---|
| A 后端/集成/部署：**赵恩泽** | `server/`、数据库、云托管、微信接口 | 登录/JWT、课程 CSV、帖子/申请/邀请/名额事务、消息、LLM、部署；review 所有后端 PR |
| B 前端 A：**孙铭坤** | 首页/搜索/帖子发布/详情 | 双信息流、筛选、发布表单、匹配展示、联系方式三态 |
| C 前端 B：**雷凯** | 申请/邀请/消息/个人中心/管理端 | 申请审核、邀请处理、消息中心、个人资料、CSV 导入页 |

- 后端 owner 不需要手写每一行 Java，但必须能看懂、能 review、能改关键逻辑；AI 生成的 Java 由他把关。
- B/C 互相 review 前端；A review 后端；API 变更三人一起看。
- 每周轮一次 30 分钟交叉走查，避免"只有一个人懂"。
- 前端页面归属可互换；以看板认领为准，避免两人改同一页面。

### 8.2 备选：纵向切片

| 切片 | 内容 |
|---|---|
| 切片 1 | 账号 + 个人资料 + 课程目录 |
| 切片 2 | 发帖 + 搜索 + 详情 + 匹配 |
| 切片 3 | 申请/邀请 + 名额事务 + 消息 |

每人一个切片，端到端（页面 + 接口 + 表），A 兼任后端 reviewer。优点：耦合少、每个人都能讲全流程；缺点：三人都要碰 Java，API 一致性风险高。**如果 B/C 完全不想碰 Java，选 8.1；如果都想学后端，选 8.2。**

### 8.3 不建议

- 按"前端/后端/测试"硬切，测试没有独立工作量，最后会变成一个人兼。
- 三个人同时改同一张表/同一个 Service；先按模块认领，跨模块改动先沟通。

---

## 9. 节奏

| 时间 | 事项 |
|---|---|
| 每周一 20:00 | 30 分钟站会：上周完成/本周计划/阻塞 |
| 每天 | 群里异步同步；PR 当天 review |
| 每周五 | 合并到 `main`，跑一遍演示路径；更新看板 |
| 里程碑前 2 天 | 冻结功能，只修 bug；准备演示数据 |

看板列：`Backlog / This Week / In Progress / Review / Done`。一个卡片 = 一个 PR 能完成的事。

---

## 10. 已确认的分工与规则

1. **后端 owner：赵恩泽**（负责 `server/`、数据库、云托管、微信接口；review 所有后端 PR）。
2. **前端：孙铭坤、雷凯**（页面归属见 §0，可按看板互换；互相 review）。
3. **分支/PR 规则：按 §2 执行**（`main` 保护 + 1 review + squash merge + 删除分支）。
4. **分工模式：8.1**（1 后端 owner + 2 前端 owner）。

---

## 11. GitHub 仓库设置（owner 一次性）

> 说明：仓库文件（PR 模板、Issue 模板、本文件）已经就位；**分支保护是 GitHub 仓库设置，需要在有 admin 权限的账号下执行一次**。
> 当前环境没有 `gh`/token，不能替你点；用下面任一方式完成。

### 11.1 网页操作（推荐，2 分钟）

1. 打开 `https://github.com/Stonerxx/SADCampusMate/settings/branches`。
2. `Add branch protection rule`，Branch name pattern 填 `main`。
3. 勾选：
   - [x] Require a pull request before merging
     - [x] Require approvals → `1`
     - [x] Dismiss stale pull request approvals when new commits are pushed
   - [x] Require conversation resolution before merging
   - [x] Require linear history
   - [x] Do not allow bypassing the above settings（Enforce for administrators）
   - [ ] Require status checks（暂不勾；等 CI 进仓库后再勾 `build`）
4. 取消勾选 `Allow force pushes`、`Allow deletions`。
5. 保存。
6. 到 `Settings → General → Pull Requests`：
   - [x] Allow squash merging
   - [ ] Allow merge commits
   - [ ] Allow rebase merging
   - [x] Automatically delete head branches

### 11.2 脚本操作（有 token 时）

```powershell
$env:GITHUB_TOKEN = "ghp_xxx"   # 需要 repo admin 权限，不要提交
# 有 PowerShell 7：
pwsh ./scripts/setup-github.ps1 -Repo "Stonerxx/SADCampusMate" -Branch "main"
# 只有 Windows PowerShell 5.1：
powershell -ExecutionPolicy Bypass -File ./scripts/setup-github.ps1 -Repo "Stonerxx/SADCampusMate" -Branch "main"
```

脚本会设置：squash-only、自动删分支、`main` 保护（1 approval、dismiss stale、linear history、禁止 force push/删除、enforce admins）。公开仓库不需要 GitHub Pro；私有仓库的分支保护可能需要 Pro。

### 11.3 之后补的（等有 GitHub 用户名/CI）

- `.github/CODEOWNERS`：拿到三人 GitHub 用户名后，把 `server/` 指给赵恩泽、`miniprogram/` 指给两位前端；再把 `require_code_owner_reviews` 打开。
- CI：后端骨架进仓库后加 `build` workflow，把 `build` 设为 required status check。
- 看板：`Backlog / This Week / In Progress / Review / Done`，一个卡片 = 一个 PR 能完成的事。

---

## 12. 首批 Issue（建议按此建卡）

| # | 任务 | Owner | 备注 |
|---|---|---|---|
| 1 | 仓库骨架：`server/` + `miniprogram/` + `docker-compose.yml` | 赵恩泽 | 先跑通 `GET /health` |
| 2 | 云托管环境/服务/MySQL + 环境变量 | 赵恩泽 | 第 1 周打通 `callContainer` 登录 |
| 3 | Flyway V1：全部表 + 索引 | 赵恩泽 | 对照 `01-domain-model.md` |
| 4 | 登录/JWT/个人资料接口 | 赵恩泽 | 对照 `03` §2.1 |
| 5 | 小程序壳 + `services/api.js` + 首页空态 | 孙铭坤 | 先接 Mock |
| 6 | 发布招募帖/求组帖页面 | 孙铭坤 | 对照 `03` §3.2/§3.3 |
| 7 | 申请审核/邀请/消息中心页面 | 雷凯 | 对照 `03` §2.5/§2.6 |
| 8 | 个人资料/联系方式设置页 | 雷凯 | 对照 `03` §2.1、UC-20 |
| 9 | PR 模板/分支保护/看板 | 赵恩泽 | 本文件 §11 |

> 第 1 周目标：**callContainer 登录 + 首页列表（Mock 或真接口）** 能跑通；不要先铺全部页面。
