# -*- coding: utf-8 -*-
"""Build Assignment-3 defense deck (16:9) for SADCampusMate.

Content follows the course requirements (docs/要求/System Analysis & Design Assignment_3.pdf)
and the teacher's guidance:
  - 12 min total (~10 min talk): ~7 min oral + 3 min pre-recorded demo video
  - explain the RATIONALE behind every design decision (why, alternatives)
  - demonstrate what is implemented; failures are welcome if explained
  - be ready for questions on experiment methodology, deployment, DB, hardware,
    network, timing, concurrency
Output: docs/assignment3/CampusMate_Assignment3_Defense.pptx
"""
import os
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.oxml.ns import qn

REPO = r"C:\Users\LENOVO\Desktop\camspus\SADCampusMate"
OUT = os.environ.get("PPT_OUT") or os.path.join(
    REPO, "docs", "assignment3", "CampusMate_Assignment3_Defense.pptx")

FONT = "Microsoft YaHei"

INK    = RGBColor(0x21, 0x33, 0x40)   # dark slate
SUB    = RGBColor(0x5C, 0x6E, 0x7E)   # secondary gray
PRIM   = RGBColor(0x0B, 0x6E, 0x75)   # teal
PRIM_D = RGBColor(0x07, 0x48, 0x4E)   # dark teal
PRIM_L = RGBColor(0x9F, 0xC9, 0xCD)   # light teal (on dark bg)
ACC    = RGBColor(0xF2, 0x9A, 0x3E)   # orange accent
RED    = RGBColor(0xC2, 0x3A, 0x2A)   # failure red
GOOD   = RGBColor(0x1E, 0x7D, 0x4F)   # success green
PANEL  = RGBColor(0xF1, 0xF5, 0xF6)   # light panel
PANEL2 = RGBColor(0xE6, 0xEF, 0xF1)   # slightly darker panel
WHITE  = RGBColor(0xFF, 0xFF, 0xFF)
AMBER_BG = RGBColor(0xFD, 0xF3, 0xE2)
RED_BG   = RGBColor(0xFB, 0xEF, 0xEE)
VID_BG   = RGBColor(0x14, 0x21, 0x2B)

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]

# ---------------------------------------------------------------- helpers

def set_ea(run, name=FONT):
    """Set East-Asian typeface so Chinese renders in the right font."""
    rPr = run._r.get_or_add_rPr()
    ea = rPr.find(qn('a:ea'))
    if ea is None:
        ea = rPr.makeelement(qn('a:ea'), {})
        rPr.append(ea)
    ea.set('typeface', name)


def R(par, text, size=12, bold=False, color=INK, italic=False, font=FONT):
    r = par.add_run()
    r.text = text
    f = r.font
    f.name = font
    f.size = Pt(size)
    f.bold = bold
    f.italic = italic
    f.color.rgb = color
    set_ea(r, font)
    return r


def box(slide, x, y, w, h, fill=None, line=None, shape=MSO_SHAPE.RECTANGLE,
        radius=None, line_w=0.75):
    sp = slide.shapes.add_shape(shape, Inches(x), Inches(y), Inches(w), Inches(h))
    sp.shadow.inherit = False
    if fill is None:
        sp.fill.background()
    else:
        sp.fill.solid()
        sp.fill.fore_color.rgb = fill
    if line is None:
        sp.line.fill.background()
    else:
        sp.line.color.rgb = line
        sp.line.width = Pt(line_w)
    if radius is not None and shape == MSO_SHAPE.ROUNDED_RECTANGLE:
        try:
            sp.adjustments[0] = radius
        except Exception:
            pass
    return sp


def txt(slide, x, y, w, h, paras, anchor=MSO_ANCHOR.TOP, wrap=True):
    """paras: list of dicts: runs=[(text,{kw})], size, bold, color, level,
    bullet=(char,color) or None, space_after, space_before, align, line_spacing."""
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tb.text_frame
    tf.word_wrap = wrap
    tf.vertical_anchor = anchor
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
    first = True
    for spec in paras:
        p = tf.paragraphs[0] if first else tf.add_paragraph()
        first = False
        p.level = spec.get('level', 0)
        p.alignment = spec.get('align', PP_ALIGN.LEFT)
        p.space_after = Pt(spec.get('space_after', 6))
        p.space_before = Pt(spec.get('space_before', 0))
        p.line_spacing = spec.get('line_spacing', 1.06)
        bspec = spec.get('bullet')
        if bspec:
            bchar, bcolor = bspec
            R(p, bchar + " ", size=spec.get('size', 12), bold=True, color=bcolor)
        for t, kw in spec.get('runs', [(spec.get('text', ''), {})]):
            R(p, t,
              size=kw.get('size', spec.get('size', 12)),
              bold=kw.get('bold', spec.get('bold', False)),
              color=kw.get('color', spec.get('color', INK)),
              italic=kw.get('italic', False))
    return tb


def B(slide, x, y, w, h, items, size=12, gap=6, line_spacing=1.08,
      anchor=MSO_ANCHOR.TOP):
    """Shortcut for bullet lists. items: (text, level, opts-dict)."""
    paras = []
    for it in items:
        text, level = it[0], it[1]
        opts = it[2] if len(it) > 2 else {}
        spec = dict(runs=[(text, opts)], size=opts.get('size', size),
                    bold=opts.get('bold', False), color=opts.get('color', INK),
                    level=level, space_after=opts.get('gap', gap),
                    line_spacing=opts.get('line_spacing', line_spacing),
                    align=opts.get('align', PP_ALIGN.LEFT))
        if opts.get('bullet', level == 0):
            spec['bullet'] = ("▪", opts.get('bcolor', ACC if level == 0 else SUB))
            if level == 1:
                spec['bullet'] = ("–", SUB)
        if level >= 2:
            spec['bullet'] = None
        paras.append(spec)
    return txt(slide, x, y, w, h, paras, anchor=anchor)


def table(slide, x, y, col_ws, header, rows, font_size=11, header_h=0.42,
          row_h=0.6, aligns=None):
    """rows: list of rows; each cell: str or (runs, opts). runs=[(text,{kw})]."""
    n_r, n_c = len(rows) + 1, len(header)
    gf = slide.shapes.add_table(n_r, n_c, Inches(x), Inches(y),
                                Inches(sum(col_ws)), Inches(header_h + row_h * len(rows)))
    t = gf.table
    t.first_row = False
    t.horz_banding = False
    for i, cw in enumerate(col_ws):
        t.columns[i].width = Inches(cw)
    t.rows[0].height = Inches(header_h)
    for i in range(1, n_r):
        t.rows[i].height = Inches(row_h)
    for j, htext in enumerate(header):
        c = t.cell(0, j)
        c.fill.solid()
        c.fill.fore_color.rgb = PRIM
        c.margin_left = Inches(0.08)
        c.margin_right = Inches(0.06)
        c.margin_top = Inches(0.02)
        c.margin_bottom = Inches(0.02)
        c.vertical_anchor = MSO_ANCHOR.MIDDLE
        p = c.text_frame.paragraphs[0]
        p.alignment = PP_ALIGN.LEFT
        p.line_spacing = 1.0
        R(p, htext, size=font_size, bold=True, color=WHITE)
    for i, row in enumerate(rows, start=1):
        for j, cellval in enumerate(row):
            c = t.cell(i, j)
            c.fill.solid()
            c.fill.fore_color.rgb = WHITE if i % 2 == 1 else RGBColor(0xF3, 0xF7, 0xF8)
            c.margin_left = Inches(0.08)
            c.margin_right = Inches(0.06)
            c.margin_top = Inches(0.03)
            c.margin_bottom = Inches(0.03)
            c.vertical_anchor = MSO_ANCHOR.MIDDLE
            runs, opts = (cellval, {}) if isinstance(cellval, str) else cellval
            if isinstance(runs, str):
                runs = [(runs, {})]
            if isinstance(runs, dict):
                runs = [(runs.get('text', ''), runs)]
            p = c.text_frame.paragraphs[0]
            p.alignment = (aligns[j] if aligns else PP_ALIGN.LEFT)
            p.line_spacing = 1.02
            for t_, kw in runs:
                R(p, t_,
                  size=kw.get('size', opts.get('size', font_size)),
                  bold=kw.get('bold', opts.get('bold', False)),
                  color=kw.get('color', opts.get('color', INK)))
    return t


