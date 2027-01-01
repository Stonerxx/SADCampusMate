# CampusMate 微信小程序

> 前端 A：孙铭坤（首页 / 搜索筛选 / 发布 / 详情 / 申请）；前端 B：个人中心 / 组队管理 / 消息 / 课程导入。
> 状态：默认 Mock 可跑；后端完整实现已合入，切 `local` 可联调真实接口。

首页、搜索筛选、发布和详情由前端 A 负责。个人中心、组队管理、消息和课程导入由前端 B 负责。默认使用 Mock 数据，切换到 `local` 可连接本地后端。

在仓库根目录使用 Node.js 18 或以上运行 `node scripts/smoke/frontend-b.js`。脚本模拟微信 API 和网络响应，不需要启动数据库。真实接口联调按下方步骤进行。

## 1. 在微信开发者工具里打开

1. 微信开发者工具 → 导入项目 → 选择仓库根目录 `SADCampusMate/`（不是 `miniprogram/`）。
2. `project.config.json` 已设置 `miniprogramRoot: "miniprogram/"`。
3. AppID：
   - 仓库里的 `project.config.json` 保持 `touristappid` 占位；
   - 本地导入时可以点“测试号”，DevTools 会自动填一个测试 AppID；
   - 要用真实登录/云托管/订阅消息，再换成团队注册的小程序 AppID。
4. 右上角「详情 → 本地设置」勾选 **不校验合法域名**（本地联调 `http://localhost:8080` 需要）。

### 关于测试号 AppID

- 测试号是微信分配给**个人微信号**的，每个开发者可以有自己的；不是整个项目固定，也不会每次进入都换。
- 它适合本地页面/接口调试；云托管、订阅消息、上传审核等以正式 AppID 为准。
- DevTools 会把你的测试号写进 `project.config.json`；这是**本地改动，不要提交**。
  建议 `git status` 看到 `project.config.json` 变红时，不要 `git add .` 把它带进 PR。
- 团队要统一联调时，注册一个正式小程序 AppID，再一起替换。

## 2. 运行模式

改 `miniprogram/config/env.js` 的 `MODE`：

| 模式 | 用途 | 说明 |
|---|---|---|
| `mock`（默认） | 先做页面/答辩 Demo | 不连后端，用 `services/mock.js` 的数据 |
| `local` | 连本地 Spring Boot | 需要后端跑在 `http://localhost:8080`；登录用 `X-DEV-OPENID` |
| `cloud` | 连微信云托管 | 填 `cloud.envId`，用 `wx.cloud.callContainer` |

### 本地后端（local 模式）

按 [`server/README.md`](../server/README.md) 启动：

```bash
# 1. 建库（只需一次）
mysql -uroot -p < scripts/setup-db.sql
# 2. 复制本地配置（已有本地配置请保留）
cp -n server/src/main/resources/application-local.yml.example server/src/main/resources/application-local.yml
# 3. 起后端（需要 JDK 17 + Maven）
cd server
mvn spring-boot:run
```

后端默认 `local` profile，Flyway 自动建表；登录接口接受 `X-DEV-OPENID`（`config.local.devOpenid`，默认 `dev-sun`）。
本地默认 `WX_MOCK=true`、`AI_MOCK=true`，不需要真实微信/LLM 密钥。

然后把 `config/env.js` 的 `MODE` 改成 `local`，重启/重新编译小程序；如果之前是 mock 登录态，清一下 DevTools 缓存再进，避免用 mock token 调真实接口。
开发者工具需勾选“不校验合法域名”；真机调试在右上角打开调试模式。

> 新建的本地库只有课程目录，没有帖子；先用小程序发一条招募帖/求组帖，或用 `scripts/smoke/` 里的请求样例创建测试数据。

## 3. 页面

