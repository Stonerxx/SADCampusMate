// Run with Node. No network, credentials or persistent storage.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../../miniprogram');
const api = require(root + '/services/api');
const config = require(root + '/config/env');
const auth = require(root + '/services/auth');
const store = new Map();
const app = { globalData: { buddyRevision: 0 } };
let definition, route, lastToast;
global.getApp = () => app;
global.Page = value => { definition = value; };
global.wx = {
  getStorageSync: k => store.get(k), setStorageSync: (k, v) => store.set(k, v),
  removeStorageSync: k => store.delete(k), showToast: o => { lastToast = o.title; },
  redirectTo: o => { route = o.url; },
  navigateTo: o => { route = o.url; }, showModal: o => o.success({ confirm: true }),
  showActionSheet: o => o.success({ tapIndex: 0 }),
  setTabBarBadge() {}, removeTabBarBadge() {}, stopPullDownRefresh() {}, setNavigationBarTitle() {}
};
function page(name) {
  const source = root + '/pages/' + name + '/' + name;
  delete require.cache[require.resolve(source)];
  require(source);
  const p = { ...definition, data: structuredClone(definition.data), setData(values) {
    for (const [key,value] of Object.entries(values)) {
      const keys = key.replace(/\[(\d+)\]/g, '.$1').split('.');
      const last = keys.pop();
      keys.reduce((o,k) => o[k], this.data)[last] = value;
    }
  } };
  const markup = fs.readFileSync(source + '.wxml', 'utf8');
  for (const [, handler] of markup.matchAll(/(?:bind|catch)\w+="(\w+)"/g)) {
    assert.equal(typeof p[handler], 'function', name + ':' + handler);
  }
  return p;
}
const event = dataset => ({ currentTarget: { dataset } });
async function messagePaging() {
  const original = api.account;
  const rows = Array.from({ length: 47 }, (_, i) => ({ id: i + 1, isRead: true, createdAt: '2026-12-27' }));
  let offline = false;
  api.account = async (url, method, query) => {
    if (url === '/messages/unread-count') return { unread: 0 };
    if (method === 'DELETE') {
      const i = rows.findIndex(r => url === '/messages/' + r.id);
      assert.ok(i >= 0);
      rows.splice(i, 1);
      return;
    }
    if (offline) throw new Error('加载失败');
    const end = query.page * query.size;
    return { items: rows.slice(end - query.size, end), hasNext: rows.length > end };
  };
  try {
    const m = page('messages');
    const verify = n => assert.deepEqual(m.data.items.map(r => r.id), rows.slice(0, n).map(r => r.id));
    await m.onShow();
    await m.remove(event({ i: 0 }));
    verify(20);
    await m.onReachBottom();
    verify(40);
    offline = true;
    await m.remove(event({ i: 4 }));
    assert.equal(m.data.error, '加载失败');
    verify(39);
    offline = false;
    await m.onReachBottom();
    verify(40);
    await m.remove(event({ i: 39 }));
    verify(40);
    await m.onReachBottom();
    verify(44);
    assert.equal(m.data.hasNext, false);
    await m.remove(event({ i: 43 }));
    verify(43);
  } finally { api.account = original; }
}

async function outboxRetry() {
  const original = api.account;
  const failed = new Set([2]);
  const calls = [];
  api.account = async url => {
    if (url === '/me/posts') return [1, 2].map(id => ({ id, type: 'TEAM', title: '团队' + id }));
    const id = Number(url.split('/')[2]);
    calls.push(id);
    if (failed.has(id)) throw new Error('模拟断网');
    return [{ id, status: 'PENDING', createdAt: '2026-12-27' }];
  };
  try {
    const p = page('records');
    p.onLoad({ mode: 'outbox' });
    await p.onShow();
    assert.deepEqual(p.data.items.map(r => r.teamId), [1]);
    assert.equal(p.data.failedTeams[0].title, '团队2');
    p.tab(event({ tab: 1 }));
    failed.clear();
    await p.retryTeam(event({ id: 2 }));
    assert.deepEqual(calls, [1, 2, 2]);
    assert.equal(p.data.tab, 1);
    assert.deepEqual(p.data.items.map(r => r.teamId), [1, 2]);
    assert.equal(p.data.failedTeams.length, 0);
    failed.add(1);
    failed.add(2);
    await p.onShow();
    assert.equal(p.data.failedTeams.length, 2);
    assert.equal(p.data.items.length, 0);
    failed.delete(1);
    await p.retryTeam(event({ id: 1 }));
    assert.deepEqual(p.data.failedTeams.map(r => r.id), [2]);
    assert.deepEqual(p.data.items.map(r => r.teamId), [1]);
  } finally { api.account = original; }
}

