// 共享 Mock 帖子和用户，重新编译会重置演示数据。
module.exports = function createAccountMock(user, teams, seeks, courses, fmt) {
  const future = days => fmt.maxDateStr(days) + 'T23:59:59';
  const now = () => new Date().toISOString();
  const owner = { ...user };
  const team = { ...teams[0], id: 901, author: owner, title: '数据库系统 · 校园导航项目',
    memberCount: 1, capacity: 3, deadline: future(6), expiresAt: future(15), status: 'RECRUITING' };
  const other = teams[0];
  teams[1].deadline = future(4);
  teams[1].expiresAt = future(7);
  other.deadline = future(5);
  other.expiresAt = future(7);
  seeks[0].expiresAt = future(7);
  teams.push(team);
  seeks.push({ ...seeks[0], id: 902, author: owner, title: '寻找数据库项目团队', expiresAt: future(7) });
  seeks.push({ ...seeks[0], id: 903, author: owner, title: '上期项目 · 求组', status: 'EXPIRED',
    expiresAt: fmt.addDays(fmt.todayStr(), -1) + 'T12:00:00' });
  const applications = [{ id: 701, teamPostId: team.id, applicant: teams[1].author,
    reason: '熟悉接口联调，每周三晚可以参加讨论。', expectedRole: '后端', status: 'PENDING', createdAt: now() }];
  const inbox = [{ id: 702, teamPostId: other.id, teamPostTitle: other.title,
    inviter: other.author, role: '前端', message: '一起完成课程项目吧', status: 'PENDING', createdAt: now() }];
  const messages = [
    { id: 1, type: 'APPLICATION_CREATED', title: '新申请', content: team.title,
      payload: { teamPostId: team.id, applicationId: 701 }, isRead: false, createdAt: now() },
    { id: 2, type: 'INVITATION_CREATED', title: '收到组队邀请', content: other.title,
      payload: { teamPostId: other.id, invitationId: 702 }, isRead: false, createdAt: now() }
  ];
  const contact = { phoneVisible: false, qqVisible: false };
  const buddy = require('./buddy-mock')(user, messages, contact);
  const sent = [], mine = [], history = [];
  const members = new Map();
  const page = items => ({ items, total: items.length, hasNext: false });
  const fail = message => { throw new Error(message); };
  const own = p => p.author.id === user.id;
  function recordApplication(post, data) {
    mine.unshift({ ...data, id: Date.now(), teamPostId: post.id, teamPostTitle: post.title, status:'PENDING', createdAt: now() });
  }
  async function account(path, method, data) {
    const [, resource, raw, action] = path.split('?')[0].split('/');
    const id = Number(raw);
    if (resource === 'buddy-posts') return buddy(method, id, action, data);
    if (resource === 'buddy-exchanges') return buddy.exchange(method, id, action, data);
    if (path === '/me' || path === '/me/skills') {
      Object.assign(user, data);
      user.profileCompleted = !!(user.grade && user.major && user.skills.length);
      teams.concat(seeks).filter(own).forEach(p => { p.author = { ...user }; });
      return { ...user };
    }
    if (path === '/me/contact') {
      if (method === 'PUT') {
        buddy.updateContact(data);
        Object.assign(contact, data);
      }
      return { ...contact };
    }
    if (path === '/me/posts') return page(teams.filter(own).map(p => ({ ...p, type: 'TEAM' }))
      .concat(seeks.filter(own).map(p => ({ ...p, type: 'SEEK' })))
      .map(p => ({ ...p, course: courses.find(c => c.id === (p.courseId || p.targetCourseId)) })));
    if (path === '/me/applications') return page(mine);
    if (path === '/me/invitations') return page(inbox);
    if (path === '/admin/courses/imports' && user.role === 'ADMIN') return page(history);
    if (path === '/messages') return page(messages);
    if (path === '/messages/unread-count') return { unread: messages.filter(m => !m.isRead).length };
    if (resource === 'messages' && method === 'DELETE') {
      const index = messages.findIndex(m => m.id === id && m.isRead);
      if (index < 0) fail('仅可移除本人的已读消息');
      messages.splice(index, 1);
      return;
    }
    if (resource === 'messages') {
      messages.forEach(m => { if (raw === 'read-all' || m.id === id) m.isRead = true; });
      return;
    }
    if (path === '/notifications/settings') return ['T1','T2','T3','T4','T5'].map(code => ({ code, remainingCount: 0 }));
    if (resource === 'applications' || resource === 'invitations') {
      const review = resource === 'applications';
      const row = (review ? applications : inbox).find(r => r.id === id);
      if (!row || row.status !== 'PENDING') fail('记录已处理');
      const post = teams.find(t => t.id === row.teamPostId);
      if (post.status !== 'RECRUITING' || post.memberCount >= post.capacity) fail('暂时无法处理');
      row.status = action === 'reject' ? 'REJECTED' : review ? 'APPROVED' : 'ACCEPTED';
      if (action !== 'reject') {
        members.set(post.id, review ? row.applicant : user);
        post.memberCount++;
        if (post.memberCount === post.capacity) {
          post.status = 'FILLED';
          applications.concat(sent).forEach(r => {
            if (r.teamPostId === post.id && r.status === 'PENDING') r.status = 'INVALIDATED';
          });
        }
      }
      return;
    }
    const isTeam = resource === 'team-posts';
    const p = (isTeam ? teams : seeks).find(t => t.id === id);
    if (!p) fail('找不到记录');
    if (action === 'members') {
      if (!p.memberCount) return [];
      return [p.author, members.get(id)].filter(Boolean).map(u => ({ userId: u.id, nickname: u.nickname }));
    }
    if (action === 'contacts' || action === 'leave') {
      if (!p.memberCount || (!own(p) && !members.has(id))) {
        throw Object.assign(new Error('仅当前队友可查看'), { statusCode: 403, code: 'FORBIDDEN' });
      }
      if (action === 'leave') {
        if (own(p)) fail('发起者不可退出');
        members.delete(id);
        p.memberCount--;
        if (p.status === 'FILLED') p.status = 'RECRUITING';
        return;
      }
      return { members: [p.author, members.get(id)].filter(Boolean).map((u, i) => ({
        userId: u.id, nickname: u.nickname, role: i ? 'MEMBER' : 'INITIATOR',
        phone: u.id === user.id && contact.phoneVisible ? contact.phone : null,
        qq: u.id === user.id && contact.qqVisible ? contact.qq : null
      })) };
    }
    if (!own(p)) fail('仅作者可以操作');
    if (action === 'applications') return applications.filter(a => a.teamPostId === id);
    const candidates = seeks.filter(s => !own(s) && s.targetCourseId === p.courseId && s.acceptInvitation &&
      s.status === 'ACTIVE' && !sent.some(r => r.teamPostId === id && r.seekPostId === s.id));
    if (action === 'invite-candidates') return candidates.map(s => ({ ...s, seekPostId:s.id }));
    if (action === 'invitations') {
      if (method === 'GET') return sent.filter(r => r.teamPostId === id);
      const candidate = candidates.find(s => s.id === data.seekPostId);
      if (!candidate) fail('已邀请或对方不可用');
      sent.unshift({ ...data, id: Date.now(), teamPostId:id, invitee:candidate.author, status:'PENDING', createdAt:now() });
      return;
    }
    if (method === 'PATCH') return Object.assign(p, data);
    const active = isTeam ? 'RECRUITING' : 'ACTIVE';
    const states = { pause:'PAUSED', resume:active, close:'CLOSED', end:'CLOSED', reopen:active, republish:active };
    if (!states[action]) fail('不支持该操作');
    if (action === 'republish') {
      p.expiresAt = future(isTeam ? data.validityDays : Number(path.split('=')[1]));
      if (isTeam) p.deadline = data.deadline;
    }
    if (action === 'end') { members.delete(id); p.memberCount = 0; }
    if (action === 'end' || action === 'close') {
      applications.concat(sent).forEach(r => {
        if (r.teamPostId === id && r.status === 'PENDING') r.status = 'INVALIDATED';
      });
    }
    p.status = states[action];
  }
  async function importCourses(file) {
    if (user.role !== 'ADMIN') fail('仅管理员可导入');
    const result = { id: Date.now(), fileName: file.name, createdAt: now(), insertedRows: 2,
      skippedRows: 2, errorRows: 1, errors: [{ row: 5, message: '示例：缺少课程名称' }] };
    history.unshift(result);
    return result;
  }
  function hasRelationship(id) {
    return members.has(id) || inbox.some(r => r.teamPostId === id && r.status === 'PENDING');
  }
  return { account, recordApplication, importCourses, hasRelationship };
};