| 页面 | 路径 | 说明 |
|---|---|---|
| 首页 | `pages/home/home` | 双信息流（招募团队 / 找团队）、搜索、筛选、卡片 |
| 详情 | `pages/post-detail/post-detail` | 帖子详情、匹配分析、联系方式状态/查看、申请加入弹层；支持订阅消息跳转的 `teamPostId`/`seekPostId` 参数 |
| 发布 | `pages/post-create/post-create` | 招募帖 / 求组帖表单、技能标签、时间片、有效期 |
| 校园搭子 | `pages/buddy/buddy` | 首页进入广场，按分类、状态、内容或地点查找。我的 → 我的搭子帖可查看自己发布的帖子 |
| 发布搭子帖 | `pages/buddy-create/buddy-create` | 选择活动分类，填写内容，可选见面时间、地点与人数上限 |
| 搭子联系方式 | `pages/buddy-exchange/buddy-exchange` | 从消息、搭子详情或我的进入，处理申请或停止共享 |
| 搭子详情 | `pages/buddy-detail/buddy-detail` | 他人给开放帖留言，作者确认关帖，支持从消息中心返回原帖 |
| 消息 | `pages/messages/messages` | 未读计数、全部已读、消息跳转 |
| 我的 | `pages/me/me` | 资料卡、我的组队入口、课程管理员入口 |
| 资料与隐私 | `pages/profile/profile` | 年级选择、技能标签、联系方式及可见性 |
| 我的帖子 | `pages/my-posts/my-posts` | 按招募帖/求组帖筛选，暂停、恢复、延期、关闭、解散及队友入口 |
| 收到的入队申请 | `pages/received/received` | 按招募帖汇总待审核数量 |
| 申请与邀请 | `pages/records/records` | 我发出的申请、收到的邀请、收到的入队申请、我发出的邀请及历史记录 |
| 邀请同学 | `pages/invite/invite` | 选择候选人并发送邀请 |
| 查看队友 | `pages/team/team` | 查看当前成员授权公开的联系方式 |
| 课程导入 | `pages/course-import/course-import` | 管理员上传 CSV、查看导入历史 |

> 课程管理员只是在普通账号上多出课程导入权限；组队、申请、邀请、消息等学生功能仍正常可用，课程管理入口对管理员额外显示。

## 4. 接口与联调

接口由 `services/api.js` 统一调用，路径和权限见 [接口设计](../docs/design/03-api-permissions-events.md)。本地联调可切换开发账号，依次验证发布、申请、审批、查看队友和退队；确认前和退队后，联系方式接口应拒绝访问。

前端 A 已接/对齐的接口（实现见 `server/`）：

- `POST /auth/login`、`/auth/refresh`、`/auth/logout`
- `GET /courses`、`GET /me`、`GET /me/posts`、`PATCH /me`、`PUT /me/skills`、`GET/PUT /me/contact`
- `GET /team-posts`、`GET /team-posts/{id}`、`POST /team-posts`、`POST /team-posts/{id}/applications`
- `GET /seek-posts`、`GET /seek-posts/{id}`、`POST /seek-posts`
- `POST /ai/polish`、`POST /ai/match-reason`
- `GET /team-posts/{id}/contacts`
- `GET /notifications/settings`、`POST /notifications/subscribe`

联调时的几个契约点：

- `keyword` 只搜标题/课程/角色要求（招募帖）或期望角色（求组帖），**不搜简介/自我介绍**；技能用 `skill` 参数。
- `timeSlot`（单个时间片）在 `/seek-posts` 与 `/team-posts` 均支持；首页时间筛选同时作用于招募帖和找团队帖。
- 招募帖匹配统一口径：优先本人同课程有效求组帖（`seekPostId` 或自动取最近一条），没有时用个人资料（含 `/me` 的默认时段 `timeSlots`）；`match.source`（`SEEK_POST`/`PROFILE`）与 `match.maxScore`（100/35/50）标明来源与上限，首页列表与详情均展示。
- 订阅消息跳转路径是 `pages/post-detail/post-detail?teamPostId=…` 或 `?seekPostId=…`，详情页已兼容。
- 微信订阅授权在对应操作里按需触发：申请加入→审核结果（T2），发布招募帖→新申请（T1），发布求组帖→收到邀请（T3），发送邀请→邀请结果（T4）；消息页只展示站内消息。
- 课程队友联系方式只在 `GET /team-posts/{id}/contacts` 返回；详情页仅在 `contactStatus=AVAILABLE` 时显示“查看”。
- 前端 B 的个人中心、组队、消息和课程导入共用 `api.account` 等封装；申请审核列表后端已返回申请人技能与 `match`（UC-10 匹配度，与首页/详情同口径）。

