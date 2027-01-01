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
- 2027-01-01 `feat/campus-buddy` 本地复测，112 项后端测试通过（含 3 项 Testcontainers 迁移测试），前端冒烟 17 组、搭子接口 30 项及 MySQL 三账号交换回归通过。
- 复测命令和前置条件见 [原型与验证](03-prototype-and-poc.md)。
- 2026-12-30 合入 #19，含数据库精简与搭子后端。搭子四页与 V6 授权见 [PR #20](https://github.com/Stonerxx/SADCampusMate/pull/20)。
- AI POC 四项回写（thinking/max_tokens/提示词/断言）于 2026-12-27 落回 server（12-25 实验后曾报告"已回写"，核对发现 merge 冲突取 main 侧覆盖了改动，本次真正落回，见 ai-log 2026-12-27）
- 课程组队原有 12 页，本分支共 16 页，15 张业务表。
- 前后端契约端到端冒烟（`bash scripts/smoke/pr10-e2e.sh`，2026-12-26 新增）：**37 项断言通过**
- AI POC 实验：R0（双轮）+ R1a/R1b/R2/R3/R6 已执行（2026-12-25），原始数据 `scripts/analysis/ai-poc/results/`

## 一致性约定

- 版本口径：需求基线 SRS **v1.3**（v1.4 变更记录在 `../CampusMate_SRS_v1.4_diff.md`，尚未并入 SRS 正文）；设计文档 v0 冻结 + 实现增量（03 §2.7–2.12）；数据库迁移 V1（17 表）/ V2（种子课程）/ V3（user.time_slots）/ V4（精简到 13 表）/ V5（搭子帖）/ V6（联系方式授权），共 15 张业务表。
- 数据口径：所有接口/表/测试/成本数字以本索引所列为准，各 Artifact 不再单独声明，避免互相矛盾。
- 日期口径：北京时间。
