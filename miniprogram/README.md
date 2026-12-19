# CampusMate 小程序（前端 A 骨架）

> 负责：孙铭坤（前端 A） · 范围：首页 / 搜索筛选 / 发布招募帖 / 发布求组帖 / 帖子详情 / 申请加入
> 状态：默认 Mock 可跑；后端完整实现已合入，切 `local` 可联调真实接口。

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
mysql -uroot -p < ../scripts/setup-db.sql
# 2. 复制本地配置
cp server/src/main/resources/application-local.yml.example server/src/main/resources/application-local.yml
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
| 消息 | `pages/messages/messages` | 占位，前端 B 接入 |
| 我的 | `pages/me/me` | 登录态占位，前端 B 接入 |

## 4. 已对齐的后端契约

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
- `timeSlot` 目前只有 `/seek-posts` 支持；`/team-posts` 暂不支持时间筛选，首页已按此提示。
- 招募帖详情会优先用本人同课程的有效求组帖算匹配（`seekPostId`）；没有求组帖时用个人资料简化匹配。
- 订阅消息跳转路径是 `pages/post-detail/post-detail?teamPostId=…` 或 `?seekPostId=…`，详情页已兼容。
- 联系方式只在 `GET /team-posts/{id}/contacts` 返回；详情页仅在 `contactStatus=AVAILABLE` 时显示“查看”。

## 5. 已知限制 / 下一步

- 招募帖列表暂不支持时间筛选（后端契约），前端已把筛选提示改为“仅找团队”。
- `keyword` 不搜技能；技能用筛选器的 `skill` 条件。若要让关键词也搜技能，需要后端补查询。
- 消息、个人中心、我的帖子、申请审核、邀请处理由前端 B 负责，当前是占位页；B 可以直接复用 `api.js` 的 `getMyPosts`、`getNotificationSettings`、`subscribeNotifications`。
- 订阅消息真机下发需要正式 AppID + 公众平台模板；本地默认 `WX_MOCK=true`，只走站内消息链路。
- 未接 Vant Weapp，先用原生组件，避免 npm 构建阻塞；后续按需引入。
- Mock 模式仍保留（默认），方便没后端的同学/答辩演示；切 `local` 前确认后端已启动。
- `project.private.config.json` 已 gitignore，不要提交本地私有配置。

## 6. 目录

```text
miniprogram/
├─ app.js / app.json / app.wxss
├─ config/env.js          # mock/local/cloud 切换
├─ assets/tabbar/         # tabBar 图标
├─ services/
│  ├─ api.js              # 登录、课程、帖子、申请
│  ├─ auth.js             # 登录态
│  └─ mock.js             # 演示数据 + mock 匹配
├─ utils/format.js        # 时间/状态/标签格式化
└─ pages/
   ├─ home/
   ├─ post-detail/
   ├─ post-create/
   ├─ messages/           # 占位（前端 B）
   └─ me/                 # 占位（前端 B）
```