### 校园搭子联调

- 通过 `api.account` 调用 `/buddy-posts` 的列表、创建、详情、留言与关闭接口。留言仅写入作者的站内消息，不发送微信提醒，不自动建立成员关系。接口不提供回复或重新开放。
- Mock 模式从首页进入广场，搜索“图书馆”可给他人留言。“我的搭子帖”有开放和已关闭示例。消息中心预置了一条已读搭子留言，点开可回到自己的运动帖。
- Local 模式使用已迁移到 V6 的后端。用两个开发身份分别发布和留言，再切回作者，验证未读数、跳转和关帖。切换身份时需清理原登录态再登录。
- 搭子留言默认不申请交换。打开“同时申请交换联系方式”，选择手机号或 QQ 并确认，作者同意后才能互看所选类型。双方均可停止共享，关帖只终止待处理申请。改号或删除号码使对应授权失效。课程队友开关独立。
- Mock 演示收件流程可在“资料与隐私”填写虚构 QQ 并保存，点消息中心预置的林一交换申请。发件流程可用自习帖申请后撤回。重新编译会重置模拟数据。真实授权与第三人权限测试见 `scripts/smoke/buddy-exchange.py`。
- 接口暂不提供按作者查询。“我的搭子帖”按页筛选 `isAuthor`。连续三页没有本人的记录且仍有后续页时，显示继续查找入口。发布后可从详情直接查看我发布的帖子，原广场保留筛选。
- 正文、地点和留言由前后端分别检查常见联系方式。成功留言后仅在本机按环境、账号和帖子缓存已发送标记，可主动再次留言。清除缓存或更换设备后不会保留提示。

## 5. 已知限制

- 已接入 2026-12-26 后端补充：首页时间筛选作用于 `/team-posts`、资料页保存并预填默认 `timeSlots`、消息中心移除已读消息、申请审核展示申请人技能与 `match` 匹配度（分数/来源/理由/facts）。
- `keyword` 不搜技能；技能用筛选器的 `skill` 条件。若要让关键词也搜技能，需要后端补查询（当前按契约保持）。
- 本地微信推送使用模拟服务，真机订阅需正式 AppID 和模板。Mock 课程导入仅返回演示结果，CSV 解析需连接后端。
- 未接 Vant Weapp，先用原生组件，避免 npm 构建阻塞；后续按需引入。
- Mock 模式仍保留（默认），方便没后端的同学/答辩演示；切 `local` 前确认后端已启动。
- 不要提交个人测试 AppID、联调模式切换或本地私有配置。

## 6. 目录

```text
miniprogram/
├─ app.js / app.json / app.wxss
├─ config/env.js          # mock/local/cloud 切换
├─ assets/tabbar/         # tabBar 图标
├─ services/
│  ├─ api.js              # 登录、课程、帖子、申请
│  ├─ auth.js             # 登录态
│  ├─ buddy-mock.js       # 校园搭子演示数据
│  ├─ account-mock.js     # 个人中心和组队业务模拟数据
│  └─ mock.js             # 演示数据 + mock 匹配
├─ utils/format.js        # 时间/状态/标签格式化
└─ pages/
   ├─ home/
   ├─ buddy/、buddy-create/、buddy-detail/、buddy-exchange/
   ├─ post-detail/
   ├─ post-create/
   ├─ messages/
   ├─ me/、profile/
   ├─ my-posts/、received/、records/
   └─ invite/、team/、course-import/
```
