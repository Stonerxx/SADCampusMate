const api = require('../../services/api');
const { run } = require('../../utils/workspace');

Page({
  data: { members: [] },
  onLoad({ team }) { this.team = Number(team); },
  onHide() { this.visible = false; this.setData({ members: [] }); },
  onUnload() { this.visible = false; },
  onShow() {
    this.visible = true;
    this.setData({ members: [] });
    return run(this, async () => {
      const result = await api.account('/team-posts/' + this.team + '/contacts');
      if (this.visible) this.setData({ members: result.members });
    });
  },
  onPullDownRefresh() { this.onShow(); }
});
