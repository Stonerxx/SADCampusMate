const auth = require('../../services/auth');
const api = require('../../services/api');
const { run, go } = require('../../utils/workspace');

Page({
  data: { demo: require('../../config/env').mode === 'mock', user: null, entries: [
    ['我的帖子', 'my-posts'], ['收到的入队申请', 'received'], ['我发出的申请', 'records?mode=mine'],
    ['收到的邀请', 'records?mode=inbox'], ['资料与隐私', 'profile']
  ] },
  onShow() {
    return run(this, async () => {
      const user = await api.getMe();
      auth.setUser(user);
      getApp().globalData.user = user;
      this.setData({ user, initial: (user.nickname || '我').slice(0, 1) });
    });
  },
  open(e) {
    const [page, query] = e.currentTarget.dataset.path.split('?');
    go(page, query ? '?' + query : '');
  },
  demoRole() {
    if (!this.data.demo || this.data.busy) return;
    const mock = require('../../services/mock');
    mock.currentUser.role = mock.currentUser.role === 'ADMIN' ? 'STUDENT' : 'ADMIN';
    return this.onShow();
  },
  async logout() {
    await auth.logout();
    getApp().globalData.user = null;
    wx.removeTabBarBadge({ index: 1 });
    this.setData({ user: null });
  }
});
