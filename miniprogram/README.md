# CampusMate 小程序（前端 A 骨架）

> 负责：孙铭坤（前端 A） · 范围：首页 / 搜索筛选 / 发布招募帖 / 发布求组帖 / 帖子详情 / 申请加入
> 状态：Mock 可跑；真实后端只接了登录、个人资料、课程目录（赵恩泽已完成），帖子接口待后端补。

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

```bash
# 1. 起 MySQL
docker compose up -d mysql

# 2. 起后端（需要 Maven；也可以在 IDEA 里跑 CampusMateApplication）
cd server
mvn spring-boot:run
```

后端默认 `local` profile，Flyway 会自动建表；登录接口接受 `X-DEV-OPENID`（`config.local.devOpenid`，默认 `dev-sun`）。

## 3. 页面

| 页面 | 路径 | 说明 |
|---|---|---|
| 首页 | `pages/home/home` | 双信息流（招募团队 / 找团队）、搜索、筛选、卡片 |
| 详情 | `pages/post-detail/post-detail` | 帖子详情、匹配分析、联系方式锁定、申请加入弹层 |
| 发布 | `pages/post-create/post-create` | 招募帖 / 求组帖表单、技能标签、时间片、有效期 |
| 消息 | `pages/messages/messages` | 占位，前端 B 接入 |
| 我的 | `pages/me/me` | 登录态占位，前端 B 接入 |

## 4. 已对齐的后端契约

只用了赵恩泽已实现的接口：

- `POST /api/v1/auth/login`、`/auth/refresh`、`/auth/logout`
- `GET/PATCH /api/v1/me`、`PUT /me/skills`、`GET/PUT /me/contact`
- `GET /api/v1/courses`

帖子/申请/邀请接口后端还没实现，当前走 `services/mock.js`。接口就绪后，把 `config.mode` 改成 `local`，并确认 `services/api.js` 里的路径与 `docs/design/03-api-permissions-events.md` 一致。

## 5. 已知限制 / 下一步

- 未接 Vant Weapp，先用原生组件，避免 npm 构建阻塞；后续按需引入。
- 消息、个人中心、我的帖子、申请审核、邀请处理由前端 B 负责，当前是占位页。
- 发布/申请在真实模式下会 404（后端未实现），Mock 模式可完整体验。
- 匹配分数/理由是前端 mock 的规则计算，只用于 UI 演示；正式算法见 `docs/design/03` §8。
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
