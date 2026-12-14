const auth = require('../../services/auth');
const fmt = require('../../utils/format');

Page({
  data: {
    user: null,
    userInitial: '孙',
    loading: true
  },

  onShow() {
    this.loadUser();
  },

  loadUser() {
    auth
      .ensureLogin()
      .then((user) => {
        this.setData({
          user: user,
          userInitial: fmt.avatarText(user && user.nickname),
          loading: false
        });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({
          title: (err && err.message) || '登录失败',
          icon: 'none'
        });
      });
  },

  onRefresh() {
    this.setData({ loading: true });
    auth.ensureLogin(true).then(
      (user) => {
        this.setData({
          user: user,
          userInitial: fmt.avatarText(user && user.nickname),
          loading: false
        });
        wx.showToast({ title: '已刷新', icon: 'success' });
      },
      (err) => {
        this.setData({ loading: false });
        wx.showToast({
          title: (err && err.message) || '登录失败',
          icon: 'none'
        });
      }
    );
  },

  onLogout() {
    auth.logout().then(() => {
      this.setData({ user: null, userInitial: '?' });
      wx.showToast({ title: '已退出', icon: 'none' });
    });
  }
});
