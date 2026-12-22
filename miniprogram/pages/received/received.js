const api = require('../../services/api');
const { all, go, mapLimited, run } = require('../../utils/workspace');

Page({
  data: { groups: [] },
  onShow() {
    return run(this, async () => {
      const posts = (await all('/me/posts')).filter(p => p.type === 'TEAM');
      const groups = await mapLimited(posts, async p => {
        const group = { id: p.id, title: p.title };
        try {
          const rows = await api.account('/team-posts/' + p.id + '/applications');
          return { ...group, count: rows.length, pending: rows.filter(r => r.status === 'PENDING').length };
        } catch (err) {
          return { ...group, failed: true };
        }
      });
      groups.sort((a, b) => (b.pending || 0) - (a.pending || 0));
      this.setData({ groups });
    });
  },
  onPullDownRefresh() { this.onShow(); },
  open(e) {
    const { id, failed } = e.currentTarget.dataset;
    if (!failed) go('records', '?mode=review&team=' + id);
  }
});
