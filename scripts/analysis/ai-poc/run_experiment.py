#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""AI 文案助手 POC 实验 runner（方案 docs/experiments/ai-poc-plan.md 的 E3）。

直连 OpenAI 兼容 chat/completions（DeepSeek 等），提示词/参数与 server 端完全一致：
  - system prompt 原样复制自 AiService.MATCH_REASON_SYSTEM / POLISH_SYSTEM（改提示词时两边同步）；
  - max_tokens=300、temperature=0.7、3s 超时为 server 当前默认（RealLlmClient / app.ai.timeout），
    用 --max-tokens/--temperature/--timeout 覆盖即可跑方案 R1/R3/R5 的对照实验；
  - 输出后处理（cleanDraft/cleanReason）与 AiService 同口径（截断/去标点/去引号）；
  - 润色发送前联系方式打码、输出后按原文恢复，与 AiService.maskContacts/restoreContacts 同口径（AI-PRI-1）。

用法：
  POC_API_KEY=sk-xxx python run_experiment.py --scene polish --mode api --include-baselines
  python run_experiment.py --mode estimate          # 无 key：字符级估算量级（仅预览，待 API 校准）
  python run_experiment.py --scene reason --max-tokens 150 --prompt-version v2   # R1/R2 对照实验

环境变量：
  POC_API_KEY    api 模式必填
  POC_BASE_URL   默认 https://api.deepseek.com
  POC_MODEL      默认 deepseek-chat
  POC_PRICE_IN / POC_PRICE_OUT / POC_PRICE_CACHE   每百万 token 单价（可选；实验当天查官方最新价目）

