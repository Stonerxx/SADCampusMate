# AI 使用日志

> 用途：记录每次 AI 辅助开发的工具、用途、验证方式与人工修正（CONTRIBUTING §7）。
> 答辩与 SRS §11 / Assignment 3 的 Agentic Development Reflection、AI Tools Reflection 都从这里取材。

| 日期 | 用途 | 工具 | 验证方式 | 人工修正 |
|---|---|---|---|---|
| 2026-12-14 | 后端骨架：`server/` 工程、Flyway V1（17 表）、登录/JWT/个人资料/课程目录接口 | Claude Code | `mvn compile` + `mvn test`（10 通过）；Testcontainers 迁移测试因本机无 Docker 跳过，待 CI 验证 | ① Windows Maven 默认 GBK 读源码 → pom 显式 UTF-8；② Javadoc 内 `/team-posts/*/contacts` 的 `*/` 提前终止注释导致编译错误；③ Lombok 1.18.38 不支持本机 JDK 25 → 弃用 Lombok，手写 getter/setter；④ MyBatis-Plus 3.5.9 分页插件拆包 → 补 `mybatis-plus-jsqlparser`；⑤ `@EnumValue` 只支持字段不支持方法 → 改为枚举字段映射 |
| 2026-12-14 | 前端 A 骨架：小程序 app、双信息流/搜索筛选、详情（匹配/申请/订阅提示）、发布（含 AI 润色）、mock 数据、API 封装 | DeepSeek Harness（deepseek-flash） | `node --check` 全部 JS；JSON 解析；WXML 标签配对；mock 服务冒烟（列表/详情/发布/申请/润色） | ① 匹配权重表合计 105 → 年级/专业改 5 分，总分 100；② 首页按 SRS U-2 从 tab 改为上下双信息流；③ 请求序号防竞态；④ WXML 不支持的方法调用改为预计算字段（`loadMoreText`、`actionText`、`item.active`）；⑤ 首版不引 Vant，原生组件先跑通 |
