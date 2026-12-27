const auth = require('../../services/auth');
const api = require('../../services/api');
const { run, go } = require('../../utils/workspace');

Page({
  data: { user: null },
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
  async logout() {
    await auth.logout();
    getApp().globalData.user = null;
    wx.removeTabBarBadge({ index: 1 });
    this.setData({ user: null });
  }
});
