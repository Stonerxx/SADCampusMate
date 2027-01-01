const api = require('../../services/api');
const { run, go, detail, confirm } = require('../../utils/workspace');
const { dateTime } = require('../../utils/format');

const PAGE_SIZE = 20;

Page({
  data: { canRemove: true, items: [], unread: 0 },
  onShow() { return run(this, () => this.reload()); },
  onPullDownRefresh() { this.onShow(); },
  onReachBottom() {
    if (this.data.hasNext) return run(this, () => this.loadMore());
  },
  loadMore() {
    // 删除后末页可能不满，补齐失败时再次加载仍从这个缺口开始。
    return this.list(Math.floor(this.data.items.length / PAGE_SIZE) + 1);
  },
  async list(page) {
    const result = await api.account('/messages', 'GET', { page, size: PAGE_SIZE });
    const items = result.items.map(m => ({ ...m, date: dateTime(m.createdAt) }));
    const prefix = this.data.items.slice(0, (page - 1) * PAGE_SIZE);
    this.setData({ items: prefix.concat(items), hasNext: result.hasNext });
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
  },
  remove(e) {
    const m = this.data.items[e.currentTarget.dataset.i];
    if (!this.data.canRemove || !m || !m.isRead) return;
    return run(this, async () => {
      if (!await confirm('移除已读消息？', m.type === 'BUDDY_CONTACT' ?
        '移除后将无法再查看这条留言，原帖会保留。' : '仅移除本人的这条消息副本，申请和邀请记录会保留。')) return;
      await api.account('/messages/' + m.id, 'DELETE');
      this.setData({ items: this.data.items.filter(item => item.id !== m.id) });
      // 后续消息整体前移一位，只重取最后一个已加载页，保留前面的浏览位置。
      if (this.data.hasNext) await this.loadMore();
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
      if (m.type === 'BUDDY_EXCHANGE' && p.exchangeId) {
        go('buddy-exchange', '?id=' + p.exchangeId);
      } else if (m.type === 'BUDDY_CONTACT' && p.buddyPostId) {
        go('buddy-detail', '?id=' + p.buddyPostId);
      } else if (modes[m.type] && p.teamPostId) {
        go('records', '?mode=' + modes[m.type] + '&team=' + p.teamPostId + '&focus=' + (p.applicationId || p.invitationId));
      } else if (p.teamPostId) detail(p.teamPostId);
      else if (p.seekPostId) detail(p.seekPostId, 'SEEK');
      else wx.showModal({ title: m.title, content: m.content, showCancel: false });
    });
  }
});
