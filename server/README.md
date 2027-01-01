# CampusMate 后端（server/）

校园组队小程序服务端：Spring Boot 3.5.6 + MyBatis-Plus 3.5.9 + MySQL 8 + Flyway。
API 契约见 [`docs/design/03-api-permissions-events.md`](../docs/design/03-api-permissions-events.md)（v0 冻结，实现增量记录于 §2.7–2.11）。

## 运行前置

- JDK 17+
- 本地 MySQL 8（无需 Docker；Docker 仅用于 Testcontainers 迁移测试，缺失时自动跳过）
- Maven 3.9+

## 首次运行

```bash
# 1. 建库建账号（只需一次；表结构由 Flyway 自动创建，不要手工建表）
mysql -uroot -p < ../scripts/setup-db.sql

# 2. 本地配置（已 gitignore；从模板复制）
cp src/main/resources/application-local.yml.example src/main/resources/application-local.yml

# 3. 启动（自动执行 Flyway 迁移 V1/V2/V3）
mvn spring-boot:run
```

启动后本地开 Swagger：<http://localhost:8080/swagger-ui.html>；健康检查：<http://localhost:8080/health>。

## 本地登录（local profile）

生产环境由云托管网关注入 openid；本地开发用请求头模拟：

```bash
# 首次自动建号并返回 JWT
curl -X POST http://localhost:8080/api/v1/auth/login -H "X-DEV-OPENID: my-openid-001"
# 后续请求携带令牌
curl http://localhost:8080/api/v1/me -H "Authorization: Bearer <accessToken>"
```

> 注意：Windows Git Bash 控制台按 GBK 编码，`curl -d` 直接传中文 JSON 会 422。中文请求体用 UTF-8 文件 `--data-binary @file` 传（见 `../scripts/smoke/` 样例）。

## 测试与冒烟

```bash
mvn test                     # 后端测试（Testcontainers 迁移测试需 Docker，无 Docker 自动跳过）
bash ../scripts/smoke/ai/ai-smoke.sh              # AI 切片（润色/推荐理由/配额/缓存）
bash ../scripts/smoke/notify/notify-smoke.sh      # 订阅消息（授权/推送/扣减/SKIPPED）
bash ../scripts/smoke/pr10-e2e.sh                 # 前后端契约端到端（匹配字段/timeSlot/消息移除，37 项断言）
bash ../scripts/smoke/buddy-e2e.sh                # 校园搭子（发布、留言、隐私、关帖）
python3 ../scripts/smoke/buddy-exchange.py       # 三账号验证双向授权及撤销
```

其余请求样例（登录/发帖/申请/邀请/联系方式/消息）见 `../scripts/smoke/`。

## 配置（环境变量）

公共配置在 `src/main/resources/application.yml`，全部密钥走环境变量：

| 变量 | 默认 | 说明 |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | 生产（云托管）用 `prod` |
| `MYSQL_HOST/PORT/DATABASE/USER/PASSWORD` | localhost/3306/campusmate/campusmate/campusmate123 | 数据源 |
| `JWT_SECRET` | （local 内置开发值） | 生产必须 ≥32 字节随机 |
| `ADMIN_OPENIDS` | 空 | 管理员 openid 白名单（逗号分隔） |
| `JOB_TOKEN` | `dev-job-token-local` | 内部任务 `X-JOB-TOKEN`（云托管定时触发器调用 `/internal/jobs/*`） |
| `AI_MOCK` | `true` | `true`=离线确定性输出（演示/本地）；`false`=真实 LLM |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_MODEL` | api.deepseek.com / 空 / deepseek-chat | OpenAI 兼容接口；key 为空时调用期降级 |
| `AI_TIMEOUT` / `AI_POLISH_DAILY_LIMIT` / `AI_MATCH_REASON_DAILY_LIMIT` | 3s / 10 / 30 | LLM 超时与每日配额 |
| `WX_MOCK` | `false`（local 为 true） | `true`=订阅推送/内容安全不访问网络 |
| `WX_APPID` / `WX_SECRET` | 空 | 订阅推送与内容安全共用 access_token |
| `WX_TEMPLATE_T1`…`T5` | 空 | 订阅模板 ID；为空时推送 SKIPPED，只落站内消息 |
| `CONTENT_SECURITY_MODE` / `CONTENT_SECURITY_FAIL_OPEN` | mock / true | 内容安全模式与 fail-open（演示期放行，上线前改 false） |

## 模块结构

```
com.campusmate
├── auth       登录/JWT/刷新会话
├── user       个人资料/技能/联系方式
├── course     课程目录 + 管理员 CSV 导入
├── post       招募帖/求组帖、状态机、规则匹配
├── buddy      校园搭子（V6：搭子帖、可选交换，通知复用消息中心）
├── recruit    申请/邀请、名额事务、联系方式出口
├── message    站内消息（兜底通道，BR-18）
├── notify     订阅消息授权计数 + T1–T5 推送（afterCommit 不阻塞业务事务）
├── ai         LLM 润色/推荐理由（每日配额 + 24h 缓存 + 降级）
├── jobs       内部定时任务（X-JOB-TOKEN）：过期流转/到期提醒/清理/推送重试
└── common     api/error/config/util/security(内容安全)/web(限流)/wechat(access_token)
```

## 数据库（Flyway，MySQL 8）

```text
V1__init_schema.sql        17 表（含已并入/删除的 4 张）
V2__seed_courses.sql       演示课程
V3__user_time_slots.sql    个人默认时段
V4__lightweight_schema.sql 轻量化整改（答辩反馈）：user_contact→user 列、user_skill→user.skills、
                           post_skill→team_post/seek_post.skills、删 audit_log（17→13 表，数据自动搬迁）
V5__buddy_post.sql         校园搭子（初版）
V6__buddy_contact_exchange.sql  搭子联系方式交换
```

最终 15 张表：user、user_session、course、course_import、team_post、seek_post、application、invitation、membership、message、user_subscription、ai_cache、ai_usage、buddy_post、buddy_contact_exchange。

## 实现覆盖与未覆盖（Assignment 3 Artifact 3）

**已覆盖**：登录/个人资料/课程目录、招募/求组帖全状态机、申请/邀请名额事务、联系方式分级可见、站内消息、订阅消息（T1–T5，mock 与真实客户端）、AI 润色与推荐理由（配额/缓存/降级）、内部定时任务、管理员 CSV 导入（幂等/逐行容错）、接口限流（429+Retry-After）、内容安全（msgSecCheck + fail-open）、**校园搭子（发布/广场/详情/关闭、留言及联系方式交换）**。

**未覆盖（刻意留出）**：举报（D13 首版砍掉）、申请/邀请撤回（P1）、审计日志（表已随 V4 删除）、真实微信模板字段名（以公众平台实际模板为准，联调时调整）、实时聊天。

## 部署（云托管）

```bash
mvn -DskipTests package
```

产物 `target/campusmate-api-*.jar`；云托管以 `SPRING_PROFILES_ACTIVE=prod` 启动并注入上表环境变量。
定时任务由云托管定时触发器调 `/internal/jobs/*`（带 `X-JOB-TOKEN`）；建议频率：expire-posts/expiry-reminders 每 30 分钟，cleanup 每天，retry-pushes 每 5 分钟。
