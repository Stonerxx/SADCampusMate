# 设计文档索引（P0）

> 状态：v0.2 · 2026-12-13 · **P0 基线（D1/D2/D3/D4/D6/D8 已定）**
> 技术栈已定：微信云托管 + Spring Boot 3 + MySQL 8 + 原生小程序。
> 其余决策 D5/D7/D9–D20 按建议默认执行，开发中可改；改之前看 `04-open-decisions.md` 的影响面。

| 文档 | 内容 | 主要读者 |
|---|---|---|
| [00-architecture.md](00-architecture.md) | 云托管选型、部署、认证、环境、风险、SRS 修改清单 | 全员/后端/运维 |
| [01-domain-model.md](01-domain-model.md) | ERD、表结构、索引、事务边界、DTO 防泄露 | 后端 |
| [02-state-machines.md](02-state-machines.md) | 帖子/申请/邀请/成员状态机、并发、BR-23~25 | 后端/测试 |
| [03-api-permissions-events.md](03-api-permissions-events.md) | API 契约、权限矩阵、联系方式、事件/模板、匹配、限流 | 前端/后端 |
| [04-open-decisions.md](04-open-decisions.md) | 20 条决策、SRS v1.4 变更清单、两天冲刺安排 | 全员 |

## 评审顺序

1. 已定：**D6（结束组队）**、**D3（求组帖目标课程/时间）**、**D4（名额语义）**、**D8（BR-7 主语）**、**D2（个人资料）**。
2. 剩余 D5/D7/D9–D20 按默认执行；有异议随时提。
3. 按 `00 → 01 → 02 → 03` 交叉评审；通过后应用 SRS v1.4、冻结 API v0，再切开发分工。

## 与现有文档的关系

- `docs/CampusMate_SRS.md` 是需求基线（当前 v1.3，仅补插图；需求内容同 v1.2）；本目录是设计落地，不重复需求描述。
- UI 原型与 Gantt 已在 v1.3 入库（`docs/mu*.png`、`docs/diagram-1-gantt.png`）；本目录的 Mermaid 图是架构/ERD/状态机，不冲突。
- README 仍是 v1.0 选题提案，技术栈/登录/联系方式与 SRS v1.3 有冲突；按 `04` §3 一起修。
