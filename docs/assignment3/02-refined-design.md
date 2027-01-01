# 2. Refined Design（设计精化）

> 基础设计见 `docs/design/`（00 架构 / 01 数据模型 / 02 状态机 / 03 API 契约 / 04 开放决策，v0 冻结）。
> 本文只写 Part II 之后的变化：实现确认后的架构、决策修正与变更日志。数字口径见本目录 [README](README.md)。

## 2.1 逻辑架构（实现后确认）

```mermaid
flowchart LR
    subgraph MP["微信小程序（原生 WXML/WXSS/JS，12 页面）"]
        P["pages/（home/post-detail/post-create/records/invite/messages/profile/my-posts/team/me/received/course-import）"]
        S["services/api.js<br/>mock | wx.request(local) | callContainer(cloud)"]
    end

    subgraph API["campusmate-api（Spring Boot 3.5.6）"]
        direction TB
        AU["auth 登录/JWT/刷新会话"]
        US["user 个人资料/技能/联系方式"]
        CO["course 课程目录 + 管理员 CSV 导入"]
        PO["post 招募帖/求组帖/状态机 + 规则匹配（MatchService/StudentMatchService）"]
        RE["recruit 申请/邀请/名额事务 + 联系方式唯一出口"]
        MS["message 站内消息"]
        BU["buddy 搭子帖、留言与联系方式授权"]
        NT["notify 订阅消息 T1–T5（afterCommit 推送）"]
        AI["ai LLM 润色/推荐理由（配额/缓存/降级）"]
        JO["jobs 内部任务（X-JOB-TOKEN）"]
        CM["common api/error/security(内容安全)/wechat(access_token)/web(限流)"]
    end

    DB[("MySQL 8<br/>Flyway V1–V6，15 张业务表")]
    WX["微信开放接口<br/>订阅消息 / msgSecCheck"]
    LLM["LLM API（OpenAI 兼容）"]

    S -->|"/api/v1/*"| API
    API --> DB
    NT --> WX
    AI --> LLM
    JO -->|"POST /internal/jobs/*"| API
```

与 Part II 模块划分的差异（实现时合并，见 §2.5 变更日志 D 条）：
`match` 并入 `post`（匹配与帖子生命周期同域）；`application/invitation/membership` 合并为 `recruit`；`admin` 并入 `course`（仅 CSV 导入一个入口）；`job` 更名 `jobs`；订阅推送从 `message` 拆出独立 `notify` 包（消息落库与推送解耦）。

## 2.2 部署架构

```mermaid
flowchart TB
    subgraph NOW["当前已验证"]
        L["本机 localhost:8080<br/>local profile（X-DEV-OPENID 模拟登录）"]
        LM[("本机 MySQL 8.0.46<br/>campusmate 库")]
        L --> LM
    end
    subgraph PLANNED["规划（未部署，配置已就绪）"]
        CR["微信云托管 campusmate-api<br/>SPRING_PROFILES_ACTIVE=prod<br/>网关注入 X-WX-OPENID"]
        CM[("云托管 MySQL")]
        TIMER["定时触发器 → /internal/jobs/*"]
        CR --> CM
        TIMER -->|"X-JOB-TOKEN"| CR
    end
```

- 部署方式维持 D1 决策（微信云托管 + Spring Boot + MySQL）；`prod` profile、环境变量清单、定时触发频率均已写入 `server/README.md` 与 00 文档 §3.2。
- 差异：00 文档规划的 Dockerfile 尚未建（当前只有 `mvn -DskipTests package` 产物路径）；云托管控制台部署未执行。见 05/07。

## 2.3 技术栈（实现确认）

