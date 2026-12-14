Page({
  data: {
    items: []
  },

  onShow() {
    // 前端 B 接入消息接口后替换这里
  },

  onRefresh() {
    wx.showToast({ title: '消息接口由前端 B 接入', icon: 'none' });
  }
});