async function applicationSubscription() {
  const previousMode = config.mode;
  const original = api.subscribeNotifications;
  const request = wx.requestSubscribeMessage;
  try {
    config.mode = 'local';
    for (const outcome of ['accept', 'reject', 'fail', 'throw', 'unsupported', 'cancel']) {
      const p = page('post-detail');
      p.setData({ post: { canApply: true }, notifyTemplateId: 'result', notifyRemaining: 0 });
      let opened = 0, requested = 0;
      const reports = [];
      const open = p.openApply.bind(p);
      p.openApply = () => { opened++; open(); };
      api.subscribeNotifications = async payload => { reports.push(payload); };
      wx.requestSubscribeMessage = options => {
        requested++;
        if (outcome === 'throw') throw new Error('subscription unavailable');
        queueMicrotask(() => {
          if (outcome === 'fail') options.fail({});
          else options.success({ result: outcome });
          options.complete();
        });
      };
      if (outcome === 'unsupported') delete wx.requestSubscribeMessage;
      p.onApplyTap();
      assert.equal(p.data.showSubscribe, true);
      if (outcome === 'cancel') p.onSubscribeCancel();
      else p.onSubscribeAllow();
      await Promise.resolve();
      assert.equal(requested, ['cancel', 'unsupported'].includes(outcome) ? 0 : 1, outcome);
      assert.equal(opened, 1, outcome);
      assert.equal(p.data.showApply, true);
      assert.equal(p.data.showSubscribe, false);
      assert.deepEqual(reports, outcome === 'accept' ? [[{ code: 'T2', count: 1 }]] : []);
    }
  } finally {
    config.mode = previousMode;
    api.subscribeNotifications = original;
    if (request === undefined) delete wx.requestSubscribeMessage;
    else wx.requestSubscribeMessage = request;
  }
}

