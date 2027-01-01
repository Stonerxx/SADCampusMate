const api = require('../../services/api');
const auth = require('../../services/auth');
const { run, toast, confirm } = require('../../utils/workspace');
const { decorate, hasContact } = require('../../utils/buddy');
const config = require('../../config/env');
const { consent, states } = require('../../utils/buddy-exchange');

function sentKey(user, postId) {
  return user && user.id ? ['buddySent', config.mode, user.id, postId].join(':') : '';
}

function wasSent(key) {
  try { return !!key && wx.getStorageSync(key) === true; }
  catch (err) { return false; }
}

Page({
  data: { post: null, message: '', sent: false, loading: true, loadError: '' },
  onLoad(options) {
    this.path = '/buddy-posts/' + options.id;
    this.setData({ published: options.published === '1' });
  },
  onShow() { return this.load(); },
  onPullDownRefresh() { return this.load(); },
  async load() {
    if (this.data.busy || this.fetching) return wx.stopPullDownRefresh();
    this.fetching = true;
    this.setData({ loading: true, loadError: '' });
    try {
      // 直接从分享路径进入时，等登录完成再判断作者；登录失败仍可浏览。
      const user = await auth.ensureLogin().catch(() => null);
      const post = await api.account(this.path);
      const records = user ? await api.account('/buddy-exchanges', 'GET', { postId: post.id, size: 1 })
        .catch(() => null) : null;
      const latest = records && records.items[0];
      const active = !post.isAuthor && latest && ['PENDING', 'ACCEPTED'].includes(latest.status);
      const key = sentKey(user, post.id);
      const changed = key !== this.viewerKey;
      this.viewerKey = key;
      this.setData({
        post: decorate(post),
        hasRecords: !!latest,
        exchangeState: active ? states[latest.status] : '',
        exchangeUnavailable: !!user && !records,
        ...(active || changed || !records ? { requestExchange: false } : {}),
        sent: !post.isAuthor && (changed ? wasSent(key) : this.data.sent),
        ...(changed ? { message: '', writingAgain: false } : {})
      });
    } catch (err) {
      this.setData({ loadError: err.message || '无法加载搭子帖' });
    } finally {
      this.fetching = false;
      this.setData({ loading: false });
      wx.stopPullDownRefresh();
    }
  },
  edit(e) { this.setData({ message: e.detail.value }); },
  writeAgain() { this.setData({ writingAgain: true }); },
  cancelAgain() { this.setData({ writingAgain: false, message: '', requestExchange: false }); },
  toggleExchange(e) { this.setData({ requestExchange: e.detail.value }); },
  async send() {
    const { post, message, sent, writingAgain, loading, busy } = this.data;
    if ((sent && !writingAgain) || loading || busy || !post || post.isAuthor || post.status !== 'OPEN') return;
    if (!message.trim()) return toast('请先填写留言');
    if (message.length > 200) return toast('留言不能超过 200 字');
    if (hasContact(message)) return toast('请移除留言中的联系方式');
    let stale = false;
    await run(this, async () => {
      try {
        const key = sentKey(auth.getUser(), post.id);
        const payload = { message: message.trim() };
        if (this.data.requestExchange) {
          payload.channel = await consent(post.nickname);
          if (!payload.channel) return;
        }
        await api.account(this.path + '/contact', 'POST', payload);
        this.viewerKey = key;
        this.setData({ sent: true, writingAgain: false, message: '', requestExchange: false,
          ...(payload.channel ? { hasRecords: true, exchangeState: '待处理' } : {}) });
        // 缓存失败不能把已经成功的请求显示为失败，也不存储留言正文。
        try { if (key) wx.setStorageSync(key, true); }
        catch (err) { toast('留言已发送，本机未能保存提示'); }
      } catch (err) {
        stale = ['INVALID_STATE_TRANSITION', 'FORBIDDEN', 'NOT_FOUND', 'CONFLICT'].includes(err.code);
        throw err;
      }
    });
    if (stale) {
      getApp().globalData.buddyRevision++;
      await this.load();
    }
  },
  close() {
    const { post, loading } = this.data;
    if (loading || !post || !post.isAuthor || post.status !== 'OPEN') return;
    return run(this, async () => {
      if (!await confirm('关闭搭子帖？', '关闭后无法重开或留言，待处理申请将失效。已同意的交换仍可在搭子联系方式中管理。')) return;
      const closed = await api.account(this.path + '/close', 'POST');
      getApp().globalData.buddyRevision++;
      this.setData({ post: decorate(closed) });
      toast('搭子帖已关闭');
    });
  }
});
