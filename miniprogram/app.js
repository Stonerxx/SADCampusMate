const config = require('./config/env');
const auth = require('./services/auth');

App({
  globalData: {
    user: null,
    feedDirty: false,
    buddyRevision: 0,
    resetFeedFilters: false,
    config
  },

  onLaunch() {
    if (config.mode === 'cloud' && config.cloud.envId && wx.cloud) {
      wx.cloud.init({
        env: config.cloud.envId,
        traceUser: true
      });
    }
    this.bootstrap();
  },

  bootstrap() {
    auth
      .ensureLogin()
      .then((user) => {
        this.globalData.user = user;
        console.log('[CampusMate] 已登录', user && user.nickname);
      })
      .catch((err) => {
        console.warn('[CampusMate] 登录失败，仍可浏览公开内容', err);
      });
  }
});
