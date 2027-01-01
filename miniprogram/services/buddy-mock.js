const fmt = require('../utils/format');

module.exports = function buddyMock(user, messages, contact) {
  const friend = { id: 2101, nickname: '林一' };
  const owner = () => ({ id: user.id, nickname: user.nickname });
  const now = () => new Date().toISOString();
  const posts = [
    { id: 301, category: 'STUDY', description: '想找一位安静自习的同学，一起复习两小时，中间休息十分钟。',
      place: '图书馆三楼', meetTime: fmt.maxDateStr(1) + 'T14:00:00', capacity: 2, author: friend },
    { id: 302, category: 'SPORT', description: '羽毛球双打，还缺一位球友。我带球，记得带拍。',
      place: '体育馆东门', meetTime: fmt.maxDateStr(2) + 'T18:30:00', capacity: 4, author: owner() },
    { id: 303, category: 'MEAL', description: '想试试新开的砂锅店，午饭一起拼桌吗？',
      place: '南门', author: { id: 2102, nickname: '陈默' } },
    { id: 304, category: 'SHOPPING', description: '去二手书市逛逛', status: 'CLOSED', author: owner() }
  ].map(p => ({ status: 'OPEN', createdAt: now(), ...p }));
  messages.push({ id: 3, type: 'BUDDY_CONTACT', title: '【林一】对你的搭子帖感兴趣',
    content: '我可以参加双打，会带拍子，体育馆东门见。', isRead: true, createdAt: now(),
    payload: { buddyPostId: 302, senderUserId: friend.id } });

  const view = p => ({ ...p, isAuthor: p.author.id === user.id });
  const exchanges = [{ id: 501, postId: 302, incoming: true, nickname: friend.nickname,
    channel: 'QQ', status: 'PENDING', createdAt: now(), description: posts[1].description }];
  messages.push({ id: 4, type: 'BUDDY_EXCHANGE', title: '【林一】申请交换联系方式',
    content: '方便的话可以一起商量时间。', isRead: true, createdAt: now(),
    payload: { buddyPostId: 302, exchangeId: 501 } });
  const fail = (message, code = 'INVALID_STATE_TRANSITION') => { throw Object.assign(new Error(message), { code }); };
  const available = channel => ['PHONE', 'QQ'].includes(channel) && contact[channel.toLowerCase()];
  function buddy(method, id, action, data = {}) {
    if (!id && method === 'GET') {
      const { category, status = 'OPEN', q = '', page = 1, size = 20 } = data;
      const rows = posts.filter(p => p.status === status && (!category || p.category === category)
        && [p.description, p.place || ''].some(value => value.toLowerCase().includes(q.toLowerCase())));
      const items = rows.slice((page - 1) * size, page * size).map(view);
      return { items, total: rows.length, page, size, hasNext: page * size < rows.length };
    }
    if (!id && method === 'POST') {
      const post = { ...data, id: Date.now(), author: owner(), status: 'OPEN', createdAt: now() };
      posts.unshift(post);
      return view(post);
    }
    const post = posts.find(item => item.id === id);
    if (!post) throw new Error('搭子帖不存在');
    if (action === 'close') {
      if (post.author.id !== user.id) throw new Error('只有作者能关闭');
      post.status = 'CLOSED';
      exchanges.filter(x => x.postId === id && x.status === 'PENDING').forEach(x => { x.status = 'REVOKED'; });
    }
    if (action === 'contact') {
      if (post.author.id === user.id) throw new Error('不能给自己留言');
      if (post.status !== 'OPEN') throw Object.assign(new Error('搭子帖已关闭'), { code: 'INVALID_STATE_TRANSITION' });
      // 单账号演示，发给其他作者的留言不会出现在自己的消息里。
      if (data.channel) {
        if (!available(data.channel)) fail('请先填写号码', 'VALIDATION_ERROR');
        if (exchanges.some(x => x.postId === id && ['PENDING', 'ACCEPTED'].includes(x.status))) {
          fail('已有交换记录，本次留言未发送', 'CONFLICT');
        }
        exchanges.unshift({ id: Date.now(), postId: id, incoming: false, nickname: post.author.nickname,
          channel: data.channel, status: 'PENDING', createdAt: now(), description: post.description });
      }
      return;
    }
    return view(post);
  };
  buddy.updateContact = data => {
    for (const x of exchanges) {
      const key = x.channel.toLowerCase();
      if (contact[key] !== data[key] && (x.status === 'ACCEPTED' || (!x.incoming && x.status === 'PENDING'))) {
        x.status = 'REVOKED';
      }
    }
  };
  buddy.exchange = (method, id, action, data = {}) => {
    if (!id && method === 'GET') {
      const rows = exchanges.filter(x => (!data.postId || x.postId === Number(data.postId)) && (!data.id || x.id === Number(data.id)));
      const { page = 1, size = 20 } = data;
      return { items: rows.slice((page - 1) * size, page * size).map(x => ({ ...x })),
        total: rows.length, page, size, hasNext: page * size < rows.length };
    }
    const row = exchanges.find(x => x.id === id);
    if (!row) fail('交换记录不存在', 'NOT_FOUND');
    if (method === 'GET' && action === 'contact' && row.status === 'ACCEPTED') {
      return { nickname: row.nickname, qq: '10000001' };
    }
    if (method !== 'POST') fail('暂时无法查看', 'FORBIDDEN');
    if (action === 'revoke' && (row.status === 'ACCEPTED' || (!row.incoming && row.status === 'PENDING'))) {
      row.status = 'REVOKED';
    } else if (row.incoming && row.status === 'PENDING' && action === 'accept' && data.channel === row.channel && available(row.channel)) {
      row.status = 'ACCEPTED';
    } else if (row.incoming && row.status === 'PENDING' && action === 'reject') {
      row.status = 'REJECTED';
    } else fail('暂时无法处理');
  };
  return buddy;
};
