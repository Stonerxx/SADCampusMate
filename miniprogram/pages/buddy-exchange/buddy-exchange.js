const api = require('../../services/api');
const { confirm, run, toast } = require('../../utils/workspace');
const { consent, states, labels } = require('../../utils/buddy-exchange');
const { dateTime } = require('../../utils/format');

Page({
  data: { items: [], hasNext: false },
  onLoad({ id, postId }) {
    this.filters = { ...(id ? { id } : {}), ...(postId ? { postId } : {}) };
    this.setData({ filtered: !!(id || postId) });
  },
  onShow() { return run(this, () => this.load()); },
  onPullDownRefresh() { return this.onShow(); },
  onReachBottom() {
    if (this.data.hasNext) return run(this, () => this.load(this.nextPage));
  },
  async load(page = 1) {
    const result = await api.account('/buddy-exchanges', 'GET', { ...this.filters, page, size: 20 });
    const items = result.items.map(row => ({
      ...row, date: dateTime(row.createdAt), label: labels[row.channel],
      state: row.status === 'PENDING' && !row.incoming ? '等待对方确认' : states[row.status]
    }));
    this.nextPage = page + 1;
    this.setData({ items: page === 1 ? items : this.data.items.concat(items), hasNext: result.hasNext });
  },
  showAll() {
    this.filters = {};
    this.setData({ filtered: false });
    return this.onShow();
  },
  act(e) {
    const { i, action } = e.currentTarget.dataset;
    const row = this.data.items[i];
    const path = '/buddy-exchanges/' + row.id + '/';
    return run(this, async () => {
      const pending = row.status === 'PENDING';
      if (action === 'accept') {
        if (!await consent(row.nickname, row.channel)) return;
      } else if (action === 'reject') {
        if (!await confirm('拒绝交换？', '双方都不会看到对方的号码。')) return;
      } else if (action === 'revoke') {
        if (!await confirm(pending ? '撤回申请？' : '停止共享？', pending ?
          '对方将无法同意本次申请。' : '双方将无法再通过本次交换查看号码。已复制的号码无法收回。')) return;
      }
      try {
        if (action === 'contact') {
          // 每次查看与复制都重新鉴权，不将号码写进页面数据或本地缓存。
          const field = row.channel.toLowerCase();
          const peer = await api.account(path + 'contact');
          if (!peer[field]) throw new Error('对方未提供该号码');
          const copy = await new Promise(resolve => wx.showModal({
            title: row.nickname + '的' + row.label, content: peer[field], confirmText: '复制', cancelText: '关闭',
            success: res => resolve(res.confirm), fail: () => resolve(false)
          }));
          if (copy) {
            const current = await api.account(path + 'contact');
            if (current[field] !== peer[field]) throw new Error('联系方式已变化');
            wx.setClipboardData({ data: current[field] });
          }
          return;
        }
        await api.account(path + action, 'POST', action === 'accept' ? { channel: row.channel } : {});
      } catch (err) {
        await this.load();
        throw err;
      }
      await this.load();
      toast(action === 'accept' ? '双方已同意交换' : action === 'reject' ? '已拒绝' : pending ? '已撤回' : '已停止共享');
    });
  }
});
