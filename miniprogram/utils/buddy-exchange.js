const api = require('../services/api');
const { confirm, go } = require('./workspace');

const labels = { PHONE: '手机号', QQ: 'QQ' };
const states = { PENDING: '待处理', ACCEPTED: '共享中', REJECTED: '已拒绝', REVOKED: '已结束' };

// 只在确认时读取本人号码。课程队友的开关不构成对搭子的授权。
async function consent(nickname, channel) {
  const own = await api.account('/me/contact');
  const options = Object.keys(labels).filter(k => own[k.toLowerCase()]);
  if (!options.length || (channel && !options.includes(channel))) {
    const field = labels[channel] || '手机号或 QQ';
    if (await confirm('请先填写' + field, '前往资料与隐私保存号码后再回来操作，无需打开课程队友可见开关。')) go('profile');
    return null;
  }
  const masked = k => labels[k] + '（尾号 ' + own[k.toLowerCase()].slice(-4) + '）';
  const incoming = !!channel;
  if (!channel) {
    channel = options.length === 1 ? options[0] : await new Promise(resolve => wx.showActionSheet({
      itemList: options.map(masked), success: res => resolve(options[res.tapIndex]), fail: () => resolve(null)
    }));
  }
  if (!channel) return null;
  const text = '双方同意后，你与「' + nickname + '」可互看' + labels[channel] +
    '。你将共享' + masked(channel) + '。关帖后仍可查看，任一方均可停止共享。';
  return await confirm(incoming ? '同意交换联系方式？' : '发送留言并申请交换？', text) ? channel : null;
}

module.exports = { labels, states, consent };
