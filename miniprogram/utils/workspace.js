const auth = require('../services/auth');
const api = require('../services/api');

function toast(title) {
  wx.showToast({ title, icon: 'none', duration: 2200 });
}

function go(page, query = '') {
  wx.navigateTo({ url: '/pages/' + page + '/' + page + query });
}

function confirm(title, content) {
  return new Promise(resolve => wx.showModal({
    title, content, success: res => resolve(res.confirm), fail: () => resolve(false)
  }));
}

async function run(page, work) {
  if (page.data.busy) return;
  page.setData({ busy: true, error: '' });
  try {
    await auth.ensureLogin();
    await work();
  } catch (err) {
    const message = ({ FORBIDDEN:'没有操作权限', TOKEN_EXPIRED:'登录已过期，请重新登录',
      RATE_LIMITED:'操作频繁，请稍后再试' })[err.code] || err.message || '网络异常，请重试';
    page.setData({ error: message });
    toast(message);
  } finally {
    page.setData({ busy: false });
    wx.stopPullDownRefresh();
  }
}

// 统一收集跨页数据，避免状态筛选遗漏后续页。
async function all(path) {
  const list = [];
  for (let page = 1; ; page++) {
    const result = await api.account(path, 'GET', { page, size: 50 });
    if (Array.isArray(result)) return result;
    list.push(...result.items);
    if (!result.hasNext || !result.items.length) return list;
  }
}

function detail(id, type = 'TEAM') {
  go('post-detail', '?id=' + id + '&type=' + type);
}

module.exports = { toast, go, confirm, run, all, detail };

// 避免大量招募帖同时请求。单个失败由调用方显示可重试状态。
async function mapLimited(values, load, limit = 3) {
  let next = 0;
  const result = [];
  async function worker() {
    while (next < values.length) {
      const i = next++;
      result[i] = await load(values[i]);
    }
  }
  await Promise.all(Array.from({ length: Math.min(limit, values.length) }, worker));
  return result;
}
module.exports.mapLimited = mapLimited;
