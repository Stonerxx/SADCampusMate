const api = require('../../services/api');
const fmt = require('../../utils/format');
const subscribe = require('../../utils/subscribe');
const { all, run, toast, go } = require('../../utils/workspace');

Page({
  data: { choices: [], role: '', message: '' },
  onLoad(options) {
    this.options = options;
    return run(this, async () => {
      const choices = [];
      const seekId = Number(options.seek);
      const seek = seekId ? await api.getSeekPost(seekId) : null;
      const teams = options.team ? [await api.getTeamPost(Number(options.team))] : await all('/me/posts');
      for (const t of teams) {
        if (t.type !== 'TEAM' || t.status !== 'RECRUITING' || t.memberCount >= t.capacity ||
            fmt.parseDate(t.deadline) <= new Date() || (seek && t.courseId !== seek.targetCourseId)) continue;
        const candidates = await api.account('/team-posts/' + t.id + '/invite-candidates');
        for (const c of candidates) {
          if (seek && c.seekPostId !== seekId) continue;
          choices.push({ team: t.id, seek: c.seekPostId, role: c.expectedRole,
            name: t.title + ' → ' + c.author.nickname, title: c.title, match: c.match });
        }
      }
      this.setData({ choices });
      if (choices.length) this.select(0);
      this.notifyTemplates = await subscribe.loadTemplates();
    });
  },
  select(index) {
    const choice = this.data.choices[index];
    this.setData({ index, choice, role: choice.role || '', message: '' });
  },
  pick(e) { this.select(Number(e.detail.value)); },
  edit(e) { this.setData({ [e.currentTarget.dataset.key]: e.detail.value }); },
  send() {
    const { choice, role, message, sent } = this.data;
    if (!choice || sent || this.data.busy || this.sending) return;
    if (!role.trim()) return toast('请填写邀请角色');
    this.sending = true;
    return new Promise((resolve) => {
      subscribe.requestIfNeeded(this.notifyTemplates, 'T4', () => {
        this.sending = false;
        Promise.resolve(this.sendInvitation({ choice, role, message })).then(resolve, resolve);
      });
    });
  },
  sendInvitation({ choice, role, message }) {
    return run(this, async () => {
      await api.account('/team-posts/' + choice.team + '/invitations', 'POST',
        { seekPostId: choice.seek, role: role.trim(), message: message.trim() });
      this.setData({ sent: true });
      toast('邀请已发送');
    });
  },
  sentList() { go('records', '?mode=sent&team=' + this.data.choice.team); },
  retry() { this.onLoad(this.options); }
});