async function buddyFlow() {
  const { hasContact } = require(root + '/utils/buddy');
  for (const example of ['QQ号码：12345678', '微信 ID：demo_123', '加我微信，demo_123',
    '我的Q Q：12345678', 'ＱＱ号：１２３ ４５６', '微 信 号：test_123',
    'Ｖ Ｘ：abc-123', 'wx: school_team', '１３８－００００ ０００１', '联系 1 38·0000·0001']) {
    assert.ok(hasContact(example));
  }
  assert.equal(hasContact('1 月 18 日 19:30，图书馆 3-102 室，最多 12 人，讨论微信小程序'), false);
  assert.equal(hasContact('周末一起调试微信 WebView 页面吗？'), false);
  const list = page('buddy');
  list.onLoad({});
  await list.onShow();
  assert.ok(list.data.items.some(p => !p.isAuthor));
  const total = list.data.items.length;
  list.input({ detail: { value: '图书馆' } });
  await list.search();
  assert.equal(list.data.items.length, 1);
  list.input({ detail: { value: '南门' } });
  await list.onShow();
  assert.equal(list.data.keyword, '图书馆');
  await list.input({ detail: { value: '' } });
  assert.equal(list.data.items.length, total);
  await list.filter(event({ key: 'category', value: 'STUDY' }));
  list.input({ detail: { value: '没有匹配' } });
  await list.search();
  assert.equal(list.data.items.length, 0);
  await list.clearKeyword();
  assert.equal(list.data.category, 'STUDY');
  assert.deepEqual(list.data.items.map(p => p.id), [301]);
  await list.clear();
  assert.equal(list.data.items.length, total);
  list.input({ detail: { value: '图书馆' } });
  await list.filter(event({ key: 'category', value: 'STUDY' }));
  assert.deepEqual(list.data.items.map(p => p.id), [301]);
  const detail = page('buddy-detail');
  detail.onLoad({ id: 301 });
  await detail.onShow();
  detail.edit({ detail: { value: 'QQ：1234567' } });
  await detail.send();
  assert.equal(detail.data.sent, false);
  assert.match(lastToast, /联系方式/);
  detail.edit({ detail: { value: '我在三楼等你' } });
  await detail.send();
  assert.equal(detail.data.sent, true);
  const reopened = page('buddy-detail');
  reopened.onLoad({ id: 301 });
  await reopened.onShow();
  assert.equal(reopened.data.sent, true);
  reopened.writeAgain();
  reopened.edit({ detail: { value: '临时改动' } });
  reopened.cancelAgain();
  assert.equal(reopened.data.sent, true);
  assert.equal(reopened.data.message, '');
  reopened.writeAgain();
  reopened.edit({ detail: { value: '改到二楼可以吗' } });
  await reopened.send();
  assert.equal(reopened.data.writingAgain, false);
  assert.equal(reopened.data.sent, true);
  const user = auth.getUser();
  auth.setUser({ ...user, id: user.id + 1 });
  await reopened.onShow();
  assert.equal(reopened.data.sent, false);
  auth.setUser(user);
  await reopened.onShow();
  assert.equal(reopened.data.sent, true);
  const other = page('buddy-detail');
  other.onLoad({ id: 303 });
  await other.onShow();
  assert.equal(other.data.sent, false);
  console.log('PASS buddy contact formats, search reset and per-user/post sent status');
  await assert.rejects(api.account('/buddy-posts/301/close', 'POST'));
  await assert.rejects(api.account('/buddy-posts/302/contact', 'POST', { message: '自己' }));
  await list.toggleMine();
  assert.ok(list.data.items.every(p => p.isAuthor));
  console.log('PASS buddy discovery, message validation and author restrictions');

  const form = page('buddy-create');
  form.onShow();
  form.choose(event({ code: 'RIDE' }));
  form.setData({ description: '一起去地铁站', capacityIndex: '1', date: '2020-01-01', time: '08:30' });
  await form.submit();
  assert.match(lastToast, /未来/);
  form.clearTime();
  form.setData({ place: '联系 138 0000 0001' });
  await form.submit();
  assert.match(lastToast, /联系方式/);
  form.setData({ place: '东门' });
  await Promise.all([form.submit(), form.submit()]);
  const id = form.data.published;
  assert.ok(id);
  assert.equal(route, '/pages/buddy-detail/buddy-detail?id=' + id + '&published=1');
  const mine = page('buddy');
  mine.onLoad({ mine: '1' });
  await mine.onShow();
  assert.ok(mine.data.items.some(p => p.id === id));
  await list.onShow();
  assert.equal(list.data.items.filter(p => p.category === 'RIDE').length, 1);
  const own = page('buddy-detail');
  own.onLoad({ id, published: '1' });
  await own.onShow();
  assert.equal(own.data.published, true);
  assert.equal(own.data.post.capacity, 2);
  assert.equal(own.data.post.meetTime, null);
  await own.close();
  assert.equal(own.data.post.status, 'CLOSED');
  await mine.onShow();
  assert.ok(!mine.data.items.some(p => p.id === id));
  await list.onShow();
  assert.ok(!list.data.items.some(p => p.id === id));
  await list.filter(event({ key: 'status', value: 'CLOSED' }));
  assert.ok(list.data.items.some(p => p.id === id));
  console.log('PASS buddy create, double submit, close and status refresh');
}

async function buddyExchangeFlow() {
  const inbox = page('buddy-exchange');
  inbox.onLoad({ id: '501' });
  await inbox.onShow();
  const act = action => inbox.act(event({ i: 0, action }));
  await assert.rejects(api.account('/buddy-exchanges/501/contact'));
  await act('accept');
  assert.equal(route, '/pages/profile/profile');
  await api.account('/me/contact', 'PUT', { qq: '12345678', qqVisible: false, phoneVisible: false });
  await act('accept');
  assert.equal(inbox.data.items[0].status, 'ACCEPTED');
  let copy;
  wx.setClipboardData = ({ data }) => { copy = data; };
  await act('contact');
  assert.equal(copy, '10000001');
  assert.ok(!JSON.stringify(inbox.data).includes(copy));
  await act('revoke');
  await assert.rejects(api.account('/buddy-exchanges/501/contact'));
  const detail = page('buddy-detail');
  detail.onLoad({ id: 303 });
  await detail.onShow();
  detail.toggleExchange({ detail: { value: true } });
  detail.edit({ detail: { value: '我会准时到' } });
  await detail.send();
  assert.equal(detail.data.exchangeState, '待处理');
  await inbox.showAll();
  assert.equal(inbox.data.items[0].incoming, false);
  await act('revoke');
  assert.equal(inbox.data.items[0].status, 'REVOKED');
  console.log('PASS buddy exchange consent, private contact, revoke and withdrawal');
}

