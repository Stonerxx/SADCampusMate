const api = require('../../services/api');
const { run, go, detail, toast, confirm } = require('../../utils/workspace');
const { dateTime } = require('../../utils/format');
const names = { T1:'新申请', T2:'审核结果', T3:'新邀请', T4:'邀请结果', T5:'到期与失效' };

Page({
  data: { canRemove: require('../../config/env').mode === 'mock', items: [], unread: 0, templates: [], expanded: false },
  onShow() { return run(this, () => this.reload()); },
  onPullDownRefresh() { this.onShow(); },
  onReachBottom() {
    if (this.data.hasNext) return run(this, () => this.list(this.page + 1));
  },
  async list(page) {
    const result = await api.account('/messages', 'GET', { page, size: 20 });
    const items = result.items.map(m => ({ ...m, date: dateTime(m.createdAt) }));
    this.page = page;
    this.setData({ items: page === 1 ? items : this.data.items.concat(items), hasNext: result.hasNext });
  },
  async count() {
    const { unread } = await api.account('/messages/unread-count');
    this.setData({ unread });
    if (unread) wx.setTabBarBadge({ index: 1, text: unread > 99 ? '99+' : String(unread) });
    else wx.removeTabBarBadge({ index: 1 });
  },
  async reload() {
    await this.list(1);
    await this.count();
    const settings = await api.account('/notifications/settings');
    this.setData({ templates: settings.map(t => ({ ...t, name: names[t.code] || t.code })) });
  },
  remove(e) {
    const m = this.data.items[e.currentTarget.dataset.i];
    if (!this.data.canRemove || !m || !m.isRead) return;
    return run(this, async () => {
      if (!await confirm('移除已读消息？', '仅从本人的模拟消息列表移除，申请和邀请记录会保留。')) return;
      await api.account('/messages/' + m.id, 'DELETE');
      this.setData({ items: this.data.items.filter(item => item.id !== m.id) });
    });
  },
  readAll() {
    return run(this, async () => {
      await api.account('/messages/read-all', 'POST');
      await this.reload();
    });
  },
  open(e) {
    const i = e.currentTarget.dataset.i;
    const m = this.data.items[i];
    return run(this, async () => {
      if (!m.isRead) {
        await api.account('/messages/' + m.id + '/read', 'POST');
        this.setData({ ['items[' + i + '].isRead']: true });
        await this.count();
      }
      const p = m.payload || {};
      const modes = { APPLICATION_CREATED:'review', INVITATION_CREATED:'inbox',
        APPLICATION_APPROVED:'mine', APPLICATION_REJECTED:'mine', APPLICATION_INVALIDATED:'mine',
        INVITATION_INVALIDATED:'inbox', INVITATION_ACCEPTED:'sent', INVITATION_REJECTED:'sent' };
      if (modes[m.type] && p.teamPostId) {
        go('records', '?mode=' + modes[m.type] + '&team=' + p.teamPostId + '&focus=' + (p.applicationId || p.invitationId));
      } else if (p.teamPostId) detail(p.teamPostId);
      else if (p.seekPostId) detail(p.seekPostId, 'SEEK');
      else wx.showModal({ title: m.title, content: m.content, showCancel: false });
    });
  },
  expand() { this.setData({ expanded: !this.data.expanded }); },
  subscribe(e) {
    const t = this.data.templates[e.currentTarget.dataset.i];
    if (this.data.busy || this.granting) return;
    if (!wx.requestSubscribeMessage) return toast('当前环境不支持微信订阅');
    if (!t.templateId) return toast('尚未配置微信模板，请查看站内消息');
    this.granting = true;
    wx.requestSubscribeMessage({
      tmplIds: [t.templateId],
      success: res => {
        if (res[t.templateId] !== 'accept') return toast('未授权，仍可查看站内消息');
        run(this, async () => {
          await api.account('/notifications/subscribe', 'POST', { templates: [{ code: t.code, count: 1 }] });
          await this.reload();
          toast('已授权一次');
        });
      },
      fail: () => toast('授权未完成，请检查微信订阅设置'),
      complete: () => { this.granting = false; }
    });
  }
});
