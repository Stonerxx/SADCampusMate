// ui/capture_ui.js — 从 CampusMate_UI原型_weixin.html 一键生成 ui/mu1.png ~ mu7.png
// 用法：node ui/capture_ui.js（需要 Node、Edge/Chrome 与 Python(PIL)）
// 原理：窗口尺寸不可靠（Windows 下实际视口与请求值有偏移），故在超大窗口渲染后按像素自动裁剪手机边框
const fs = require('fs');
const path = require('path');
const os = require('os');
const { execFileSync } = require('child_process');

const ROOT = path.resolve(__dirname, '..');
const SRC = path.join(ROOT, 'CampusMate_UI原型_weixin.html');
const OUT = path.join(ROOT, 'ui');
const RAW = path.join(OUT, '_raw');

const BROWSER_CANDIDATES = [
  process.env.BROWSER,
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
].filter(Boolean);
const BROWSER = BROWSER_CANDIDATES.find(p => fs.existsSync(p));
if (!BROWSER) { console.error('未找到 Edge/Chrome，请用 BROWSER 环境变量指定路径'); process.exit(1); }

const html = fs.readFileSync(SRC, 'utf8');
const css = html.match(/<style>[\s\S]*?<\/style>/)[0];

// 按 MU 分节注释切分，每节提取一个 .phone 顶层块
const phones = [];
for (const chunk of html.split('<!-- ============')) {
  if (!chunk.includes('<div class="phone">')) continue;
  const body = chunk.replace(/<\/body>[\s\S]*$/, '');
  const m = body.match(/<div class="phone">[\s\S]*<\/div>\s*$/);
  if (!m) { console.error('解析 .phone 块失败'); process.exit(1); }
  phones.push(m[0]);
}
if (phones.length !== 7) { console.error(`预期 7 屏，实际 ${phones.length}`); process.exit(1); }

fs.mkdirSync(RAW, { recursive: true });
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'campusmate-ui-'));
const W = 500, H = 1000, DPR = 2; // 超大窗口（手机 375×812 完整落在其中），@2x

for (let i = 0; i < phones.length; i++) {
  // 白底、去阴影（阴影会干扰裁剪），手机保持 margin:0 auto 居中
  const page = `<!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8">${css}
<style>html,body{margin:0;padding:0;background:#fff}.tips,.screen-title{display:none}.phone{box-shadow:none}</style>
</head><body>${phones[i]}</body></html>`;
  const pageFile = path.join(tmp, `mu${i + 1}.html`);
  fs.writeFileSync(pageFile, page);

  const rawPng = path.join(RAW, `mu${i + 1}.png`);
  const url = 'file:///' + pageFile.replace(/\\/g, '/');
  execFileSync(BROWSER, [
    '--headless=new', '--disable-gpu', '--hide-scrollbars',
    '--no-first-run', '--no-default-browser-check',
    `--force-device-scale-factor=${DPR}`,
    `--window-size=${W},${H}`,
    `--screenshot=${rawPng}`,
    url,
  ], { stdio: 'ignore', timeout: 90000 });
  console.log(`✓ 原始截图 ui/_raw/mu${i + 1}.png`);
}
fs.rmSync(tmp, { recursive: true, force: true });

// 调用 Python(PIL) 按非白像素包围盒裁剪出手机（画布外为纯白，手机边框即包围盒）
execFileSync('python', [path.join(__dirname, 'crop_ui.py')], { stdio: 'inherit' });