async function buddyPaging() {
  const original = api.account;
  const list = page('buddy');
  list.onLoad({ mine: '1' });
  try {
    let fail = true;
    const calls = [];
    api.account = async (_, method, q) => {
      calls.push(q.page);
      if (q.page === 4 && fail) throw new Error('模拟断网');
      return { items: [{ id: q.page, isAuthor: q.page === 4 }], hasNext: q.page < 4 };
    };
    await list.onShow();
    assert.deepEqual(calls, [1, 2, 3]);
    assert.equal(list.data.hasNext, true);
    await list.onReachBottom();
    assert.equal(list.data.error, '模拟断网');
    fail = false;
    await list.retry();
    assert.deepEqual(calls, [1, 2, 3, 4, 4]);
    assert.deepEqual(list.data.items.map(p => p.id), [4]);
    let resolve;
    api.account = () => new Promise(done => { resolve = done; });
    const previous = list.search();
    await Promise.resolve();
    api.account = async () => ({ items: [{ id: 6, isAuthor: true }], hasNext: false });
    await list.filter(event({ key: 'category', value: 'SPORT' }));
    resolve({ items: [], hasNext: false });
    await previous;
    assert.equal(list.data.items[0].id, 6);
  } finally { api.account = original; }
  console.log('PASS buddy paginated ownership, retry and out-of-order responses');
}

