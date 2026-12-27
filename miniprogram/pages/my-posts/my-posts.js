const api = require('../../services/api');
const fmt = require('../../utils/format');
const { all, confirm, detail, go, run, toast } = require('../../utils/workspace');

function decorate(p) {
  const team = p.type === 'TEAM';
  const active = ['ACTIVE', 'RECRUITING', 'PAUSED'].includes(p.status);
  const ended = team && !p.memberCount;
  const actions = [];
  if (active) {
    actions.push(p.status === 'PAUSED' ? ['resume', '恢复'] : ['pause', '暂停']);
    actions.push(['close', team ? '关闭招募' : '关闭求组']);
    if (team && p.status === 'RECRUITING' && fmt.parseDate(p.deadline) > new Date()) actions.push(['invite', '邀请同学']);
  }
  if (!ended && p.status === 'CLOSED' && fmt.parseDate(p.expiresAt) > new Date()) actions.push(['reopen', '重新打开']);
  if (!ended && p.status === 'EXPIRED') actions.push(['republish', '重新发布']);
  const tomorrow = fmt.maxDateStr(1);
  const nextDay = fmt.addDays(p.expiresAt.slice(0, 10), 1);
  const start = team && nextDay > tomorrow ? nextDay : tomorrow;
  return { ...p, team, active, ended, start, actions: actions.map(([code, text]) => ({ code, text })), key: p.type + p.id, date: fmt.dateText(p.expiresAt),
    label: ended ? '已解散' : p.status === 'RECRUITING' && fmt.parseDate(p.deadline) <= new Date() ? '已截止' : fmt.statusText(p.status) };
}

Page({
  data: { tabs: ['全部', '进行中', '已结束'], tab: 0, posts: [], expanded: '' },
  onLoad(options) {
    const type = options && options.type;
    this.typeFilter = ['TEAM', 'SEEK'].includes(type) ? type : '';
    if (this.typeFilter) {
      wx.setNavigationBarTitle({ title: this.typeFilter === 'TEAM' ? '我的招募帖' : '我的求组帖' });
    }
  },
  onShow() { return run(this, () => this.load()); },
  onPullDownRefresh() { this.onShow(); },
  async load() {
    this.posts = (await all('/me/posts'))
      .filter(p => !this.typeFilter || p.type === this.typeFilter)
      .map(decorate);
    this.filter(this.data.tab);
  },
  filter(tab) {
    const posts = this.posts.filter(p => !tab || p.active === (tab === 1));
    const expanded = this.data.expanded;
    this.setData({ tab, posts, expanded: posts.some(p => p.key === expanded) ? expanded : '' });
  },
  tab(e) { if (this.posts) this.filter(Number(e.currentTarget.dataset.tab)); },
  show(e) {
    const p = this.data.posts[e.currentTarget.dataset.i];
    detail(p.id, p.type);
  },
  act(e) {
    const { i, action } = e.currentTarget.dataset;
    const p = this.data.posts[i];
    if (action === 'more') return this.setData({ expanded: this.data.expanded === p.key ? '' : p.key });
    if (action === 'members' && !p.ended) return go('team', '?team=' + p.id);
    if (action === 'invite') return go('invite', '?team=' + p.id);
    if (['review', 'sent'].includes(action)) return go('records', '?mode=' + action + '&team=' + p.id);
    return run(this, async () => {
      let path = (p.team ? '/team-posts/' : '/seek-posts/') + p.id;
      let method = 'POST';
      let data;
      if (action === 'extend') {
        method = 'PATCH';
        data = { expiresAt: e.detail.value + 'T23:59:59' };
        if (p.team && data.expiresAt <= p.expiresAt.slice(0, 19)) return toast('请选择更晚的日期');
      } else {
        path += '/' + action;
        if (action === 'republish') {
          const days = await new Promise(resolve => wx.showActionSheet({
            itemList: [7, 15, 30].map(n => n + ' 天' + (p.team ? '（前一天截止）' : '')),
            success: r => resolve([7, 15, 30][r.tapIndex]), fail: () => resolve(0)
          }));
          if (!days) return;
          if (p.team) data = { validityDays: days, deadline: fmt.maxDateStr(days - 1) + 'T23:59:59' };
          else path += '?validityDays=' + days;
        }
        if (action === 'end' && !await confirm('确认解散团队？', '所有成员将退出并失去联系方式查看权限。此操作无法撤销。')) return;
        if (action === 'close' && !await confirm('确认关闭？', p.team ? '保留现有团队，待处理申请和邀请将失效。' : '关闭后不再接收新邀请。')) return;
      }
      await api.account(path, method, data);
      getApp().globalData.feedDirty = true;
      await this.load();
      toast('帖子已更新');
    });
  }
});
