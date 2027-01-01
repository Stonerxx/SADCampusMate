const api = require('../../services/api');
const auth = require('../../services/auth');
const { categories, decorate } = require('../../utils/buddy');

Page({
  data: {
    mine: false, status: 'OPEN', category: '', keyword: '', categories: [{ code: '', label: '全部' }, ...categories],
    items: [], busy: false, hasNext: false, error: ''
  },
  onLoad(options) {
    this.setData({ mine: options.mine === '1' });
  },
  onShow() {
    // 未点搜索的草稿不对应当前结果，返回列表时恢复实际生效的关键词。
    if (this.data.keyword !== (this.query || '')) this.setData({ keyword: this.query || '' });
    // 浏览详情后保留已加载的页和滚动位置，发帖或关帖后才重新查询。
    // 广场与“我发布的”可能同时在页面栈中，各自跟踪刷新进度。
    const revision = getApp().globalData.buddyRevision;
    if (this.nextPage && this.revision === revision) return;
    this.revision = revision;
    return this.load();
  },
  onPullDownRefresh() { return this.load(); },
  onReachBottom() {
    if (!this.data.busy && this.data.hasNext && !this.data.error) return this.load(true);
  },
  input(e) {
    const keyword = e.detail.value;
    this.setData({ keyword });
    if (this.query && !keyword.trim()) return this.search();
  },
  search() {
    this.query = this.data.keyword.trim();
    return this.load();
  },
  clearKeyword() {
    this.setData({ keyword: '' });
    return this.search();
  },
  clear() {
    this.setData({ keyword: '', category: '' });
    return this.search();
  },
  filter(e) {
    const { key, value } = e.currentTarget.dataset;
    if (this.data[key] === value) return;
    this.setData({ [key]: value });
    return this.search();
  },
  toggleMine() {
    this.setData({ mine: !this.data.mine, status: 'OPEN' });
    return this.clear();
  },
  retry() { return this.load(this.data.hasNext); },
  async load(more = false) {
    const version = (this.version || 0) + 1;
    this.version = version;
    if (!more) this.nextPage = null;
    const { mine, status, category, items } = this.data;
    const filter = { status, category, q: this.query, size: mine ? 50 : 20 };
    this.setData({ busy: true, error: '', ...(!more ? { items: [], hasNext: false } : {}) });
    try {
      if (mine) await auth.ensureLogin();
      if (version !== this.version) return;
      const rows = more ? items.slice() : [];
      const ids = new Set(rows.map(r => r.id));
      let page = more ? this.nextPage : 1;
      let hasNext = false;
      // 暂无按作者查询的接口。连续空页最多自动查三页，其余由用户继续加载。
      for (let i = 0; i < 3; i++) {
        const result = await api.account('/buddy-posts', 'GET', { ...filter, page });
        if (version !== this.version) return;
        const matches = result.items.filter(r => (!mine || r.isAuthor) && !ids.has(r.id));
        rows.push(...matches.map(decorate));
        hasNext = result.hasNext;
        page++;
        if (!mine || matches.length || !hasNext) break;
      }
      this.nextPage = page;
      this.setData({ items: rows, hasNext });
    } catch (err) {
      if (version === this.version) this.setData({ error: err.message || '暂时无法加载，请重试' });
    } finally {
      if (version === this.version) {
        this.setData({ busy: false });
        wx.stopPullDownRefresh();
      }
    }
  }
});
