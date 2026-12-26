#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""AI 工具使用反思数据 —— 解析本地 Claude Code 会话记录（jsonl），统计 AI 辅助开发的 token 消耗与浪费点。

注意：这是「AI 开发工具使用反思」（Assignment 3 Artifact 6/8）的统计工具，
不是产品内 AI 应用（润色/推荐理由）的 POC runner——后者见 ai-poc/run_experiment.py。

用法:
  python analyze_tokens.py                     # 自动发现 ~/.claude/projects 下与当前仓库同名的会话目录
  python analyze_tokens.py --dir <目录>         # 指定会话目录
  python analyze_tokens.py <file.jsonl> ...    # 直接指定记录文件

输出:
  1) 每会话 token 汇总（input/cache_creation/cache_read/output/thinking、API 调用数、峰值上下文）
  2) 缓存命中率（cache_read / 计费输入总量）——衡量提示词策略的复用效率
  3) 工具调用分布
  4) 浪费点清单：最大的 tool_result（进入上下文后会被后续请求重复计费）、同一文件重复 Read
"""
import argparse
import json
import os
import sys
from collections import Counter, defaultdict

KB = 1024


def repo_root():
    """从当前工作目录向上找仓库根（含 .git 的目录），找不到返回 None。"""
    d = os.path.abspath(os.getcwd())
    while True:
        if os.path.exists(os.path.join(d, ".git")):
            return d
        parent = os.path.dirname(d)
        if parent == d:
            return None
        d = parent


def default_dir():
    """会话目录自动发现：Claude Code 项目目录名 = 仓库根路径（: 与 \\ / 换成 -），
    从当前仓库根推导——只有当前仓库确实对应那个目录时才使用（在别的仓库跑不会误用旧目录）。"""
    projects = os.path.join(os.path.expanduser("~"), ".claude", "projects")
    if not os.path.isdir(projects):
        return None
    root = repo_root()
    if root:
        expected = root.replace(":", "-").replace("\\", "-").replace("/", "-")
        direct = os.path.join(projects, expected)
        if os.path.isdir(direct):
            return direct
        # 兜底：目录名含当前仓库名（路径迁移/盘符不同时），仅在唯一命中时使用
        repo = os.path.basename(root)
        matches = [os.path.join(projects, d) for d in os.listdir(projects)
                   if repo.lower() in d.lower() and os.path.isdir(os.path.join(projects, d))]
        return matches[0] if len(matches) == 1 else None
    return None


def iter_lines(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            try:
                yield json.loads(line)
            except json.JSONDecodeError:
                continue


def result_size(content):
    """估算 tool_result 内容的 UTF-8 字节数。"""
    size = 0
    if isinstance(content, str):
        size = len(content.encode("utf-8"))
    elif isinstance(content, list):
        for x in content:
            if isinstance(x, dict) and x.get("type") == "text":
                size += len(x.get("text", "").encode("utf-8"))
            elif isinstance(x, str):
                size += len(x.encode("utf-8"))
    return size


def analyze(path):
    s = {
        "path": os.path.basename(path),
        "calls": 0,
        "input": 0, "cache_create": 0, "cache_read": 0, "output": 0, "thinking": 0,
        "peak_input": 0,
        "tool_calls": Counter(),
        "file_reads": Counter(),          # file_path -> 次数
        "file_read_bytes": Counter(),     # file_path -> 累计字节
        "big_results": [],                # (size, tool_name, file, tool_use_id)
        "big_prompts": [],                # (size, 预览)
        "summaries": 0,
        "first_ts": None, "last_ts": None,
    }
    tool_use_by_id = {}

    def add_usage(m):
        u = m.get("usage", {})
        if not u:
            return
        s["calls"] += 1
        s["input"] += u.get("input_tokens", 0)
        s["cache_create"] += u.get("cache_creation_input_tokens", 0)
        s["cache_read"] += u.get("cache_read_input_tokens", 0)
        s["output"] += u.get("output_tokens", 0)
        s["thinking"] += (u.get("output_tokens_details") or {}).get("thinking_tokens", 0)
        s["peak_input"] = max(s["peak_input"], u.get("input_tokens", 0))

    for obj in iter_lines(path):
        t = obj.get("type")
        ts = obj.get("timestamp")
        if ts:
            s["first_ts"] = ts if s["first_ts"] is None else s["first_ts"]
            s["last_ts"] = ts

        if t == "assistant":
            m = obj.get("message", {})
            add_usage(m)
            for c in m.get("content", []):
                if isinstance(c, dict) and c.get("type") == "tool_use":
                    name = c.get("name", "?")
                    s["tool_calls"][name] += 1
                    inp = c.get("input", {})
                    tool_use_by_id[c.get("id")] = (name, inp)
                    if name in ("Read", "read") and inp.get("file_path"):
                        fp = str(inp["file_path"])
                        s["file_reads"][fp] += 1

        elif t == "user":
            m = obj.get("message", {})
            content = m.get("content")
            if isinstance(content, str):
                if len(content.encode("utf-8")) > 400:
                    s["big_prompts"].append(
                        (len(content.encode("utf-8")), content[:80].replace("\n", " ")))
            elif isinstance(content, list):
                for c in content:
                    if not isinstance(c, dict):
                        continue
                    if c.get("type") == "tool_result":
                        size = result_size(c.get("content"))
                        if size > 0:
                            name, inp = tool_use_by_id.get(c.get("tool_use_id"), ("?", {}))
                            fp = str(inp.get("file_path", "")) if isinstance(inp, dict) else ""
                            s["big_results"].append((size, name, fp, c.get("tool_use_id")))
                            if name in ("Read", "read") and fp:
                                s["file_read_bytes"][fp] += size

        elif t == "summary":
            s["summaries"] += 1

    s["big_results"].sort(reverse=True)
    s["big_prompts"].sort(reverse=True)
    return s


def fmt_tok(n):
    if n >= 1_000_000:
        return f"{n/1_000_000:.2f}M"
    if n >= 1000:
        return f"{n/1000:.1f}K"
    return str(n)


def report(sessions):
    print("=" * 100)
    print("SADCampusMate AI 使用 POC —— Claude Code 会话 token 统计")
    print("=" * 100)
    total = {k: 0 for k in ("calls", "input", "cache_create", "cache_read", "output", "thinking")}
    tool_total = Counter()

    for s in sessions:
        billed_input = s["input"] + s["cache_create"] + s["cache_read"]
        hit = s["cache_read"] / billed_input * 100 if billed_input else 0
        print(f"\n### 会话 {s['path']}")
        print(f"  时间: {s['first_ts']} ~ {s['last_ts']}   API 调用数: {s['calls']}  压缩(summary)次数: {s['summaries']}")
        print(f"  input: {fmt_tok(s['input'])}  cache_creation: {fmt_tok(s['cache_create'])}  "
              f"cache_read: {fmt_tok(s['cache_read'])}  output: {fmt_tok(s['output'])}  "
              f"thinking: {fmt_tok(s['thinking'])}")
        print(f"  计费输入总量: {fmt_tok(billed_input)}   缓存命中率: {hit:.1f}%   峰值单请求上下文: {fmt_tok(s['peak_input'])}")
        for k in total:
            total[k] += s[k]
        tool_total.update(s["tool_calls"])

    print("\n" + "=" * 100)
    print("全部会话合计")
    print("=" * 100)
    billed = total["input"] + total["cache_create"] + total["cache_read"]
    print(f"  API 调用: {total['calls']}   input: {fmt_tok(total['input'])}   "
          f"cache_creation: {fmt_tok(total['cache_create'])}   cache_read: {fmt_tok(total['cache_read'])}   "
          f"output: {fmt_tok(total['output'])}   thinking: {fmt_tok(total['thinking'])}")
    print(f"  计费输入总量: {fmt_tok(billed)}   缓存命中率: {total['cache_read']/billed*100 if billed else 0:.1f}%")
    print(f"  input 占计费输入: {total['input']/billed*100 if billed else 0:.1f}%"
          f"（非缓存部分——每次请求重新传输的上下文）")

    print("\n工具调用分布 (top 15):")
    for name, n in tool_total.most_common(15):
        print(f"  {name:20s} {n}")

    # 浪费点 1：最大的 tool_result
    print("\n浪费点 1 —— 最大的 tool_result（进入上下文后会被后续每次请求重复计费）: top 10")
    all_big = sorted(
        [(sz, nm, fp, s["path"]) for s in sessions for sz, nm, fp, _ in s["big_results"]],
        reverse=True)
    for sz, nm, fp, sess in all_big[:10]:
        print(f"  {sz/KB:7.1f} KB  [{nm:12s}] {fp or '(无文件)'}   (会话 {sess})")

    # 浪费点 2：同一文件被重复完整读取
    print("\n浪费点 2 —— 同一文件被 Read 多次（次数 >= 3）:")
    file_reads = defaultdict(lambda: [0, 0])
    for s in sessions:
        for fp, n in s["file_reads"].items():
            file_reads[fp][0] += n
        for fp, b in s["file_read_bytes"].items():
            file_reads[fp][1] += b
    for fp, (n, b) in sorted(file_reads.items(), key=lambda kv: -kv[1][0]):
        if n >= 3:
            print(f"  {n:3d} 次, 累计约 {fmt_tok(b)} 字节  {fp}")

    # 长 prompt
    print("\n最长的人类输入 (top 5):")
    for sz, prev, sess in sorted([(sz, pv, s["path"]) for s in sessions for sz, pv in s["big_prompts"]],
                                 reverse=True)[:5]:
        print(f"  {sz/KB:5.1f} KB  {prev}   (会话 {sess})")


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description="解析本地 Claude Code 会话记录，统计 token 消耗与浪费点")
    ap.add_argument("--dir", help="会话目录（默认自动发现 ~/.claude/projects 下与当前仓库同名的目录）")
    ap.add_argument("files", nargs="*", help="直接指定 jsonl 记录文件")
    args = ap.parse_args()

    if args.files:
        paths = args.files
    else:
        d = args.dir or default_dir()
        if not d or not os.path.isdir(d):
            print("未找到会话记录目录。请用 --dir <目录> 指定，或先在本仓库会话中运行过 Claude Code。")
            return 1
        paths = sorted(os.path.join(d, f) for f in os.listdir(d) if f.endswith(".jsonl"))
        if not paths:
            print(f"目录中没有 .jsonl 会话记录: {d}")
            return 1
    sessions = [analyze(p) for p in paths]
    report(sessions)
    return 0


if __name__ == "__main__":
    sys.exit(main())