def stat(slide, x, y, w, h, num, label, num_color=PRIM, num_size=30,
         fill=PANEL, label_color=SUB):
    box(slide, x, y, w, h, fill=fill, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.10)
    txt(slide, x, y + 0.10, w, 0.62,
        [dict(runs=[(num, dict(bold=True, color=num_color))], size=num_size,
              align=PP_ALIGN.CENTER)])
    txt(slide, x, y + h - 0.46, w, 0.36,
        [dict(runs=[(label, dict())], size=10.5, color=label_color,
              align=PP_ALIGN.CENTER)])


def header(slide, title, kicker, page):
    box(slide, 0, 0, 13.333, 0.055, fill=PRIM)
    txt(slide, 0.55, 0.24, 12.2, 0.3,
        [dict(runs=[(kicker, dict(bold=True))], size=11, color=ACC)])
    txt(slide, 0.55, 0.50, 12.2, 0.62,
        [dict(runs=[(title, dict(bold=True))], size=25, color=INK)])
    box(slide, 0.57, 1.18, 1.05, 0.045, fill=ACC)
    txt(slide, 0.55, 7.06, 9.0, 0.3,
        [dict(runs=[("CampusMate · System Analysis & Design · Assignment 3 答辩", dict())],
              size=9, color=SUB)])
    txt(slide, 11.9, 7.06, 0.9, 0.3,
        [dict(runs=[("%d / 17" % page, dict())], size=9, color=SUB,
              align=PP_ALIGN.RIGHT)])


def notes(slide, text):
    slide.notes_slide.notes_text_frame.text = text


def new_slide():
    return prs.slides.add_slide(BLANK)

# ---------------------------------------------------------------- S1 cover
s = new_slide()
box(s, 0, 0, 13.333, 7.5, fill=PRIM_D)
box(s, 0, 7.42, 13.333, 0.08, fill=ACC)
txt(s, 0.9, 0.85, 11.5, 0.4,
    [dict(runs=[("System Analysis and Design · Group Project · Assignment 3（30%）", dict())],
          size=13, color=PRIM_L)])
txt(s, 0.9, 1.55, 11.5, 1.5,
    [dict(runs=[("CampusMate", dict())], size=58, bold=True, color=WHITE)])
txt(s, 0.9, 2.75, 11.5, 0.7,
    [dict(runs=[("校园组队小程序 —— 设计精化与实现", dict())], size=26, bold=True, color=WHITE)])
box(s, 0.92, 3.62, 2.6, 0.05, fill=ACC)
txt(s, 0.9, 3.95, 11.5, 0.4,
    [dict(runs=[("Part III：Design Refinement and Implementation · 现场答辩（12 分钟，含 Q&A）· 全员到场", dict())],
          size=14, color=PRIM_L)])
chips = [("赵恩泽", "后端 / AI POC / 集成"),
         ("孙铭坤", "前端 A：首页 · 详情 · 发布"),
         ("雷凯", "前端 B：组队 · 消息 · 个人中心")]
cx = 0.9
for name, role in chips:
    box(s, cx, 4.85, 3.75, 0.85, fill=PRIM, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.16)
    txt(s, cx + 0.25, 4.98, 3.4, 0.35,
        [dict(runs=[(name, dict(bold=True))], size=14, color=WHITE)])
    txt(s, cx + 0.25, 5.32, 3.4, 0.3,
        [dict(runs=[(role, dict())], size=10, color=PRIM_L)])
    cx += 3.92
txt(s, 0.9, 6.45, 11.9, 0.6,
    [dict(runs=[("代码仓库 github.com/Stonerxx/SADCampusMate · 交付材料 docs/assignment3/（9 项 Artifact）", dict())],
          size=12, color=PRIM_L),
     dict(runs=[("幻灯片与演示视频将于答辩前上传 Canvas", dict())], size=12, color=PRIM_L,
          space_before=2)])
notes(s, "开场（约 15 秒）：介绍项目与成员。强调：本次汇报先讲「为什么」再演示「做了什么」，"
        "所有数字均可从仓库复现。")

# ---------------------------------------------------------------- S2 roadmap
s = new_slide()
header(s, "10 分钟路线图：先讲「为什么」，再演示「做了什么」", "00 · 路线", 2)
steps = [
    ("0:00–1:00", "项目与现状快照", "交付了什么：12 页面 / 88 接口 / 17 表"),
    ("1:00–3:30", "设计精化与关键决策", "每项决策的理由、备选与推翻记录"),
    ("3:30–5:30", "AI 应用 PoC 实验", "问题 → 方法 → 结果 → 回写代码"),
    ("5:30–8:30", "系统演示（预录视频 3 分钟）", "已实现内容的实操展示"),
    ("8:30–9:30", "AI 编码与 agentic 开发", "怎么用、怎么验证、失败尝试"),
    ("9:30–10:00", "现状、局限与向生产推进", "主动交代缺口及原因"),
]
y = 1.55
for t1, t2, t3 in steps:
    box(s, 0.55, y, 2.15, 0.72, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.14)
    txt(s, 0.75, y + 0.09, 1.95, 0.3, [dict(runs=[(t1, dict(bold=True))], size=13, color=PRIM)])
    txt(s, 0.75, y + 0.37, 1.95, 0.3, [dict(runs=[(t2, dict())], size=10.5, color=SUB)])
    txt(s, 2.85, y + 0.10, 9.4, 0.55, [dict(runs=[(t3, dict())], size=13, color=INK)])
    y += 0.82
box(s, 0.55, y + 0.08, 12.23, 0.62, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.14)
txt(s, 0.8, y + 0.16, 11.8, 0.5,
    [dict(runs=[("答辩口径：", dict(bold=True, color=ACC)),
                ("演示优先预录视频（现场可兜底）；局限不回避——每项缺口都有「为什么没做 / 什么时候做」；"
                 "评分重点在决策依据与设计原则的运用，而非方案的完美程度。", dict(color=INK))], size=12)])