async function main() {
  config.mode = 'mock';
  for (const file of require(root + '/app.json').pages) {
    for (const suffix of ['js','json','wxml','wxss']) assert.ok(fs.existsSync(root + '/' + file + '.' + suffix));
  }
  await auth.ensureLogin();
  await buddyFlow();
  await buddyPaging();
  await messagePaging();
  console.log('PASS message pagination after deletion and failed refill');
  await outboxRetry();
  console.log('PASS outbox partial failure and per-team retry');
  await applicationSubscription();
  console.log('PASS application continues after subscription decisions and errors');
  const me = page('me');
  await me.onShow();
  const profile = page('profile');
  await profile.onLoad();
  assert.ok(profile.data.ready);
  const { grade, grades, gradeIndex, major, skills: originalSkills } = profile.data;
  const now = new Date();
  assert.equal(grades[0], '2010级');
  assert.equal(grades.at(-1), (now.getFullYear() - (now.getMonth() < 8 ? 1 : 0)) + '级');
  assert.equal(grades[gradeIndex], grade);
  profile.pickGrade({detail:{value:'0'}});
  assert.equal(profile.data.grade, '2010级');
  assert.equal(profile.data.major, major);
  assert.deepEqual(profile.data.skills, originalSkills);
  profile.pickGrade({detail:{value:gradeIndex}});
  const getMe = api.getMe;
  try {
    api.getMe = async () => ({ grade: '' });
    const fresh = page('profile');
    await fresh.onLoad();
    assert.equal(fresh.data.grade, '2024级');
    assert.equal(fresh.data.grades[fresh.data.gradeIndex], '2024级');
  } finally { api.getMe = getMe; }
  const { mergeSkills } = require(root + '/utils/skills');
  assert.deepEqual(mergeSkills([], 'JS，Java、小程序。小程序一;JS；Node.js,“Spring Boot”\n“设计，排版”、"A;B"'),
    ['JS','Java','小程序','小程序一','Node.js','Spring Boot','设计，排版','A;B']);
  assert.deepEqual(mergeSkills([], 'java python  java　Vue\t"Visual Studio"'), ['java','python','Vue','Visual Studio']);
  assert.deepEqual(mergeSkills(['Spring Boot'], 'Visual Studio', true), ['Spring Boot','Visual Studio']);
  assert.throws(() => mergeSkills([], '“a,b'));
  assert.throws(() => mergeSkills([], 'a'.repeat(21)));
  assert.throws(() => mergeSkills([], '1,2,3,4,5,6,7,8,9,10,11'));
  profile.setData({ nickname:'测试同学', skills:[], draft:'JS，Java、JS' });
  await profile.save();
  assert.deepEqual(auth.getUser().skills, ['JS','Java']);
  profile.setData({ draft:'视觉、设计' });
  profile.add(event({mode:'literal'}));
  await profile.save();
  await profile.onLoad();
  assert.deepEqual(profile.data.skills,['JS','Java','视觉、设计']);
  profile.remove(event({i:2}));
  profile.setData({ slots:[] });
  await profile.save();
  const time = async () => (await api.getTeamPost(102)).match.facts.find(f => f.code === 'TIME_OVERLAP');
  assert.match((await time()).detail, /未提供/);
  profile.toggleSlot(event({code:'TUE_EVENING'}));
  await profile.save();
  assert.ok((await time()).weight > 0);
  const create = page('post-create');
  create.onLoad();
  assert.deepEqual(create.data.timeSlots,['TUE_EVENING']);
  const fmt = require(root + '/utils/format');
  assert.match(fmt.dateTime('2026-12-22T16:36:00'), /16:36$/);
  assert.equal(fmt.dateTime('2026-12-22T08:36:00Z'), fmt.dateTime('2026-12-22T16:36:00+08:00'));
  console.log('PASS protected delimiters, schedule matching and timezone');
  profile.setData({ qqVisible:true, qq:'' });
  await profile.privacy();
  assert.match(lastToast,/公开/);
  profile.setData({ qqVisible:false });
  await profile.privacy();
  assert.equal(lastToast,'隐私设置已保存');
  console.log('PASS profile and privacy');
  const home = page('home');
  home.refreshBadge();
  const postDetail = page('post-detail');
  postDetail.data.post = await api.getSeekPost(201);
  postDetail.onInviteTap();
  assert.equal(route, '/pages/invite/invite?seek=201');
  await api.applyToTeam(102, { reason: '希望加入', expectedRole: '前端' });
  const mine = page('records');
  mine.onLoad({mode:'mine'});
  await mine.onShow();
  assert.equal(mine.data.items[0].teamId,102);
  assert.equal(mine.data.items[0].status,'PENDING');
  console.log('PASS detail invitation link and application history');
  const posts = page('my-posts');
  await posts.onShow();
  const idx = id => posts.data.posts.findIndex(p => p.id === id);
  const act = (id, action) => posts.act(event({ i:idx(id), action }));
  const received = page('received');
  await received.onShow();
  assert.equal(received.data.groups[0].pending,1);
  const previousRoute = route;
  received.open(event({id:901,failed:true}));
  assert.equal(route,previousRoute);
  received.open(event({id:901}));
  assert.match(route,/mode=review&team=901/);
  const team = page('team');
  team.onLoad({team:901});
  await team.onShow();
  assert.equal(team.data.members.length,1);
  await act(901,'more');
  assert.equal(posts.data.expanded,'TEAM901');
  await act(901,'sent');
  await posts.onShow();
  assert.equal(posts.data.expanded,'TEAM901');
  const post = posts.data.posts[idx(901)];
  assert.equal(post.start,fmt.addDays(post.expiresAt.slice(0,10),1));
  await act(903,'republish');
  assert.equal(posts.data.posts[idx(903)].status,'ACTIVE');
  await act(901,'pause');
  assert.equal(posts.data.expanded,'TEAM901');
  posts.filter(2);
  assert.equal(posts.data.expanded,'');
  posts.filter(0);
  const seekOnly = page('my-posts');
  seekOnly.onLoad({ type:'SEEK' });
  await seekOnly.onShow();
  assert.ok(seekOnly.data.posts.length > 0);
  assert.ok(seekOnly.data.posts.every(p => !p.team));
  const review = page('records');
  review.onLoad({ mode:'review',team:'901' });
  await review.onShow();
  assert.equal(review.data.items[0].handle,false);
  await act(901,'resume');
  await review.onShow();
  assert.equal(review.data.items[0].handle,true);
  assert.ok(!JSON.stringify(review.data.items).includes('phone'));
  await Promise.all([review.decide(event({id:701,yes:true})),review.decide(event({id:701,yes:true}))]);
  assert.equal(review.data.items[0].status,'APPROVED');
  assert.equal((await api.getTeamPost(901)).memberCount,2);
  await received.onShow();
  assert.equal(received.data.groups[0].pending,0);
  await team.onShow();
  assert.equal(team.data.members.length,2);
  team.onHide();
  assert.deepEqual(team.data.members,[]);
  console.log('PASS received groups, team shortcut and date defaults');
  await review.members(event({id:901,row:701}));
  assert.equal(review.data.contacts.members.length,2);
  review.onHide();
  assert.equal(review.data.contacts,null);
  console.log('PASS post management, paused review, duplicate approval and contact cleanup');
  const invite = page('invite');
  await invite.onLoad({seek:'201'});
  assert.equal(invite.data.choice.team,901);
  await invite.send();
  assert.ok(invite.data.sent);
  const outbox = page('records');
  outbox.onLoad({ mode:'outbox' });
  await outbox.onShow();
  assert.equal(outbox.data.items.length, 1);
  assert.equal(outbox.data.items[0].teamId, 901);
  assert.equal(outbox.data.items[0].teamPostTitle, '数据库系统 · 校园导航项目');
  const sent = page('records');
  sent.onLoad({mode:'sent',team:'901'});
  await sent.onShow();
  assert.equal(sent.data.items[0].status,'PENDING');
  await act(901,'close');
  await sent.onShow();
  assert.equal(sent.data.items[0].status,'INVALIDATED');
  await api.account('/team-posts/901/contacts');
  await act(901,'end');
  await assert.rejects(api.account('/team-posts/901/contacts'));
  await review.onShow();
  assert.equal(review.data.items[0].membership,'团队已解散');
  const inbox = page('records');
  inbox.onLoad({mode:'inbox'});
  await inbox.onShow();
  await inbox.decide(event({id:702,yes:true}));
  assert.equal(inbox.data.items[0].status,'ACCEPTED');
  await inbox.members(event({id:101,row:702}));
  assert.equal(inbox.data.contacts.canLeave,true);
  await inbox.leave(event({id:101}));
  await assert.rejects(api.account('/team-posts/101/contacts'));
  assert.equal(inbox.data.items[0].membership,'已退出');
  await inbox.onShow();
  assert.equal(inbox.data.items[0].membership,'当前非成员');
  console.log('PASS invite, invalidation, close vs end, accept and leave');
  const messages = page('messages');
  await messages.onShow();
  assert.equal(messages.data.unread,2);
  const buddyIndex = messages.data.items.findIndex(m => m.type === 'BUDDY_CONTACT');
  assert.ok(buddyIndex >= 0);
  await messages.open(event({ i: buddyIndex }));
  assert.equal(route, '/pages/buddy-detail/buddy-detail?id=302');
  await messages.remove(event({ i: buddyIndex }));
  assert.equal((await api.account('/buddy-posts/302')).status, 'OPEN');
  const exchangeIndex = messages.data.items.findIndex(m => m.type === 'BUDDY_EXCHANGE');
  await messages.open(event({ i: exchangeIndex }));
  assert.equal(route, '/pages/buddy-exchange/buddy-exchange?id=501');
  await messages.remove(event({ i: exchangeIndex }));
  await buddyExchangeFlow();
  await messages.open(event({i:0}));
  assert.match(route,/mode=review&team=901/);
  assert.equal(messages.data.unread,1);
  await messages.remove(event({i:0}));
  await messages.onShow();
  assert.equal(messages.data.items.length,1);
  await messages.remove(event({i:0}));
  assert.equal(messages.data.items.length,1);
  assert.equal((await api.account('/team-posts/901/applications'))[0].status,'APPROVED');
  await messages.readAll();
  assert.equal(messages.data.unread,0);
  const admin = page('course-import');
  await admin.onShow();
  assert.equal(admin.data.allowed,false);
  require(root + '/services/mock').currentUser.role = 'ADMIN';
  await me.onShow();
  await admin.onShow();
  assert.equal(admin.data.allowed,true);
  admin.setData({file:{name:'demo.csv'}});
  await admin.upload();
  assert.equal(admin.data.history.length,1);
  console.log('PASS message navigation, read counts and admin guard');
  config.mode = 'local';
  let request;
  wx.request = opts => { request=opts; opts.success({statusCode:200,data:{code:'OK',data:[]}}); };
  await api.account('/me/posts','GET',{page:2,size:50});
  assert.match(request.url,/me\/posts\?page=2&size=50$/);
  assert.ok(request.header.Authorization);
  wx.getFileSystemManager = () => ({readFile:o=>o.success({data:Buffer.from('课程代码,课程名称')})});
  await api.importCourses({path:'example.csv'});
  assert.match(request.header['Content-Type'],/^multipart\/form-data/);
  assert.match(Buffer.from(request.data).toString(),/name="file".*\r\n.*\r\n\r\n课程代码,课程名称/);
  console.log('PASS simulated local auth, pagination and multipart bytes');
  config.mode = 'cloud';
  wx.cloud = { callContainer: wx.request };
  await api.account('/notifications/subscribe', 'POST', { templates: [{ code:'T1', count:1 }] });
  assert.equal(request.header['X-WX-SERVICE'],config.cloud.service);
  assert.equal(request.path, '/api/v1/notifications/subscribe');
  assert.deepEqual(request.data.templates, [{ code:'T1', count:1 }]);
  console.log('PASS simulated cloud service routing and notification payload');
}
main().catch(e => { console.error(e); process.exitCode=1; });