| 层次 | Part II 规划 | 实现确认 | 说明 |
|---|---|---|---|
| 小程序 | 原生 + Vant Weapp 1.x | 原生 WXML/WXSS/JS，**未接 Vant** | 避免 npm 构建阻塞，原生组件先跑通；`miniprogram_npm` 未引入 |
| 服务端 | Java 17 + Spring Boot 3.x | **Spring Boot 3.5.6**，Java 17 编译目标（`pom.xml`）；开发机 JDK 25 | JDK 25 下 Lombok 1.18.38 不兼容 → **弃用 Lombok**，实体手写 getter/setter |
| ORM | MyBatis-Plus 3.5.x | MyBatis-Plus 3.5.9 + `mybatis-plus-jsqlparser`（分页插件拆包） | `@EnumValue` 放枚举字段做 DB 映射 |
| 迁移 | Flyway | V1–V3 基础表、种子数据和时段，V4 精简至 13 表，V5 搭子帖，V6 双向授权 | 共 15 张业务表 |
| 本地库 | Docker Compose MySQL | 本机 MySQL 8.0.46（`docker-compose.yml` 保留备用） | 开发机无 Docker；Testcontainers 迁移测试本地自动跳过（2 个） |
| 测试 | JUnit 5 + Mockito + Testcontainers + MockMvc | 同左 + 自建 `FakeHttpServer`（假微信/假 LLM 服务器断言请求体） | 92 通过 / 0 失败 / 3 跳过 |
| 限流 | Caffeine 固定窗口（03 §9） | 同左（429 + Retry-After） | 拦截器实现 |
| CSV | — | commons-csv + file_hash 幂等 + 逐行容错 | 管理员接口 |
| LLM | OpenAI 兼容 API，3s 超时 | 同左；实验后加 `thinking:disabled`、分场景 max_tokens（150/300）、提示词 v2 | 见 04 |
| CI | GitHub Actions（规划） | **未接入**（无 workflow 文件） | 见 07 |

## 2.4 关键设计决策（理由与备选）

| # | 决策 | 理由 | 备选及不选原因 |
|---|---|---|---|
| D-1 | 微信云托管（D1，已定） | SRS 写死 Spring Boot+MySQL，云托管是唯一不改后端形态的托管方案；`callContainer` 免域名备案，网关注入 `X-WX-OPENID` 免 code2session | 云开发=云函数+文档数据库，需重写后端；自建服务器需备案与运维 |
| D-2 | 匹配用确定性规则 + 可解释 facts，权重 30/25/20/15/5/5=100 | 分数只用于排序与解释、不自动决策（AI-ACC-2）；每个分数可对回一条事实，答辩可现场解释 | 机器学习推荐：无训练数据、不可解释；LLM 打分：成本高、不稳定 |
| D-3 | LLM 只做「事实→一句话」转写，理由失败降级模板、润色失败 503 | 事实来自规则引擎保证确定性；无正向事实 0 token 短路 | LLM 直接生成评分：违反可解释性，且实验显示推理 token 浪费严重 |
| D-4 | 「学生看团队」匹配来源统一（指定求组帖→最近有效同课程求组帖→个人资料，上限 100/35/50） | 联调发现：无求组帖时上限仅 35 分、有帖时课程/角色/时间从帖取，来源不同分数不可比；统一后首页/详情/审核/推荐理由同帖同人同分 | 只按个人资料算：无求组帖用户时间维度缺失；只按求组帖算：多数学生没有帖子，匹配退化为 0 |
| D-5 | 状态机 + 条件 UPDATE + `FOR UPDATE` 行锁（02 §8） | 名额事务防超卖（BR-23/24）、幂等；并发通过/退出/解散全部串行化 | 应用层分布式锁：多实例需额外组件；纯乐观锁：version 冲突重试对「满员批量失效」场景复杂 |
| D-6 | 联系方式唯一出口 `ContactService`，课程队友三级可见（未确认 403 / 确认后按用户开关 / 关系结束收回） | SEC-3：列表 DTO 永不携带联系方式字段，泄露面收敛到一个类 | 帖子/申请 DTO 直接带联系方式：任何一处漏映射即泄露 |
| D-7 | AI 配额用 MySQL `GET_LOCK` 命名锁 + 按天计数，缓存先于配额 | 缓存命中零成本且不占限额；GET_LOCK 与连接绑定，入口必须 `@Transactional`（实测踩坑后确认） | Redis 计数：引入新组件；先查配额后查缓存：达限额后缓存也拿不到，浪费复用 |
| D-8 | 订阅推送在 `afterCommit` 触发 | 业务事务提交后才推送，推送失败只影响 push_status，不阻塞申请/审批响应 | 事务内同步推送：慢、失败回滚业务；异步队列：课程项目规模过度设计 |
| D-9 | 内容安全 fail-open（演示期放行+告警），上线前改 fail-close | 测试号/未认证主体调 msgSecCheck 不稳定，演示优先 | 直接 fail-close：接口不可用风险；直接放行：SEC-8 违规 |
| D-10 | 消息 `type` 契约 = 枚举全名（如 `APPLICATION_APPROVED`）；T1–T5 仅作订阅模板 code | 前端跳转路由（records 模式表）与后端枚举一一对应，无二次映射层 | type 用 T1–T5 简码：与订阅模板 code 撞名，且 11 类业务事件（§7.1）映射不回模板简码 |
| D-11 | `PATCH /me` 的 `timeSlots` 三态语义：null=不改、`[]`=清空、非法格式 400 | 资料页整单保存与「只改昵称」两类调用兼容，PATCH 语义完整 | 缺省即清空：旧客户端漏传会误删用户设置 |
| D-12 | 数据库轻量化：`user_contact`→`user` 列、`user_skill`/`post_skill`→JSON 列、删 `audit_log`（17→13 表，V4 带数据搬迁） | 答辩反馈「表过多、过度设计」；标签/联系方式是主表属性不是独立实体，JSON 列无跨表查询诉求；API 契约零变化 | 保留独立表：查询多一次 JOIN 且唯一索引防重不带来业务价值；合并 team_post/seek_post 为多态表：字段集差异大（名额/截止 vs 时间安排），课程项目规模下两表更清晰 |
| D-13 | 校园搭子仅做发现、留言和自愿交换联系方式，不建报名或成员表 | 帖子存于 buddy_post，留言复用消息中心。消息可删除，双方的授权却需要独立查询和撤销，因此 V6 只增加 `buddy_contact_exchange`，记录帖子、申请人、渠道和状态。号码仍从用户资料按权限读取。 | 仅靠消息保存授权会让删消息改变权限。课程队友开关也无法表达对某一位搭子的同意。 |

