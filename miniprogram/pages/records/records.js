const api = require('../../services/api');
const auth = require('../../services/auth');
const { all, confirm, detail, run, toast, mapLimited } = require('../../utils/workspace');

const { dateTime } = require('../../utils/format');

async function membership(id) {
  try {
    const people = await api.account('/team-posts/' + id + '/members');
    if (!people.length) return '团队已解散';
    return people.some(m => m.userId === auth.getUser().id) ? '' : '当前非成员';
  } catch (err) {
    return err.statusCode === 403 || err.code === 'FORBIDDEN' ? '当前非成员' : '成员状态加载失败';
  }
}

const modes = {
  review: ['审核申请', 'applications'], sent: ['已发邀请', 'invitations'],
  outbox: ['我发出的邀请', null],
  mine: ['我发出的申请', '/me/applications'], inbox: ['收到的邀请', '/me/invitations']
};
const labels = { PENDING: '待处理', APPROVED: '已通过', ACCEPTED: '已接受',
  REJECTED: '已拒绝', INVALIDATED: '已失效', WITHDRAWN: '已撤回' };

Page({
  data: { failedTeams: [], contacts: null, tab: 0, tabs: ['全部', '待处理', '已确认', '其他'], items: [] },
  onLoad({ mode, team, focus }) {
    this.mode = modes[mode] ? mode : 'mine';
    this.team = Number(team);
    this.focus = Number(focus);
    this.setData({ mode: this.mode });
    wx.setNavigationBarTitle({ title: modes[this.mode][0] });
  },
  onShow() { this.hidden = false; return run(this, () => this.load()); },
  onHide() { this.setData({ contacts: null }); this.hidden = true; },
  onUnload() { this.hidden = true; },
  onPullDownRefresh() { this.onShow(); },
  retryTeam(e) {
    const id = Number(e.currentTarget.dataset.id);
    return run(this, () => this.load(id));
  },
  async load(retryId) {
    this.setData({ contacts: null });
    const mode = this.mode;
    let records;
    if (mode === 'outbox') {
      // 单帖重试复用其余组，完整刷新则重新获取帖子和邀请。
      const teams = retryId ? this.outboxGroups :
        (await all('/me/posts')).filter(p => p.type === 'TEAM').map(p => ({ id: p.id, title: p.title }));
      this.outboxGroups = await mapLimited(teams, async team => {
        if (retryId && team.id !== retryId) return team;
        const { id, title } = team;
        try {
          const rows = await api.account('/team-posts/' + id + '/invitations');
          return { id, title, rows: rows.map(r => ({ ...r, teamPostId: id, teamPostTitle: title })) };
        } catch (err) {
          return { id, title, failed: true, rows: [] };
        }
      });
      this.setData({ failedTeams: this.outboxGroups.filter(team => team.failed) });
      records = this.outboxGroups.flatMap(team => team.rows);
    } else {
      const route = modes[mode][1];
      const owner = !route.startsWith('/');
      const base = '/team-posts/' + this.team;
      records = owner ? await api.account(base + '/' + route) : await all(route);
    }
    let canReview = false;
    if (mode === 'review') {
      const post = await api.getTeamPost(this.team);
      canReview = post.status === 'RECRUITING' && post.memberCount < post.capacity;
      this.setData({ title: post.title, paused: post.status === 'PAUSED' });
    }
    const ids = [...new Set(records.filter(r => ['APPROVED', 'ACCEPTED'].includes(r.status))
      .map(r => r.teamPostId || this.team))];
    const states = await mapLimited(ids, membership);
    const stateByTeam = new Map(ids.map((id, i) => [id, states[i]]));
    this.rows = records.map(r => {
      const person = r.applicant || r.invitee || r.inviter || {};
      const joined = ['APPROVED', 'ACCEPTED'].includes(r.status);
      const match = r.match || null;
      return { ...r, person,
        teamId: r.teamPostId || this.team, label: labels[r.status],
        group: r.status === 'PENDING' ? 1 : joined ? 2 : 3,
        handle: r.status === 'PENDING' && (mode === 'inbox' || canReview),
        joined, membership: joined ? stateByTeam.get(r.teamPostId || this.team) : '', date: dateTime(r.createdAt),
        match,
        matchText: match
          ? '匹配 ' + match.score + (match.maxScore ? '/' + match.maxScore : '')
          : '',
        matchSourceText: match
          ? match.source === 'SEEK_POST' ? '基于求组帖' : match.source === 'PROFILE' ? '基于个人资料' : ''
          : '',
        matchReason: match ? match.reason : '',
        matchFacts: match ? (match.facts || []) : [] };
    }).sort((a,b) => Number(b.id === this.focus) - Number(a.id === this.focus) || a.group - b.group);
    this.filter(this.data.tab);
  },
  filter(tab) { this.setData({ tab, items: this.rows.filter(r => !tab || tab === r.group), contacts: null }); },
  tab(e) { if (this.rows) this.filter(Number(e.currentTarget.dataset.tab)); },
  open(e) { detail(e.currentTarget.dataset.id); },
  decide(e) {
    const { id, yes } = e.currentTarget.dataset;
    const review = this.mode === 'review';
    const action = yes ? (review ? 'approve' : 'accept') : 'reject';
    return run(this, async () => {
      if (!await confirm(yes ? '确认组队？' : '确认拒绝？', yes ?
        '确认后队友可查看彼此公开的联系方式。双方都隐藏时无法交换号码。' : '对方将收到拒绝通知。')) return;
      try {
        await api.account((review ? '/applications/' : '/invitations/') + id + '/' + action, 'POST');
        getApp().globalData.feedDirty = true;
        toast(yes ? '已确认组队' : '已拒绝');
      } finally { await this.load(); }
    });
  },
  members(e) {
    const { id, row } = e.currentTarget.dataset;
    this.setData({ contacts: null });
    return run(this, async () => {
      let result;
      try {
        result = await api.account('/team-posts/' + id + '/contacts');
      } catch (err) {
        if (err.statusCode === 403 || err.code === 'FORBIDDEN') this.revoke(id, '当前非成员');
        throw err;
      }
      if (this.hidden) return;
      const me = result.members.find(m => m.userId === auth.getUser().id);
      this.setData({ contacts: { row, members: result.members, canLeave: !!me && me.role === 'MEMBER' } });
    });
  },
  revoke(id, label) {
    this.rows.forEach(r => {
      if (r.joined && r.teamId === Number(id)) r.membership = label;
    });
    this.filter(this.data.tab);
  },
  leave(e) {
    const id = e.currentTarget.dataset.id;
    return run(this, async () => {
      if (!await confirm('退出团队？', '退出将释放名额并收回你对团队联系方式的访问权限。')) return;
      await api.account('/team-posts/' + id + '/leave', 'POST');
      this.revoke(id, '已退出');
      getApp().globalData.feedDirty = true;
      toast('已退出团队');
    });
  }
});