notes(s, "约 15 秒过路线图。强调与老师要求对齐：12 分钟含 Q&A，约 10 分钟汇报演示、2 分钟提问；"
        "我们按 7 分钟口头 + 3 分钟视频分配。")

# ---------------------------------------------------------------- S3 snapshot
s = new_slide()
header(s, "CampusMate：面向高校学生的「组队前」微信小程序", "01 · 现状快照", 3)
B(s, 0.55, 1.5, 6.05, 3.4, [
    ("学生发布课程/活动招募帖或个人求组帖，按课程、技能、角色、时间片检索；"
     "申请/邀请双向确认组队，确认后才分级展示联系方式。", 0, dict(size=12.5, bullet=False, gap=10)),
    ("认证：微信 openid 网关注入 + JWT（2h 访问 / 7d 刷新轮换）", 0, dict(size=11.5, gap=3)),
    ("课程目录：管理员 CSV 导入（file_hash 幂等、逐行容错）", 0, dict(size=11.5, gap=3)),
    ("帖子：招募/求组帖全状态机（7/15/30 天有效期、暂停/重发/关闭）", 0, dict(size=11.5, gap=3)),
    ("匹配：100 分制规则匹配 + 6 类可解释 facts（明细合计=总分）", 0, dict(size=11.5, gap=3)),
    ("组队：申请/邀请、名额事务防超卖、联系方式三级可见", 0, dict(size=11.5, gap=3)),
    ("消息：11 类业务事件落库 + 订阅消息推送 T1–T5（afterCommit）", 0, dict(size=11.5, gap=3)),
    ("AI：润色/推荐理由（每日配额 + 24h 缓存 + 3s 超时 + 模板降级）", 0, dict(size=11.5, gap=3)),
    ("运维：限流（429+Retry-After）、内容安全、内部任务", 0, dict(size=11.5, gap=3)),
])
imgs = [("mu1-home.png", "首页"), ("mu2-detail.png", "详情"), ("mu3-editor.png", "发布"), ("mu7-messages.png", "消息")]
ix = 6.85
for f, cap in imgs:
    pic = s.shapes.add_picture(os.path.join(REPO, "docs", f), Inches(ix), Inches(1.55),
                               width=Inches(1.45))
    txt(s, ix, 4.78, 1.45, 0.3, [dict(runs=[(cap, dict())], size=10, color=SUB, align=PP_ALIGN.CENTER)])
    ix += 1.57
txt(s, 6.85, 5.15, 5.9, 0.3,
    [dict(runs=[("Part I 原型截图（MU1/MU2/MU3/MU7）——本答辩演示为真实前后端联调版本", dict())],
          size=10, color=SUB)])
stat(s, 0.55, 5.75, 2.95, 1.15, "12", "前端页面（21 个 JS 文件）")
stat(s, 3.62, 5.75, 2.95, 1.15, "88", "接口映射（13 个 Controller）")
stat(s, 6.69, 5.75, 2.95, 1.15, "17", "MySQL 表（Flyway V1–V3）")
stat(s, 9.76, 5.75, 3.02, 1.15, "77+9+37", "单测/冒烟/E2E 全绿", num_size=24)
notes(s, "约 40 秒。给整体印象：功能闭环 100% 已实现、本地真实 MySQL 联调通过；尚未上云——"
        "为什么没上云在「现状与缺口」页主动交代。测试数字当天可现场复现（mvn test）。")

