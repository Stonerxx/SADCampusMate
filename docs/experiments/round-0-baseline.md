# R0 基线轮：真实 token / 成本 / 延迟基线 + thinking 模式对照

> 数据文件：`scripts/analysis/ai-poc/results/exp-both-api-20261225-162218.csv`（thinking=enabled，与 server 现状一致）
> 对照：`exp-both-api-20261225-16XXXX.csv`（thinking=disabled，见 meta.json 时间戳）
> 运行时间：2026-12-25 16:22（北京时间）——UTC 08:22，**高峰期**（周一至五 06:00–10:00 UTC），价格按高峰价记。

## 0. 环境与口径

- 实验 key 仅放行 `deepseek-flash` 与 `deepseek-v4-pro` 两个模型名（请求 `deepseek-chat` 被静默路由到 flash）。
  生产配置 `AI_MODEL=deepseek-chat`，换正式 key 前默认模型仍是 chat——R0 结论先按 flash 记录，模型差异见后续轮次。
- 价格（DeepSeek 官方价目，高峰价，1M token）：flash 输入未命中 ¥2.16 / 缓存命中 ¥0.0432 / 输出 ¥8.64；
  v4-pro 输入 ¥9.50 / 输出 ¥28.51。
- 语料：polish 10 条（P01–P10）、reason 5 组（M01–M05，M01 无正向事实走模板短路，0 API 调用）。
- 固定参数：max_tokens=300、temperature=0.7、timeout=3s、prompt v1（与 server `AiService`/`RealLlmClient` 完全一致）。

## 1. 发现（按重要性排序）

### F1 thinking 模式默认开启，推理 token 吃光输出预算 —— 4/10 润色产出为 0 字

deepseek-flash **默认 thinking 模式（effort=high）**。R0（现状参数）下 10 条润色中 **4 条 `finish_reason=length` 截断且清理后 0 字**：
completion_tokens=300 全部是 CoT 推理 token，可见内容为空。非截断样本推理 token 也占输出 80% 以上。

### F2 关闭 thinking：成本 ÷3.4、延迟 ÷3、截断 4/10 → 0/10、字数 28 → 92

| 指标（平均） | thinking=on（server 现状） | thinking=off | 变化 |
|---|---|---|---|
| polish 输出 token | 224 | 48 | **-78%** |
| polish 可见字数 | 28 字 | 92 字 | **+229%** |
| polish 截断率 | 4/10 | 0/10 | **0** |
| polish p50 延迟 | 2297 ms | 693 ms | **-70%** |
| polish 单次成本 | ¥0.00223 | ¥0.00066 | **-70%** |
| reason 输出 token | 130 | 20 | -85% |
| reason 单次成本 | ¥0.00140 | ¥0.00040 | -71% |
| 每用户每日成本上限（配额用满） | ¥0.0642 | ¥0.0184 | **-71%** |

reason 的可见字数基本不变（37→36 字）——推理 token 纯属浪费。润色字数翻倍是因为输出预算不再被 CoT 占掉。

### F3 P1 假设（max_tokens=300 对 polish 不足）在 thinking=off 后暂时不成立

thinking=off 后 polish 0/10 截断、平均 92 字、p95 延迟 1952ms——300 token 在非推理模式下对当前语料够用。
P1 的原始判断是"300 token ≈ 500 字 < 1000 字上限"，现在看瓶颈在推理消耗而非预算本身。
**保留 R1 验证**：长文（P07 452 字输入）与超长输出场景仍需扫 max_tokens，但方向从"必须加大"变为"按语料实测"。

### F4 输入 token 也有差异（136 → 112）

thinking 模式与关闭模式的输入侧 token 计数不同（同一 prompt v1 与语料）。原因待查（可能输入侧也含
CoT 预留或 tokenizer 计数差异），金额影响小，记录在案。

## 2. 结论与对方案的影响

1. **server 必须显式关闭 thinking**：`RealLlmClient` 请求体加 `"thinking":{"type":"disabled"}`。
   事实性改写任务（润色/推荐理由）不需要 CoT；这同时是成本、延迟、可用性三重收益。
   这是 R0 最重要的回写项。
2. 成本模型更新：flash 非推理模式下，润色 ≈ ¥0.0007/次、理由 ≈ ¥0.0004/次；满配额用户日均 ≈ ¥0.018。
3. runner 已加 `--thinking enabled|disabled` 开关与 `reasoning_tokens` 记录列（本轮改动，见 meta）。

## 3. 下一轮（建议顺序）

- **R1**：max_tokens 扫描（polish 300 vs 600；reason 150 vs 300）+ thinking=off，找场景化甜点
- **R0.5**：LLM vs 模板/清理稿的人工评分（效果-成本对比；若模板已够好，答辩主张默认模板）
- **R2**：prompt v2（压缩）在 thinking=off 下重测输入 token 降幅
- **R3**：temperature 0.3 vs 0.7（非推理模式下 temperature 才真正生效）
- **R6（新）**：flash vs v4-pro 质量-成本对照（本 key 支持，约 4 倍价差）