## 2.5 变更日志（Part II → 现在）

| 日期 | 变更 | 依据 |
|---|---|---|
| 2026-12-13 | P0 设计冻结；D2/D3/D4/D6/D8 全员确认，其余按建议默认执行 | `docs/design/00–04` |
| 2026-12-14 | 后端骨架落地，数据模型实现修正：为列表/清理查询新增 6 个索引、时间列补 `DEFAULT CURRENT_TIMESTAMP(3)`、业务外键全部真实 `FOREIGN KEY`；枚举用 `@EnumValue` 字段映射（Lombok 弃用，见 §2.3） | 01 §3.11、ai-log 2026-12-14 |
| 2026-12-17 | 核心闭环实现：契约增量——`keyword` 兼容参数、seek 状态筛选、republish 参数调整 | 03 §2.7 |
| 2026-12-18 | 六切片实现：AI（配额/缓存/降级）、订阅消息、内部任务、CSV 导入、限流、内容安全 | 03 §2.8–2.10 |
| 2026-12-21/22 | AI 润色隐私打码（AI-PRI-1）两轮 review 补漏：分隔符手机号、vx/wx/威信 标签、英文大小写、邮箱优先 | ai-log 2026-12-21、`docs/experiments/ai-poc-plan.md` §2.1 P4 |
| 2026-12-26 | 联调缺口补丁：`ApplicationDTO.match`（UC-10）、`StudentMatchService` 统一匹配来源、`/me` timeSlots（Flyway V3）、`/team-posts` timeSlot 筛选、`DELETE /messages/{id}`、facts 补 FRESHNESS、`MatchDTO.source/maxScore` | 03 §2.11、01 §3.1（time_slots 标注 V3） |
| 2026-12-29 | **答辩反馈整改①**：数据库轻量化 17→13 表（Flyway V4：`user_contact`→`user` 列、`user_skill`→`user.skills`、`post_skill`→`team_post/seek_post.skills`、删 `audit_log`，数据自动搬迁）；API 契约零变化、前端零改动 | 03 §2.12、01 §2/§3.1/§3.2/§3.10、GitHub #16 |
| 2026-12-29 | **答辩反馈整改②**：新增校园搭子 MVP（Flyway V5 单表 `buddy_post`：发布/广场/详情/关闭；联系复用消息中心；不建申请/成员表、无过期自动流转） | 03 §2.12、02 §11、01 §3.12、GitHub #17 |
| 2027-01-01 | 接入搭子四个页面，增加 V6 联系方式授权及撤销规则 | 设计文档 01、02、03 |
| 持续 | SRS 保持 **v1.3**；v1.4 变更集中记录在 `CampusMate_SRS_v1.4_diff.md`，答辩后按反馈并入 SRS | 04 §3 |