# ---------------------------------------------------------------- S4 evolution
s = new_slide()
header(s, "设计如何演进：冻结基线 + 四轮增量修订", "02 · 设计精化", 4)
steps = [
    ("12-13", "P0 设计冻结", "4 份设计文档\n20 条开放决策 D1–D20\nD2/D3/D4/D6/D8 全员确认"),
    ("12-14", "骨架落地", "17 表 + 认证/资料/课程\n数据模型实现修正\n（索引/时间列/真实外键）"),
    ("12-17~18", "核心闭环 + 六切片", "状态机/匹配/事务/消息\nAI/订阅/任务/CSV/限流/安全\n契约增量 §2.7–2.10"),
    ("12-26", "联调缺口补丁", "统一匹配来源\n默认时段 / timeSlot 筛选\n单条消息移除 · Flyway V3"),
]
x = 0.55
for i, (d, t_, body_) in enumerate(steps):
    box(s, x, 1.6, 2.95, 2.55, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
    txt(s, x + 0.2, 1.74, 2.6, 0.3, [dict(runs=[("%d  %s" % (i + 1, d), dict(bold=True))], size=12.5, color=ACC)])
    txt(s, x + 0.2, 2.08, 2.6, 0.35, [dict(runs=[(t_, dict(bold=True))], size=13, color=INK)])
    for li, ln in enumerate(body_.split("\n")):
        txt(s, x + 0.2, 2.5 + li * 0.42, 2.62, 0.4, [dict(runs=[(ln, dict())], size=10.5, color=SUB)])
    x += 3.09
box(s, 0.55, 4.5, 6.05, 1.5, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 0.8, 4.64, 5.6, 0.3, [dict(runs=[("方向修正（一）来自 AI 实验", dict(bold=True))], size=12.5, color=PRIM)])
B(s, 0.8, 4.98, 5.65, 1.0, [
    ("DeepSeek 默认 thinking 模式吞掉输出预算（4/10 产出为空）→ 关 thinking、分场景 max_tokens、压缩提示词", 0,
     dict(size=11, bullet=False, gap=3)),
    ("人均日成本上限 ¥0.0642 → ¥0.0171（-73%）", 0, dict(size=11, bullet=False, gap=3, bold=True, color=GOOD)),
])
box(s, 6.73, 4.5, 6.05, 1.5, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 6.98, 4.64, 5.6, 0.3, [dict(runs=[("方向修正（二）来自联调", dict(bold=True))], size=12.5, color=PRIM)])
B(s, 6.98, 4.98, 5.65, 1.0, [
    ("无求组帖时匹配上限仅 35 分、有帖 100 分——口径不可比 → 统一三级匹配来源", 0,
     dict(size=11, bullet=False, gap=3)),
    ("首页/详情/审核/推荐理由同帖同人同分", 0, dict(size=11, bullet=False, gap=3, bold=True, color=GOOD)),
])
box(s, 0.55, 6.22, 12.23, 0.62, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.14)
txt(s, 0.8, 6.30, 11.8, 0.5,
    [dict(runs=[("基线纪律：", dict(bold=True, color=ACC)),
                ("设计文档 v0 冻结、变更以「增量」记录；SRS 保持 v1.3，v1.4 变更单列 diff 文档，答辩反馈后一次性并入——"
                 "避免边开发边改基线造成口径漂移。", dict(color=INK))], size=11.5)])
notes(s, "约 40 秒。要点：设计是「基线冻结 + 增量」而非推倒重来；两个方向性修正都有证据来源"
        "（实验数据、联调缺陷），呼应「决策要有依据」。")

# ---------------------------------------------------------------- S5 decisions 1
s = new_slide()
header(s, "关键决策（一）：为什么是「云托管 + 规则匹配 + LLM 只转写」", "02 · 设计精化", 5)
table(s, 0.55, 1.5,
      [1.3, 3.5, 4.75, 2.68],
      ["决策", "选择", "理由（为什么）", "被否的备选及原因"],
      [
          [("D-1 部署", dict(bold=True, color=PRIM)),
           "微信云托管（Spring Boot + MySQL）",
           "SRS 锁定技术栈，云托管是唯一不改后端形态的托管；callContainer 免域名备案；"
           "网关注入 X-WX-OPENID 免 code2session",
           "云开发=云函数+文档库，需重写后端；自建服务器需备案与运维"],
          [("D-2 匹配", dict(bold=True, color=PRIM)),
           "确定性规则 100 分制：课程30/技能25/角色20/时间15/年级专业5/新鲜度5",
           "每 1 分都能对回一条事实 → 可解释、可现场答辩；分数只用于排序，不自动决策",
           "ML 推荐：无训练数据、黑盒；LLM 打分：成本高、不稳定（实验证实推理浪费）"],
          [("D-3 LLM 角色", dict(bold=True, color=PRIM)),
           "只做「事实 → 一句话」转写，不参与评分",
           "确定性来自规则引擎；理由失败降级模板、润色失败 503；无正向事实 0 token 短路",
           "LLM 直接评分：违反可解释性；推理 token 浪费严重（见 PoC）"],
      ],
      font_size=11, header_h=0.42, row_h=1.06)
box(s, 0.55, 5.55, 12.23, 0.85, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
txt(s, 0.8, 5.68, 11.8, 0.62,
    [dict(runs=[("三项决策指向同一条原则：", dict(bold=True, color=PRIM)),
                ("确定性来自规则与结构，LLM 只做最外层体验。", dict(bold=True)),
                ("结果：可解释（答辩能讲清每个分数）、可降级（LLM 挂掉功能不挂）、可审计（成本可算）。", dict())],
          size=12, line_spacing=1.15)])
notes(s, "约 70 秒。这是最核心的一页——老师评分看「为什么」。每项决策按「选择→理由→被否备选」讲；"
        "D-2 强调可解释性：每分对回一条事实。")

# ---------------------------------------------------------------- S6 decisions 2
s = new_slide()
header(s, "关键决策（二）：正确性与隐私靠结构保证", "02 · 设计精化", 6)
cards = [
    ("D-5 名额事务防超卖",
     [("状态机 + 条件 UPDATE + FOR UPDATE 行锁：并发通过/退出/解散全部串行化，写操作幂等（BR-23/24）", 0, dict(size=10.5, gap=3)),
      ("不选：应用层分布式锁（多实例需额外组件）；纯乐观锁（「满员批量失效」重试复杂）", 1, dict(size=10.5, gap=3))]),
    ("D-6 联系方式唯一出口",
     [("ContactService 三级可见：未确认 403 / 确认后按用户开关 / 关系结束收回", 0, dict(size=10.5, gap=3)),
      ("列表 DTO 永不携带联系方式字段 → 泄露面收敛到一个类（SEC-3）", 0, dict(size=10.5, gap=3)),
      ("不选：各 DTO 直接带——任何一处漏映射即泄露", 1, dict(size=10.5, gap=3))]),
    ("D-8 推送时机 afterCommit",
     [("业务事务提交后才推送：失败只影响 push_status，不阻塞申请/审批响应", 0, dict(size=10.5, gap=3)),
      ("不选：事务内同步推送（慢、失败回滚业务）；异步队列（本规模过度设计）", 1, dict(size=10.5, gap=3))]),
]
x = 0.55
for title, items in cards:
    box(s, x, 1.5, 3.97, 3.6, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.06)
    box(s, x, 1.5, 3.97, 0.5, fill=PRIM, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.06)
    txt(s, x + 0.22, 1.58, 3.6, 0.35, [dict(runs=[(title, dict(bold=True))], size=13.5, color=WHITE)])
    B(s, x + 0.22, 2.2, 3.55, 2.85, items)
    x += 4.13
box(s, 0.55, 5.42, 12.23, 0.95, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
txt(s, 0.8, 5.55, 11.8, 0.72,
    [dict(runs=[("同批决策还有：", dict(bold=True, color=ACC)),
                ("D-7 AI 配额用 MySQL GET_LOCK 命名锁 + 按天计数，缓存先于配额（命中不占限额）；", dict()),
                ("D-9 内容安全演示期 fail-open 放行+告警、上线前改 fail-close（测试号调 msgSecCheck 不稳定，演示优先）。", dict())],
          size=11.5, line_spacing=1.15)])
notes(s, "约 50 秒。强调「结构保证」：超卖与隐私泄露不靠开发者自觉，而是靠行锁与唯一出口这种"
        "结构性约束；每张卡都有被否备选。")

# ---------------------------------------------------------------- S7 decisions 3
s = new_slide()
header(s, "关键决策（三）：被联调推翻的口径——匹配分统一", "02 · 设计精化", 7)
box(s, 0.55, 1.5, 6.05, 2.6, fill=RED_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 0.8, 1.64, 5.6, 0.35, [dict(runs=[("联调暴露的口径矛盾（前端 B 实测发现）", dict(bold=True))], size=13, color=RED)])
B(s, 0.8, 2.08, 5.6, 2.0, [
    ("无求组帖的学生匹配上限仅 35 分，有帖时 100 分——两种口径的分数不可比", 0, dict(size=11.5, gap=4)),
    ("同一学生在首页列表、帖子详情、审核列表的分数互相矛盾", 0, dict(size=11.5, gap=4)),
    ("根源：匹配事实的来源不统一（帖子 vs 个人资料）", 0, dict(size=11.5, gap=4)),
])
box(s, 6.73, 1.5, 6.05, 2.6, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 6.98, 1.64, 5.6, 0.35, [dict(runs=[("D-4 统一匹配来源（回写 StudentMatchService）", dict(bold=True))], size=13, color=PRIM)])
B(s, 6.98, 2.08, 5.6, 2.0, [
    ("三级来源：指定求组帖 → 最近有效同课程求组帖 → 个人资料（上限 100/35/50）", 0, dict(size=11.5, gap=4)),
    ("同帖同人同分：首页/详情/审核/推荐理由同口径", 0, dict(size=11.5, gap=4, bold=True)),
    ("顺带修 I1：审核列表申请人技能批量加载（原先逐条加载为空）", 0, dict(size=11.5, gap=4)),
])
box(s, 0.55, 4.32, 12.23, 1.0, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 0.8, 4.46, 11.8, 0.75,
    [dict(runs=[("D-11 PATCH /me 的 timeSlots 三态语义：", dict(bold=True, color=PRIM)),
                ("null=不改 · []=清空 · 非法格式 400。", dict(bold=True)),
                ("理由：资料页整单保存与「只改昵称」两类调用都要兼容；若「缺省即清空」，旧客户端漏传会误删用户设置。", dict())],
          size=12, line_spacing=1.18)])
box(s, 0.55, 5.6, 12.23, 0.95, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
txt(s, 0.8, 5.73, 11.8, 0.72,
    [dict(runs=[("这页的教训：", dict(bold=True, color=ACC)),
                ("契约先行让 3 人并行开发无阻塞，联调缺口收敛为一次补丁（PR #9/#10），"
                 "并用 37 项端到端契约断言一次性验证——「连接处」的问题靠契约测试发现，而不是靠演示时运气。", dict())],
          size=11.5, line_spacing=1.15)])
notes(s, "约 45 秒。这页是「为什么改」最直观的例子：讲口径矛盾 → 三级来源方案 → 为什么不能只按个人资料"
        "或只按帖子（一个缺时间维度、一个多数学生没有帖子退化为 0）。")

# ---------------------------------------------------------------- S8 PoC questions
s = new_slide()
header(s, "AI 应用 PoC：四个「拍脑袋」假设与一个隐私缺口", "03 · PoC 实验", 8)
box(s, 0.55, 1.5, 6.05, 3.9, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 0.8, 1.64, 5.6, 0.35, [dict(runs=[("代码静态分析提出的假设（进实验对照表）", dict(bold=True))], size=13, color=PRIM)])
B(s, 0.8, 2.08, 5.6, 3.2, [
    ("P1 预算矛盾：润色宣称 ≤1000 字，max_tokens=300 ≈ 500 字；理由 ≤80 字却留 6 倍余量", 0, dict(size=11.5, gap=5)),
    ("P2 成本不可观测：ai_usage.tokens 恒为 0——「每人每天最多花多少钱」系统答不了", 0, dict(size=11.5, gap=5)),
    ("P3 参数无依据：temperature=0.7 / max_tokens=300 / 3s 超时全是拍脑袋默认值", 0, dict(size=11.5, gap=5)),
    ("→ 用 API 返回的真实 usage 校准估算，逐项对照验证或推翻", 0, dict(size=11.5, gap=5, bold=True, color=GOOD)),
])
box(s, 6.73, 1.5, 6.05, 3.9, fill=RED_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 6.98, 1.64, 5.6, 0.35, [dict(runs=[("P4 隐私缺口（语料审查发现，实验前已修复）", dict(bold=True))], size=13, color=RED)])
B(s, 6.98, 2.08, 5.6, 3.2, [
    ("润色把用户草稿原样外发第三方 LLM，联系方式随之上传，违反 AI-PRI-1", 0, dict(size=11.5, gap=5)),
    ("修复：发送前打码（占位符）→ 缓存 key 用打码版 → 输出按原文恢复 → 截断不落在联系方式中间", 0, dict(size=11.5, gap=5)),
    ("两轮 review 才闭合：第一版漏分隔符手机号（138-1234-5678）与 vx/wx/威信 标签", 0, dict(size=11.5, gap=5)),
    ("验证：假 HTTP 服务器捕获请求体，断言 LLM 收到的字节不含原文", 0, dict(size=11.5, gap=5, bold=True)),
])
box(s, 0.55, 5.75, 12.23, 0.85, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
txt(s, 0.8, 5.88, 11.8, 0.62,
    [dict(runs=[("方法论：", dict(bold=True, color=ACC)),
                ("先静态分析提假设 → 实验验证/推翻 → 回写代码。", dict(bold=True)),
                ("全部实验轮次花费 ≈ ¥0.1——实验比拍脑袋便宜，且每个参数从此有据可查。", dict())],
          size=12, line_spacing=1.15)])
notes(s, "约 40 秒。P1–P4 是实验的「设计问题」来源；P4 强调隐私缺口是被语料审查抓出来的、"
        "实验前已修复——呼应「失败尝试也汇报」。")

# ---------------------------------------------------------------- S9 PoC method
s = new_slide()
header(s, "实验怎么做的：与生产同口径、可复现、可追溯", "03 · PoC 实验", 9)
box(s, 0.55, 1.5, 6.05, 4.6, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 0.8, 1.64, 5.6, 0.35, [dict(runs=[("方法与口径", dict(bold=True))], size=13, color=PRIM)])
B(s, 0.8, 2.06, 5.6, 3.95, [
    ("语料：polish 10 条（口语化/错别字/无标点/含联系方式/452 字长文/正常稿…）+ reason 5 组（含 0 正向事实→模板短路）", 0, dict(size=11, gap=5)),
    ("runner：Python 直连 DeepSeek OpenAI 兼容 API；参数、提示词、打码→恢复→截断流水线与 server RealLlmClient 完全一致", 0, dict(size=11, gap=5)),
    ("每行记录：prompt/completion token、延迟、finish_reason、截断判定、prompt sha256 + meta.json——任何数字可对回命令与参数", 0, dict(size=11, gap=5)),
    ("对照矩阵：thinking on/off · max_tokens 300/600/150 · 提示词 v1/v2 · 温度 0.3/0.7 · flash/v4-pro", 0, dict(size=11, gap=5)),
    ("质量：五维 0–2 人工盲评表 + 自动检查（新增联系方式/前缀/超限）", 0, dict(size=11, gap=5)),
])
box(s, 6.73, 1.5, 6.05, 4.6, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 6.98, 1.64, 5.6, 0.35, [dict(runs=[("实验环境（答辩可追问口径）", dict(bold=True))], size=13, color=PRIM)])
B(s, 6.98, 2.06, 5.6, 3.95, [
    ("执行位置：开发机直连 DeepSeek 官方 API，未部署服务器、未走 Mock", 0, dict(size=11, gap=5)),
    ("硬件：Intel i9-14900HX / 32GB 内存 / Windows 11", 0, dict(size=11, gap=5)),
    ("网络：本机网络直连 api.deepseek.com；延迟为单请求往返实测（p50 693ms 含网络）", 0, dict(size=11, gap=5)),
    ("时间：2026-12-25 16:22–16:45 北京时间 = UTC 08:22——DeepSeek 高峰价窗口（06:00–10:00 UTC），成本按当天官方高峰价计", 0, dict(size=11, gap=5)),
    ("并发：串行单条请求（15 样本/轮）——实验对象是模型行为，不是系统吞吐；系统压测未做（属局限，S15）", 0, dict(size=11, gap=5)),
    ("模型口径：实验 key 仅放行 flash 与 v4-pro；请求 deepseek-chat 被静默路由到 flash（S11 局限）", 0, dict(size=11, gap=5)),
])
box(s, 0.55, 6.3, 12.23, 0.55, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.14)
txt(s, 0.8, 6.38, 11.8, 0.42,
    [dict(runs=[("全部实验轮次（R0 双轮 + R1–R6 五轮）总花费 ≈ ¥0.1；价格口径写入环境变量、随报告记录查询日期。", dict())],
          size=12, color=INK)])
notes(s, "约 50 秒。这页直接预答老师对实验方法/环境/硬件/网络/并发/计价的追问；诚实交代「未压测」。"
        "强调同口径：runner 与 server 用同一份提示词与打码流水线，结论才能直接回写。")

# ---------------------------------------------------------------- S10 PoC results
s = new_slide()
header(s, "结果：一个隐蔽陷阱，五个参数对照", "03 · PoC 实验", 10)
box(s, 0.55, 1.45, 12.23, 0.92, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.10)
txt(s, 0.8, 1.54, 11.8, 0.76,
    [dict(runs=[("F1/F2 隐蔽陷阱：", dict(bold=True, color=ACC)),
                ("DeepSeek 默认 thinking=high——300 token 输出预算被推理占光，10 条润色 4 条 finish_reason=length 且产出 0 字。", dict())],
          size=12),
     dict(runs=[("关闭 thinking 后：成本 ÷3.4 · 延迟 2297→693ms · 截断 4/10→0 · 可见字数 28→92（+229%）", dict(bold=True, color=GOOD))],
          size=12, space_before=3)])
table(s, 0.55, 2.6,
      [1.15, 2.75, 4.3, 4.03],
      ["轮次", "对照", "结果", "结论"],
      [
          ["R1a", "polish max_tokens 600 vs 300", "输出 token/字数/截断无差异", "保持 300——反转 P1「必须加大」的判断"],
          ["R1b", "reason max_tokens 150", "实际仅用约 20 token，150 够用", "回写 150（安全上限减半）"],
          ["R2", "提示词 v1 vs v2（压缩+防幻觉措辞）", "输入 token -16%/-15%，输出与自动检查无回归", "回写 v2"],
          ["R3", "temperature 0.3 vs 0.7", "输出/成本无差异", "保留 0.7——不改同样留实验依据"],
          ["R6", "deepseek-v4-pro vs flash", "贵 2.5×、慢 2×、输出更短；452 字长文 3s 超时", "不换模型"],
      ],
      font_size=11, header_h=0.4, row_h=0.56)
box(s, 0.55, 6.15, 12.23, 0.7, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
txt(s, 0.8, 6.25, 11.8, 0.52,
    [dict(runs=[("旁证：", dict(bold=True, color=PRIM)),
                ("各轮自动检查仅 P05 触发预期标记（联系方式已打码发送），无新增联系方式/前缀/超限违规——打码流水线有效；"
                 "M01 无正向事实走模板短路、0 API 调用——降级设计有效。", dict())], size=11.5, line_spacing=1.1)])
notes(s, "约 60 秒。重点讲 R0：thinking 是「隐蔽陷阱」——默认参数下 4/10 次产出为空，用户看到的是"
        "服务不可用。R1a 反转了 P1 的静态分析判断（假设被实验推翻也是好结果）；R3 说明「不改」同样需要依据。")

# ---------------------------------------------------------------- S11 PoC writeback
s = new_slide()
header(s, "实验回写与局限：结论直接改代码，局限主动交代", "03 · PoC 实验", 11)
box(s, 0.55, 1.5, 6.05, 3.35, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 0.8, 1.62, 5.6, 0.35, [dict(runs=[("已回写 server（4 项，2026-12-27 落回代码库）", dict(bold=True))], size=13, color=PRIM)])
B(s, 0.8, 2.04, 5.6, 2.7, [
    ("请求体加 thinking:{type:disabled}（F1/F2：成本 ÷3.4、延迟 ÷3、截断归零）", 0, dict(size=11, gap=4)),
    ("max_tokens 分场景：MATCH_REASON 300→150，POLISH 保持 300（R1a/R1b）", 0, dict(size=11, gap=4)),
    ("提示词换 v2 压缩版（R2：输入 -16%/-15%，输出无回归）", 0, dict(size=11, gap=4)),
    ("AiServiceTest 增 2 个请求体断言（thinking/max_tokens/提示词 v2）——全量 77 通过", 0, dict(size=11, gap=4)),
])
box(s, 0.55, 5.05, 6.05, 1.5, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 0.8, 5.17, 5.6, 1.3,
    [dict(runs=[("成本模型（配额用满口径）", dict(bold=True, color=ACC))], size=12),
     dict(runs=[("每用户每日上限 ¥0.0642 → ¥0.0171（-73%）", dict(bold=True, color=RED))], size=13, space_before=4),
     dict(runs=[("单次：润色 ¥0.00062 · 推荐理由 ¥0.00040", dict(color=INK))], size=11.5, space_before=3)])
box(s, 6.73, 1.5, 6.05, 5.05, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 6.98, 1.62, 5.6, 0.35, [dict(runs=[("主动交代的局限（答辩可追问）", dict(bold=True))], size=13, color=RED)])
B(s, 6.98, 2.04, 5.6, 4.4, [
    ("R0.5 人工盲评未做：「LLM 比模板好多少」只有自动指标、没有五维质量分；若盲评显示模板已够好 → 主张该场景默认模板（决策反转也是有效结论）", 0, dict(size=11, gap=6)),
    ("语料 10+5 小样本、单次采样：结论按「发现机制问题」使用，不按「统计显著」使用", 0, dict(size=11, gap=6)),
    ("实验 key 下 deepseek-chat 被静默路由到 flash：生产 key 到位后需复核真实模型行为（O9）", 0, dict(size=11, gap=6)),
    ("R4 缓存收益未正式量化：仅有 13 token/次前缀缓存命中旁证", 0, dict(size=11, gap=6)),
])
notes(s, "约 40 秒。回写 4 项 + 成本模型是「实验有实际产出」的证据；右侧局限逐条主动交代，"
        "每项都有「为什么没做 + 什么时候做」——这页就是答辩 Q&A 的弹药库。")

# ---------------------------------------------------------------- S12 demo video
s = new_slide()
header(s, "系统演示（预录视频 3 分钟）", "04 · 演示", 12)
box(s, 1.6, 1.55, 10.13, 3.0, fill=VID_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.06)
txt(s, 1.6, 2.35, 10.13, 0.7,
    [dict(runs=[("▶  3 分钟演示视频（预录，现场播放）", dict(bold=True))], size=24, color=WHITE,
          align=PP_ALIGN.CENTER)])
txt(s, 1.6, 3.35, 10.13, 0.4,
    [dict(runs=[("真实前后端联调：本地 Spring Boot + 真实 MySQL + 微信开发者工具", dict())], size=13,
          color=PRIM_L, align=PP_ALIGN.CENTER)])
B(s, 0.55, 4.85, 7.5, 1.9, [
    ("登录 → 发布招募帖（AI 润色一次真实调用）", 0, dict(size=12, gap=4)),
    ("首页双信息流筛选（课程/技能/时段/keyword）→ 详情匹配分析（6 维 facts 解释）", 0, dict(size=12, gap=4)),
    ("申请 → 审核（含匹配度）→ 双向确认 → 联系方式三级可见", 0, dict(size=12, gap=4)),
    ("消息中心（11 类事件）+ 订阅推送 → 求组帖「学生看团队」统一匹配口径 → AI 推荐理由与降级兜底", 0, dict(size=12, gap=4)),
])
box(s, 8.3, 4.85, 4.48, 1.9, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 8.55, 4.98, 4.0, 0.35, [dict(runs=[("现场兜底（视频失败预案）", dict(bold=True))], size=13, color=PRIM)])
B(s, 8.55, 5.36, 4.05, 1.35, [
    ("本地 localhost + 开发者工具现场演示", 0, dict(size=11, gap=3)),
    ("AI_MOCK / WX_MOCK 一键切换降级链路", 0, dict(size=11, gap=3)),
    ("演示数据可脚本化重建（四账号）", 0, dict(size=11, gap=3)),
])
notes(s, "直接播放视频，不口头讲解（3 分钟）。视频内容即左侧四步；若现场播放失败，按右侧兜底路径"
        "本地演示，或说明「视频已上传 Canvas，现场改走本地演示」。")

# ---------------------------------------------------------------- S13 AI coding
s = new_slide()
header(s, "AI 编码怎么用：三个工具 + 协作纪律 + 五层验证", "05 · AI 编码", 13)
tool_cards = [
    ("后端", "Claude Code（CLI）", "13 Controller / 88 映射、实验体系、冒烟与 E2E 脚本"),
    ("前端 A", "DeepSeek Harness", "首页/详情/发布、三模式 API 封装与 Mock"),
    ("前端 B", "Codex", "个人中心/组队/消息/课程导入、两轮手测修正"),
    ("实验", "自研 runner", "人写 harness，AI 只做被评测对象"),
]
x = 0.55
for t1, t2, t3 in tool_cards:
    box(s, x, 1.5, 3.0, 1.05, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.09)
    txt(s, x + 0.18, 1.6, 2.7, 0.3, [dict(runs=[(t1 + " · " + t2, dict(bold=True))], size=11, color=PRIM)])
    txt(s, x + 0.18, 1.95, 2.7, 0.55, [dict(runs=[(t3, dict())], size=9.5, color=SUB)], wrap=True)
    x += 3.08
box(s, 0.55, 2.75, 12.23, 0.95, fill=AMBER_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.09)
txt(s, 0.8, 2.86, 11.8, 0.75,
    [dict(runs=[("协作纪律（写入 CONTRIBUTING）：", dict(bold=True, color=ACC)),
                ("每个 PR 注明「用了什么工具/做了什么/人工改了哪里」；docs/ai-log.md 14 条逐次记录；"
                 "关键逻辑（事务/状态机/权限）必须人工可解释；密钥与用户隐私不入 prompt；PR 至少 1 人 review。", dict())],
          size=11.5, line_spacing=1.15)])
txt(s, 0.55, 3.88, 6.0, 0.3, [dict(runs=[("五层验证（每轮必做）", dict(bold=True))], size=12.5, color=PRIM)])
chain = [
    ("① 编译/静态", "mvn compile / node --check"),
    ("② 77 单测", "状态机/匹配/事务/打码"),
    ("③ 测试替身", "假 HTTP 断言实际外发字节"),
    ("④ 冒烟+落库", "查 push_status / 配额计数"),
    ("⑤ 37 项 E2E", "真实 MySQL 双账号全链路"),
]
x = 0.55
for t1, t2 in chain:
    box(s, x, 4.2, 2.31, 0.95, fill=PANEL2, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.12)
    txt(s, x, 4.32, 2.31, 0.32, [dict(runs=[(t1, dict(bold=True))], size=11.5, color=PRIM_D, align=PP_ALIGN.CENTER)])
    txt(s, x, 4.66, 2.31, 0.4, [dict(runs=[(t2, dict())], size=9, color=SUB, align=PP_ALIGN.CENTER)])
    if x < 10.2:
        txt(s, x + 2.31, 4.4, 0.25, 0.4, [dict(runs=[("→", dict(bold=True))], size=14, color=ACC, align=PP_ALIGN.CENTER)])
    x += 2.48
box(s, 0.55, 5.45, 12.23, 1.1, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.10)
txt(s, 0.8, 5.58, 11.8, 0.9,
    [dict(runs=[("结论：", dict(bold=True, color=PRIM)),
                ("3 人一学期交付 88 接口 + 12 页面 + 完整实验体系——瓶颈在 review 与验证，不在生成。", dict(bold=True))],
          size=12.5),
     dict(runs=[("AI 产出的正确性上限 ≈ 人类审查与验证的严密程度：同一批 AI 代码，经五层验证后 77 单测 + 37 E2E 全绿；"
                 "跳过验证的部分（首版打码「看起来覆盖了」）即出事。", dict())], size=12, space_before=4, line_spacing=1.12)])
notes(s, "约 50 秒。讲清：AI 负责生成+首轮自检，人负责契约把关+对抗性审查+验证；设计基线全部人工冻结，"
        "AI 不参与需求决策。")

# ---------------------------------------------------------------- S14 AI failures
s = new_slide()
header(s, "失败尝试与教训（每一条都已改掉）", "05 · AI 编码", 14)
box(s, 0.55, 1.5, 7.35, 5.1, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.06)
txt(s, 0.8, 1.62, 6.9, 0.35, [dict(runs=[("失败清单（欢迎提问细节）", dict(bold=True))], size=13, color=RED)])
B(s, 0.8, 2.06, 6.9, 4.4, [
    ("一次生成大范围代码（12-14 骨架）→ 环境假设集中爆发：Lombok×JDK25 不兼容、分页插件拆包 → 改为按切片小步合入", 0, dict(size=11, gap=7)),
    ("匹配权重合计 105 > 满分 100（前端 A 首版）→ 人工抓出改回；WXML 不支持的方法调用改预计算字段", 0, dict(size=11, gap=7)),
    ("首版隐私打码「看着覆盖了主要格式」→ 两轮 review 用 P05 语料证明分隔符手机号/vx/威信仍漏发 → 教训：测实际外发字节，不测代码逻辑", 0, dict(size=11, gap=7)),
    ("让 AI 按「估算」定参数（P1：300 token 必须加大）→ 被实验反转方向（R1a：600 与 300 无差异）", 0, dict(size=11, gap=7)),
    ("工具过时判断：以为 /team-posts 不支持 timeSlot（按旧契约对齐）；另一工具建议的「区分匹配模式」方向对、但当时未成契约 → 12-26 才由联调修正", 0, dict(size=11, gap=7)),
])
box(s, 8.05, 1.5, 4.73, 5.1, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.06)
txt(s, 8.3, 1.62, 4.3, 0.35, [dict(runs=[("规律与经验", dict(bold=True))], size=13, color=PRIM)])
B(s, 8.3, 2.06, 4.3, 4.4, [
    ("错误总出在「连接处」（合计、契约口径、环境假设），不在「节点处」（单个接口/页面）→ 验证重点放连接处", 0, dict(size=11, gap=7, bold=True)),
    ("harness：现成工具（Claude Code / DeepSeek Harness / Codex）够用；自研实验 runner 的核心经验是「可追溯 > 快」——每个数字都能答出命令与参数", 0, dict(size=11, gap=7)),
    ("权衡：未搭多 agent 编排/持续评测 harness——3 人一学期规模下，CLI + 人工 review 投入产出比更优（这本身是个权衡结论）", 0, dict(size=11, gap=7)),
    ("放弃 LLM-as-judge 评测：同源偏差、不可复现、额外 token——坚持人工盲评，是对「AI 评 AI」风险的主动规避", 0, dict(size=11, gap=7)),
])
notes(s, "约 45 秒。老师明确欢迎失败尝试——每一条都按「现象 → 原因 → 改法 → 留下的机制」讲。"
        "重点讲打码两轮 review 与「连接处」规律。")

# ---------------------------------------------------------------- S15 status & gaps
s = new_slide()
header(s, "现状：功能闭环完成，到「生产」还差四件事", "06 · 现状与缺口", 15)
box(s, 0.55, 1.5, 6.05, 3.75, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 0.8, 1.62, 5.6, 0.35, [dict(runs=[("已完成（2026-12-26 基线）", dict(bold=True))], size=13, color=GOOD)])
B(s, 0.8, 2.04, 5.6, 3.1, [
    ("功能闭环 100%：登录 → 发帖 → 匹配 → 组队 → 消息 → AI", 0, dict(size=11.5, gap=5)),
    ("本地真实 MySQL 联调通过（双账号全链路）", 0, dict(size=11.5, gap=5)),
    ("77 单测 / 9 组前端冒烟 / 37 项 E2E 契约断言全绿", 0, dict(size=11.5, gap=5)),
    ("AI POC R0–R6 执行完毕、4 项回写、成本 -73%", 0, dict(size=11.5, gap=5)),
    ("演示数据可脚本化重建（四账号）", 0, dict(size=11.5, gap=5)),
])
box(s, 6.73, 1.5, 6.05, 3.75, fill=RED_BG, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.07)
txt(s, 6.98, 1.62, 5.6, 0.35, [dict(runs=[("缺口与原因（主动交代）", dict(bold=True))], size=13, color=RED)])
B(s, 6.98, 2.04, 5.6, 3.1, [
    ("G1 云托管未部署：无线上地址。prod 配置已就绪；优先级给了功能闭环与实验。12-27/28 部署或本地兜底二选一", 0, dict(size=11, gap=5)),
    ("G2 真实微信侧未验证：订阅真机推送 / msgSecCheck 真调 / 正式 AppID（本地 WX_MOCK 已走通链路）", 0, dict(size=11, gap=5)),
    ("G3/G4 CI 未接、AI 真实计量未接（实验已给出成本模型，接入为小改动）", 0, dict(size=11, gap=5)),
    ("G5 R0.5 盲评未做 · G6 申请/邀请撤回刻意推迟（状态机已保留 WITHDRAWN）", 0, dict(size=11, gap=5)),
])
box(s, 0.55, 5.45, 12.23, 1.2, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.08)
txt(s, 0.8, 5.58, 11.8, 0.3, [dict(runs=[("风险与缓解", dict(bold=True))], size=12.5, color=PRIM)])
B(s, 0.8, 5.92, 11.8, 0.75, [
    ("演示故障 → 预录视频后备、数据脚本化重建；LLM 高峰超时 → 3s 超时降级模板/503、演示前预热缓存；"
     "密钥泄露 → 全走环境变量、.env 已 gitignore；隐私 → 打码 + 唯一出口 + 上线前清旧 ai_cache。", 0,
     dict(size=11.5, bullet=False, gap=2, line_spacing=1.15)),
])
notes(s, "约 30 秒。口径：功能闭环完成 ≠ 生产就绪；每个缺口都给「为什么 + 什么时候做」。"
        "老师质疑「为什么没部署」时回答：优先级排序——闭环与实验的价值大于部署，且本地演示可兜底。")

# ---------------------------------------------------------------- S16 team & thanks
s = new_slide()
header(s, "团队分工与致谢", "07 · 收尾", 16)
table(s, 0.55, 1.6,
      [1.9, 3.2, 7.13],
      ["成员", "角色", "主要贡献"],
      [
          ["赵恩泽（ze913）", "后端 owner · AI POC · 集成",
           "全部后端实现与测试（10→77）、实验方案/语料/runner/R0–R6 与 4 项回写、冒烟与 37 项 E2E 脚本、部署规划、Assignment 3 材料汇总"],
          ["孙铭坤（Stonerxx）", "前端 A · 设计",
           "首页/详情/发布、三模式 API 封装与 Mock 服务、真实后端接口接入（PR #1/#3/#8/#10）、契约跟进"],
          ["雷凯（lkkk0216）", "前端 B · 联调",
           "个人中心/组队/消息/课程导入（PR #7）、四账号本地联调、定位两个后端缺陷促成 #9 修正、前端冒烟脚本"],
      ],
      font_size=11.5, header_h=0.45, row_h=0.78)
box(s, 0.55, 4.68, 12.23, 1.72, fill=PANEL, shape=MSO_SHAPE.ROUNDED_RECTANGLE, radius=0.09)
txt(s, 0.8, 4.84, 11.8, 1.45,
    [dict(runs=[("谢谢 · 请提问", dict(bold=True))], size=20, color=PRIM),
     dict(runs=[("代码仓库 github.com/Stonerxx/SADCampusMate（public，含运行说明）· 9 项 Artifact 见 docs/assignment3/ · "
                 "幻灯片与演示视频将于答辩前上传 Canvas", dict())], size=12.5, color=INK, space_before=8),
     dict(runs=[("答辩后的反馈将按 G7 计划并入 SRS v1.4 与设计文档，随最终提交（2027-01-01 19:00 前）入库。", dict())],
          size=12.5, color=INK, space_before=4)])
notes(s, "致谢后进入 Q&A（约 2 分钟）。附录页（S17）是环境与口径速查，老师追问方法论细节时翻到该页回答。")

# ---------------------------------------------------------------- S17 appendix Q&A
s = new_slide()
header(s, "附录 · 答辩预案（环境与口径速查）", "附 · Q&A 预案", 17)
table(s, 0.55, 1.5,
      [2.5, 9.73],
      ["老师可能问", "我们的回答口径"],
      [
          ["实验部署在哪里？", "未部署——开发机直连 DeepSeek 官方 API（OpenAI 兼容 chat/completions），未走 Mock；系统本身运行在本地 localhost:8080"],
          ["数据库在哪里？", "开发机本机 MySQL 8.0.46，库名 campusmate，Flyway V1–V3（17 表 + 种子课程 + time_slots）"],
          ["硬件配置？", "Intel i9-14900HX / 32GB 内存 / Windows 11（开发与实验同机）"],
          ["网络与带宽？", "本机网络直连 api.deepseek.com；未单独测带宽——延迟为实测请求往返（p50 693ms 含网络往返）"],
          ["什么条件下测的？", "2026-12-25 16:22–16:45 北京时间 = UTC 08:22（DeepSeek 高峰价窗口 06:00–10:00 UTC）；成本按当天官方高峰价计（保守口径）"],
          ["并发怎么给的？", "AI 实验串行单线程（15 样本/轮）——实验对象是模型行为而非系统吞吐；服务端有 Caffeine 固定窗口限流（429+Retry-After）但未做压测——如实承认，生产前需补"],
          ["为什么 LLM 不参与评分？", "可解释性优先：每 1 分可对回一条事实；LLM 打分贵且不稳（R0 证实推理 token 吃掉全部输出预算）；分数只用于排序、不自动决策"],
          ["匹配权重怎么定的？", "课程 30 / 技能 25 / 角色 20 / 时间 15 / 年级专业 5 / 新鲜度 5 = 100，权重来自需求优先级与 SRS 功能权重，只用于排序与解释"],
      ],
      font_size=10.5, header_h=0.4, row_h=0.62)
notes(s, "备用页。老师追问实验方法论/环境/并发时翻到此页；所有口径与 docs/experiments 与 assignment3 文档一致。")

prs.save(OUT)
print("saved:", OUT)
print("slides:", len(prs.slides.__iter__.__self__._sldIdLst))