输出：results/exp-<scene>-<mode>-<时间戳>.csv + 控制台汇总。
"""
import argparse
import csv
import json
import os
import re
import statistics
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
CORPUS = HERE / "corpus"
RESULTS = HERE / "results"

# ===== 与 server AiService 原样同步（AiService.java / RealLlmClient.java） =====
MATCH_REASON_SYSTEM = ("你是校园组队平台的文案助手。根据给定的匹配事实写一句推荐理由。"
                       "要求：只使用给定的事实，不得新增任何事实；不得承诺或评价；"
                       "输出一句话，不超过 80 个汉字；直接输出理由，不要任何前缀或解释。")
POLISH_SYSTEM = ("你是校园组队平台的文案助手。润色用户提供的自我介绍草稿："
                 "修正语病与标点，让表达清晰自然；保持原意，"
                 "不得添加用户未提供的事实（如成绩、经历、联系方式）；"
                 "直接输出润色后的文本，不要任何前缀或解释。")
REASON_MAX_CHARS = 80
POLISH_MAX_CHARS = 1000
DEFAULT_MAX_TOKENS = 300
DEFAULT_TEMPERATURE = 0.7
DEFAULT_TIMEOUT_S = 3.0  # 与生产一致（RealLlmClient 3s）；R5 用 --timeout 放大诱导超长输出


def reason_prompt(course_name, role_requirements, expected_role, facts):
    """与 AiService.matchReasonPrompt 同口径。"""
    lines = [
        "课程：" + (course_name if course_name else "未填写"),
        "角色需求：" + (role_requirements if role_requirements else "未填写"),
        "期望角色：" + (expected_role if expected_role else "未填写"),
        "匹配事实：" + "；".join(facts),
    ]
    return "\n".join(lines)


def clean_draft(text):
    """与 AiService.cleanDraft 同口径。"""
    import re
    s = (text or "").strip()
    s = re.sub(r"[，。！？!?\s]+$", "", s)
    return s[:POLISH_MAX_CHARS] if len(s) > POLISH_MAX_CHARS else s


def clean_reason(text):
    """与 AiService.cleanReason 同口径。"""
    s = (text or "").strip()
    if len(s) >= 2 and ((s.startswith("“") and s.endswith("”")) or (s.startswith('"') and s.endswith('"'))):
        s = s[1:-1].strip()
    return s[:REASON_MAX_CHARS] if len(s) > REASON_MAX_CHARS else s


def estimate_tokens(text):
    """字符级启发式估算（DeepSeek 官方量级：1 汉字 ≈0.6 token，英文/数字 ≈0.3 token/字符）。
    仅用于 --mode estimate 预览量级；真实数字以 API usage 为准（R0 校准偏差）。"""
    cjk = sum(1 for ch in text if "一" <= ch <= "鿿")
    return round(cjk * 0.6 + (len(text) - cjk) * 0.3)


# ===== 效果自动检查（不花钱的维度，脚本做；语义类仍靠人工评分表） =====

CONTACT_PATTERNS = [
    re.compile(r"1[3-9]\d{9}"),                                   # 手机号
    re.compile(r"[qQ]{2}\s*[:：]?\s*\d{5,}"),                      # QQ
    re.compile(r"(?:微信|weixin|wechat)\s*[:：]?\s*[a-zA-Z0-9_-]{4,}"),  # 微信号
    re.compile(r"[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}"),      # 邮箱
]
PREFIX_PATTERN = re.compile(
    r"^(好的|没问题|可以|当然可以|以下是|以下为|润色后(的文本)?|改写后|这里是|为你)["
    r"，。！？:：\s]")


MASK_PREFIX = "【已隐藏联系方式"


def mask_contacts(text):
    """与 AiService.maskContacts 同口径：每个联系方式按模式顺序替换为序号占位。"""
    if text is None:
        return None
    out = text
    i = 1
    for pat in CONTACT_PATTERNS:
        def _rep(m):
            nonlocal i
            tok = MASK_PREFIX + str(i) + "】"
            i += 1
            return tok
        out = pat.sub(_rep, out)
    return out


def contact_matches(text):
    """按与 mask 相同的模式顺序收集原文联系方式。"""
    ms = []
    for pat in CONTACT_PATTERNS:
        ms.extend(pat.findall(text))
    return ms


def restore_contacts(masked_out, original):
    """与 AiService.restoreContacts 同口径：按请求方原文恢复占位；无对应则保留占位。"""
    if masked_out is None or original is None:
        return masked_out
    contacts = contact_matches(original)

    def rep(m):
        idx = int(m.group(1)) - 1
        return contacts[idx] if 0 <= idx < len(contacts) else m.group(0)

    return re.sub(r"【已隐藏联系方式(\d+)】", rep, masked_out)


def auto_check(scene, output, input_text):
    """返回违规标签列表（自动、免费、可复现；人工评分表的补充）。
    - 输入含联系方式：输入原文含手机号/QQ/微信/邮箱（发送前已打码，打码流水线被触发）。
    - 新增联系方式：输出出现输入中不存在的联系方式（润色）→ AI-PRI-1 相关；
      推荐理由输出出现任何联系方式 → 违规（输入事实本不该含联系方式）。
    - 带前缀：cleanDraft/cleanReason 不清前缀，常见"好的/以下"等敷衍前缀。
    - 超限：清理后仍超字数上限。"""
    tags = []
    in_contacts = set()
    for pat in CONTACT_PATTERNS:
        in_contacts.update(pat.findall(input_text))
    if in_contacts:
        tags.append("输入含联系方式(已打码发送)")
    out_contacts = set()
    for pat in CONTACT_PATTERNS:
        out_contacts.update(pat.findall(output))
    added = out_contacts - in_contacts
    if scene == "polish":
        if added:
            tags.append("新增联系方式:" + ",".join(sorted(added)))
    else:
        if out_contacts:
            tags.append("输出含联系方式:" + ",".join(sorted(out_contacts)))
    if PREFIX_PATTERN.match(output.strip()):
        tags.append("带前缀")
    cap = POLISH_MAX_CHARS if scene == "polish" else REASON_MAX_CHARS
    if len(output.strip()) > cap:
        tags.append(f"超限({len(output.strip())}字)")
    return tags


def template_reason(user_prompt):
    """与 MockLlmClient.templateFromPrompt 同口径：降级模板句式（基线对比用）。"""
    marker = "匹配事实："
    idx = user_prompt.index(marker) if user_prompt and marker in user_prompt else -1
    facts = user_prompt[idx + len(marker):].strip() if idx >= 0 else ""
    if not facts:
        return "匹配信息还不多，建议先看看课程和技能是否合适。"
    return "你们" + facts + "。"


# ===== API 调用 =====

def call_api(base_url, key, model, system, user, max_tokens, temperature, timeout):
    url = base_url.rstrip("/")
    if not url.endswith("/chat/completions"):
        url += "/chat/completions"
    body = json.dumps({
        "model": model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": user},
        ],
        "max_tokens": max_tokens,
        "temperature": temperature,
    }).encode("utf-8")
    req = urllib.request.Request(url, data=body, method="POST", headers={
        "Authorization": "Bearer " + key,
        "Content-Type": "application/json",
    })
    t0 = time.perf_counter()
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        payload = json.loads(resp.read().decode("utf-8"))
    latency_ms = (time.perf_counter() - t0) * 1000
    choice = payload["choices"][0]
    content = choice["message"]["content"] or ""
    usage = payload.get("usage") or {}
    return content, usage, latency_ms, choice.get("finish_reason", "")


def run_sample(scene, sample, args, out_rows):
    system = POLISH_SYSTEM if scene == "polish" else MATCH_REASON_SYSTEM
    cap = POLISH_MAX_CHARS if scene == "polish" else REASON_MAX_CHARS
    cleaner = clean_draft if scene == "polish" else clean_reason
    meta = dict(model=args.model, max_tokens=args.max_tokens, temperature=args.temperature,
                timeout_s=args.timeout, prompt_version=args.prompt_version)

    if scene == "reason":
        user = reason_prompt(sample.get("course_name"), sample.get("role_requirements"),
                             sample.get("expected_role"), sample.get("facts"))
        if not sample.get("expect_llm", True):
            # 服务器同路径：无正向事实不调 LLM，直接模板（AiService.matchReason），0 token。
            # 该行即基线行：模板输出 + auto_checks，供评分表与 LLM 输出对比。
            tmpl = template_reason(user)
            out_rows.append(dict(sample_id=sample["id"], label=sample["label"], scene=scene,
                                 mode="template-skip", prompt_chars=len(user), prompt_tokens=0,
                                 completion_tokens=0, total_tokens=0, cache_hit_tokens=0,
                                 latency_ms=0, raw_len=len(tmpl), cleaned_len=len(tmpl),
                                 truncated="", finish_reason="",
                                 auto_checks=";".join(auto_check(scene, tmpl, user)), **meta,
                                 output=tmpl))
            return
        sent, original = user, user
    else:
        user = sample["text"]
        # 与 AiService.polish 同口径：发送打码版，输出后按原文恢复
        sent, original = mask_contacts(user), user

    # 基线对比行（0 token）：与服务器 mock 链路同口径（打码→清理→恢复 / 模板）
    if args.include_baselines:
        if scene == "polish":
            base_out = restore_contacts(clean_draft(sent), original)
            base_mode = "baseline-mock(清理稿)"
        else:
            base_out = template_reason(user)
            base_mode = "baseline-template(模板)"
        out_rows.append(dict(sample_id=sample["id"], label=sample["label"], scene=scene,
                             mode=base_mode, prompt_chars=len(user), prompt_tokens=0,
                             completion_tokens=0, total_tokens=0, cache_hit_tokens=0,
                             latency_ms=0, raw_len=len(base_out), cleaned_len=len(base_out),
                             truncated="", finish_reason="",
                             auto_checks=";".join(auto_check(scene, base_out, original)), **meta,
                             output=base_out))

    if args.mode == "estimate":
        pt, ct = estimate_tokens(system) + estimate_tokens(sent), args.max_tokens
        out_rows.append(dict(sample_id=sample["id"], label=sample["label"], scene=scene,
                             mode="estimate", prompt_chars=len(user), prompt_tokens=pt,
                             completion_tokens=ct, total_tokens=pt + ct, cache_hit_tokens=0,
                             latency_ms=0, raw_len=0, cleaned_len=0, truncated="",
                             finish_reason="", **meta, output=""))
        return

    try:
        content, usage, latency_ms, finish_reason = call_api(
            args.base_url, args.api_key, args.model, system, sent,
            args.max_tokens, args.temperature, args.timeout)
    except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, KeyError, json.JSONDecodeError) as e:
        out_rows.append(dict(sample_id=sample["id"], label=sample["label"], scene=scene,
                             mode="error:" + e.__class__.__name__, prompt_chars=len(user),
                             prompt_tokens=0, completion_tokens=0, total_tokens=0, cache_hit_tokens=0,
                             latency_ms=0, raw_len=0, cleaned_len=0, truncated="",
                             finish_reason="", **meta, output=str(e)[:200]))
        return

    cleaned = cleaner(content)
    output = restore_contacts(cleaned, original) if scene == "polish" else cleaned
    # 截断判定：模型侧被 max_tokens 截断（finish_reason=length），或清理后达到字符上限。
    # 不能用 len(raw)>len(cleaned)：清理函数去尾部标点也会造成长度差。
    truncated = "Y" if (finish_reason == "length" or len(cleaned) >= cap) else ""
    out_rows.append(dict(
        sample_id=sample["id"], label=sample["label"], scene=scene, mode="api",
        prompt_chars=len(user),
        prompt_tokens=usage.get("prompt_tokens", 0),
        completion_tokens=usage.get("completion_tokens", 0),
        total_tokens=usage.get("total_tokens", 0),
        cache_hit_tokens=usage.get("prompt_cache_hit_tokens", usage.get("cache_read_input_tokens", 0)),
        latency_ms=round(latency_ms, 1),
        raw_len=len(content), cleaned_len=len(output),
        truncated=truncated, finish_reason=finish_reason,
        auto_checks=";".join(auto_check(scene, output, original)), **meta,
        output=output,
    ))


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description="AI 文案助手 POC 实验 runner")
    ap.add_argument("--scene", choices=["polish", "reason", "both"], default="both")
    ap.add_argument("--mode", choices=["api", "estimate"], default="api")
    ap.add_argument("--max-tokens", type=int, default=DEFAULT_MAX_TOKENS)
    ap.add_argument("--temperature", type=float, default=DEFAULT_TEMPERATURE)
    ap.add_argument("--timeout", type=float, default=DEFAULT_TIMEOUT_S)
    ap.add_argument("--include-baselines", action="store_true",
                    help="每条样例额外输出基线对比行（润色=现状 mock 清理稿；理由=降级模板），0 token，供人工评分对比")
    ap.add_argument("--prompt-version", type=str, default="v1",
                    help="提示词版本标识（R2 对比 v1/v2 时写入每行，便于区分结果）")
    ap.add_argument("--out", type=str, default="")
    args = ap.parse_args()

    args.api_key = os.environ.get("POC_API_KEY", "")
    args.base_url = os.environ.get("POC_BASE_URL", "https://api.deepseek.com")
    args.model = os.environ.get("POC_MODEL", "deepseek-chat")
    if args.mode == "api" and not args.api_key:
        print("缺少 POC_API_KEY（api 模式必填）；无 key 请用 --mode estimate 预览量级")
        return 1

    scenes = ["polish", "reason"] if args.scene == "both" else [args.scene]
    out_rows = []
    for scene in scenes:
        corpus_file = CORPUS / ("polish-samples.json" if scene == "polish" else "match-reason-samples.json")
        corpus = json.loads(corpus_file.read_text(encoding="utf-8"))
        for sample in corpus["samples"]:
            run_sample(scene, sample, args, out_rows)

    RESULTS.mkdir(parents=True, exist_ok=True)
    ts = datetime.now().strftime("%Y%m%d-%H%M%S")
    out_path = Path(args.out) if args.out else RESULTS / f"exp-{args.scene}-{args.mode}-{ts}.csv"
    fields = ["sample_id", "label", "scene", "mode", "prompt_chars", "prompt_tokens",
              "completion_tokens", "total_tokens", "cache_hit_tokens", "latency_ms",
              "raw_len", "cleaned_len", "truncated", "finish_reason", "auto_checks",
              "model", "max_tokens", "temperature", "timeout_s", "prompt_version", "output"]
    with open(out_path, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        w.writerows(out_rows)
    meta_path = Path(str(out_path) + ".meta.json")
    meta_path.write_text(json.dumps({
        "timestamp": ts,
        "scene": args.scene, "mode": args.mode, "model": args.model,
        "max_tokens": args.max_tokens, "temperature": args.temperature,
        "timeout_s": args.timeout, "prompt_version": args.prompt_version,
        "corpus": [f.name for f in sorted(CORPUS.glob("*.json"))],
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"结果已写入: {out_path}（元数据: {meta_path.name}）\n")

    # ===== 汇总 =====
    prices = {k: float(os.environ.get(k, 0) or 0)
              for k in ("POC_PRICE_IN", "POC_PRICE_OUT", "POC_PRICE_CACHE")}
    print("=" * 90)
    print(f"汇总  mode={args.mode}  max_tokens={args.max_tokens}  temperature={args.temperature}  "
          f"timeout={args.timeout}s  model={args.model}")
    print("=" * 90)
    per_scene = {}
    for scene in scenes:
        rows = [r for r in out_rows if r["scene"] == scene and r["mode"] in ("api", "estimate")]
        n = len(rows)
        if not n:
            continue
        pt = [r["prompt_tokens"] for r in rows]
        ct = [r["completion_tokens"] for r in rows]
        ht = [r["cache_hit_tokens"] for r in rows]
        lt = [r["latency_ms"] for r in rows if r["latency_ms"] > 0]
        avg_in = statistics.mean(pt)
        avg_out = statistics.mean(ct)
        avg_hit = statistics.mean(ht)
        # 成本口径：命中部分按缓存命中价计（DeepSeek prompt_cache_hit_tokens 已含在 prompt_tokens 内）
        cost = ((avg_in - avg_hit) * prices["POC_PRICE_IN"]
                + avg_hit * prices["POC_PRICE_CACHE"]
                + avg_out * prices["POC_PRICE_OUT"]) / 1e6
        print(f"\n[{scene}] 样例数={n} 平均输入 {avg_in:.0f} token / 平均输出 {avg_out:.0f} token"
              + (f" / 其中缓存命中 {avg_hit:.0f} token" if avg_hit > 0 else ""))
        print(f"  输出字符: 平均 {statistics.mean([r['cleaned_len'] for r in rows]):.0f} 字, "
              f"截断 {sum(1 for r in rows if r['truncated'])}/{n}")
        if lt:
            print(f"  延迟: p50={statistics.median(lt):.0f}ms  p95={statistics.quantiles(lt, n=20)[18]:.0f}ms  max={max(lt):.0f}ms")
        if cost > 0:
            print(f"  单次成本(含缓存命中折扣): {cost:.6f} 元")
        per_scene[scene] = (avg_in, avg_out, avg_hit, cost)
    if len(per_scene) == 2:
        (pi, po, ph, _), (ri, ro, rh, _) = per_scene["polish"], per_scene["reason"]
        day = 10 * (pi * prices["POC_PRICE_IN"] + po * prices["POC_PRICE_OUT"]) / 1e6 + \
              30 * (ri * prices["POC_PRICE_IN"] + ro * prices["POC_PRICE_OUT"]) / 1e6
        if prices["POC_PRICE_IN"]:
            print(f"\n每用户每日成本上限（配额 10 润色 + 30 理由 全用满、无缓存命中）: {day:.4f} 元/人/天")
        else:
            print("\n未配置 POC_PRICE_* 价格环境变量，跳过成本估算（实验当天查官方价目后配置）")
    print("\n注意: --mode estimate 的数字为字符级估算（汉字≈0.6 token），以 api 模式 usage 为准并校准偏差。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
