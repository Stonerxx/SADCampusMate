const fmt = require('./format');
const labels = { MEAL: '吃饭', STUDY: '自习', SPORT: '运动', RIDE: '拼车', SHOPPING: '逛街', OTHER: '其他' };
const categories = Object.keys(labels).map(code => ({ code, label: labels[code] }));

function decorate(post) {
  return {
    ...post, label: labels[post.category] || '其他',
    initial: fmt.avatarText(post.author && post.author.nickname), nickname: (post.author && post.author.nickname) || '同学',
    date: fmt.dateTime(post.createdAt), when: fmt.dateTime(post.meetTime),
    past: !!post.meetTime && fmt.parseDate(post.meetTime) < new Date()
  };
}

// 与服务端 BuddyContactGuard 同步。只规范化用于判断的副本，保留原文。
function hasContact(text) {
  const normalized = text.normalize('NFKC').replace(/[\u200b-\u200d\ufeff]/g, '');
  if (/(?:^|\D)1[\s.()·_-]*[3-9](?:[\s.()·_-]*\d){9}(?!\d)/.test(normalized)) return true;
  const compact = normalized.replace(/[\s.()·]+/g, '');
  return /(?:qq|扣扣|企鹅)(?:号码?|id)?[:,，为是=]*\d{5,}/i.test(compact.replace(/[-_]/g, ''))
    || /(?:微-?信|微号|威信|weixin|wechat|(?:^|[^a-z0-9_])[vw]-?x)(?:(?:号码?|id|账号|[:,，为是=-])[:,，为是=-]*|(?=[a-z0-9_-]*[0-9_-]))[a-z0-9][a-z0-9_-]{5,}/i.test(compact);
}

module.exports = { categories, decorate, hasContact };
