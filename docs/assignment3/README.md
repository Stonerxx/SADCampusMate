# Assignment 3 提交材料（Part III: Design Refinement and Implementation）

> 提交截止：2027-01-01 19:00（Week 16 末）；答辩 Week 15/16，12 分钟（含 Q&A）。
> 本目录按作业要求 9 项 Artifact 组织；所有数字均可从仓库复现（命令见各文档「验证」段）。

## 材料索引

| No. | Artifact | 文件 |
|---|---|---|
| 1 | Summary（~500 words） | [01-summary.md](01-summary.md) |
| 2 | Refined Design | [02-refined-design.md](02-refined-design.md)（基础设计：`../design/00–04`） |
| 3 | Prototype and PoC | [03-prototype-and-poc.md](03-prototype-and-poc.md)（运行说明：`../../server/README.md`、`../../miniprogram/README.md`） |
| 4 | PoC Evaluation | [04-poc-evaluation.md](04-poc-evaluation.md)（实验数据：`../experiments/`、`../../scripts/analysis/ai-poc/results/`） |
| 5 | Progress toward Production | [05-progress.md](05-progress.md) |
| 6 | Agentic Development Reflection | [06-agentic-reflection.md](06-agentic-reflection.md) |
| 7 | Open Issues and Risks | [07-open-issues-and-risks.md](07-open-issues-and-risks.md) |
| 8 | AI Tools Reflection | [08-ai-tools-reflection.md](08-ai-tools-reflection.md) |
| 9 | Team member contributions | [09-team-contributions.md](09-team-contributions.md) |

## 仓库与事实口径

- 代码仓库（public）：https://github.com/Stonerxx/SADCampusMate
- 后端测试（2026-12-29 实测 `cd server && mvn test`）：**92 通过 / 0 失败 / 3 跳过**（跳过 = 本机无 Docker 的 Testcontainers 迁移测试；92 = 77 + 8 搭子测试 + 8 个人资料测试 - 1）
- 校园搭子冒烟（`bash scripts/smoke/buddy-e2e.sh`，2026-12-29 新增）：**18 项断言通过**
- 答辩反馈整改（2026-12-29 合入）：表精简 17→13（#16）、校园搭子 MVP（#17）、文档同步（#18），见 ai-log 2026-12-29
- AI POC 四项回写（thinking/max_tokens/提示词/断言）于 2026-12-27 落回 server（12-25 实验后曾报告"已回写"，核对发现 merge 冲突取 main 侧覆盖了改动，本次真正落回，见 ai-log 2026-12-27）
- 前端冒烟（`node scripts/smoke/frontend-b.js`）：**9 组通过**
- 前后端契约端到端冒烟（`bash scripts/smoke/pr10-e2e.sh`，2026-12-26 新增）：**37 项断言通过**
- AI POC 实验：R0（双轮）+ R1a/R1b/R2/R3/R6 已执行（2026-12-25），原始数据 `scripts/analysis/ai-poc/results/`

## 一致性约定

- 版本口径：需求基线 SRS **v1.3**（v1.4 变更记录在 `../CampusMate_SRS_v1.4_diff.md`，尚未并入 SRS 正文）；设计文档 v0 冻结 + 实现增量（03 §2.7–2.11）；数据库迁移 V1（17 表）/ V2（种子课程）/ V3（user.time_slots）。
- 数据口径：所有接口/表/测试/成本数字以本索引所列为准，各 Artifact 不再单独声明，避免互相矛盾。
- 日期口径：北京时间。
