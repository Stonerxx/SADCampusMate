# 3. Prototype and PoC（原型与代码）

## 3.1 代码仓库

- [代码仓库](https://github.com/Stonerxx/SADCampusMate)，课程组队与搭子基础接口见 main，截至 #19。搭子小程序及授权见 `feat/campus-buddy`。
- 目录：`miniprogram/`（微信小程序）、`server/`（Spring Boot 后端）、`docs/`（需求/设计/实验/本提交材料）、`scripts/`（冒烟脚本、AI POC 语料与 runner、建库 SQL）

## 3.2 运行说明

完整步骤见 `server/README.md` 与 `miniprogram/README.md`，摘要如下：

```bash
# 后端（JDK 17+，本地 MySQL 8；表结构由 Flyway 自动迁移 V1–V6）
mysql -uroot -p < scripts/setup-db.sql            # 建库建账号（一次）
cd server && cp src/main/resources/application-local.yml.example \
  src/main/resources/application-local.yml        # 本地配置（已 gitignore）
mvn spring-boot:run                                # http://localhost:8080，Swagger: /swagger-ui.html

# 本地模拟登录（仅 local profile 生效）
curl -X POST http://localhost:8080/api/v1/auth/login -H "X-DEV-OPENID: demo-001"

# 前端：微信开发者工具导入仓库根目录（project.config.json 已设 miniprogramRoot）
# miniprogram/config/env.js 选模式：mock（演示，不连后端）/ local（连本地后端）/ cloud（云托管）

# 测试与冒烟
# 从仓库根目录运行，接口脚本需要另行启动本地服务
(cd server && mvn test)                          # 112 项通过，Docker 已启用
node scripts/smoke/frontend-b.js                  # 17 组通过

bash scripts/smoke/ai/ai-smoke.sh                 # AI 切片
bash scripts/smoke/notify/notify-smoke.sh         # 订阅消息
bash scripts/smoke/pr10-e2e.sh                    # 前后端契约端到端 43 项断言
bash scripts/smoke/buddy-e2e.sh                   # 搭子 30 项断言
python3 scripts/smoke/buddy-exchange.py           # 三账号授权、并发及撤销
```

> Windows 注意：Git Bash 控制台 GBK 编码，中文 JSON 请求体需用 UTF-8 文件 `--data-binary @file` 传（server/README 有说明，冒烟脚本已内置处理）。

## 3.3 部署状态

**尚未部署**：无线上访问地址与体验账号。本地（真实 MySQL）已验证；云托管 `prod` profile、环境变量清单与定时触发配置已就绪（server/README「部署」节），Dockerfile 与云托管控制台部署待执行（见 05）。答辩演示用 local 模式（开发者工具 + 本地后端）或答辩周内完成云托管部署，二者任选，见 05 计划。

## 3.4 实现覆盖说明

**已实现（后端）**——15 个 Controller、71 个 HTTP 映射方法（交换的同意、拒绝、撤销共用一个处理方法）。

- 认证：微信 openid 登录（网关注入/本地 X-DEV-OPENID）、JWT（2h）+ 刷新令牌（7d，轮换、登出撤销）、ADMIN_OPENIDS 白名单
- 个人资料：`GET/PATCH /me`（昵称/年级/专业/默认时段 timeSlots）、`PUT /me/skills`、`GET/PUT /me/contact`（联系方式 + 可见性开关）
- 课程：目录查询、管理员 CSV 导入（file_hash 幂等、逐行容错、非管理员 403）
- 招募帖/求组帖：发布（BR-8 同课 3 帖上限、有效期 7/15/30 天）、列表筛选（课程/年级/专业/技能/timeSlot/keyword/状态）、详情、暂停/恢复/关闭/结束组队/重开/重发/退出（全状态机 02 §2/§3）
- 匹配：100 分制规则匹配 + 6 类 facts（明细合计=总分）；「学生看团队」统一来源（指定求组帖→最近有效同课程求组帖→个人资料，上限 100/35/50）；首页列表/详情/审核列表/推荐理由同口径
- 申请/邀请：提交（内容安全）、审核（UC-10 匹配度展示）、邀请候选（限同课程）、接受/拒绝、名额事务（条件更新 + 行锁防超卖、满员批量失效）
- 课程队友联系方式：唯一出口 `GET /team-posts/{id}/contacts`，仅 ACTIVE 成员可见（SEC-3）
- 消息：站内消息中心（设计 §7.1 全部 13 类事件落库，枚举另含保留值 SYSTEM）、已读/全读、`DELETE /messages/{id}`（仅本人、仅已读）、订阅消息推送（授权计数、afterCommit、失败重试、WX_MOCK 可切换）
- AI：`/ai/polish`、`/seek-posts/{id}/polish`、`/ai/match-reason`（每日配额 10/30、24h 缓存先于配额、3s 超时、模板降级/503、隐私打码流水线）
- 运维：内部任务（过期流转/到期提醒/清理/推送重试，X-JOB-TOKEN）、限流（429+Retry-After）、内容安全（msgSecCheck + fail-open）
- **校园搭子**：广场和详情可匿名浏览。登录后可发布、关闭本人帖子，或给开放帖作者留言。双方确认后，`GET /buddy-exchanges/{id}/contact` 只返回约定的手机号或 QQ。删除消息不撤销授权，关帖撤销待处理申请，已同意的共享在任一方停止或变更对应号码后失效。

**已实现（前端）**——16 个页面、29 个 JS 文件。课程组队覆盖首页、搜索筛选、发布与详情、申请和邀请、团队管理、消息、个人资料及课程导入。校园搭子新增广场、发布、详情和联系方式管理，支持分类搜索、查看本人帖子、留言和交换申请。运行模式包括 `mock`、`local` 和 `cloud`。

**未实现（刻意留出）**：

- 举报（D13 首版砍掉）、申请/邀请撤回（P1，状态机保留 WITHDRAWN 未暴露接口）
- 实时聊天（组队后转微信/QQ）、审计日志管理界面、草稿箱（D12 砍掉）
- 真实微信侧端到端：订阅消息真机推送、msgSecCheck 真调、正式 AppID 体验版（本地 WX_MOCK 已验证链路）
- 云托管部署、CI、AI 真实计量落库（E1）

## 3.5 验证证据

| 验证 | 命令/位置 | 结果 |
|---|---|---|
| 后端测试 | `cd server && mvn test` | 112 项通过，0 失败，0 跳过 |
| 前端冒烟 | `node scripts/smoke/frontend-b.js` | 17 组通过 |
| 搭子端到端 | `bash scripts/smoke/buddy-e2e.sh` | 30 项通过，含匿名浏览、留言及联系方式校验 |
| 搭子交换 | `python3 scripts/smoke/buddy-exchange.py` | 三账号验证通过，覆盖并发、第三方访问拒绝、字段隔离、删除消息、改号与撤销 |
| 契约端到端 | `bash scripts/smoke/pr10-e2e.sh` | 43 项断言通过（真实 MySQL 双账号：登录→发帖→筛选→匹配字段→申请→审核 match→通过→消息移除→时段清空→匿名详情） |
| AI 切片冒烟 | `scripts/smoke/ai/ai-smoke.sh` | 润色/推荐理由/作者 403/配额 429/缓存命中不占配额 |
| 订阅冒烟 | `scripts/smoke/notify/notify-smoke.sh` | 授权→申请 T1 SENT→审批 T2 SENT→无授权 SKIPPED |
| AI POC 实验 | `scripts/analysis/ai-poc/` | R0–R6 已执行，数据与结论见 04 |
