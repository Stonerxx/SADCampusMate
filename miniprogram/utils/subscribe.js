const api = require('../services/api');

function loadTemplates() {
  return api
    .getNotificationSettings()
    .then((list) => {
      const map = {};
      (list || []).forEach(function (item) {
        if (item && item.code) map[item.code] = item;
      });
      return map;
    })
    .catch(function () {
      return {};
    });
}

/**
 * 在当前用户操作里按需请求一次微信订阅授权。
 * 没有模板、没有剩余授权或环境不支持时，直接继续原操作。
 */
function requestIfNeeded(templates, code, done) {
  const t = templates && templates[code];
  const templateId = t && t.templateId;
  if (
    !templateId ||
    t.remainingCount > 0 ||
    typeof wx === 'undefined' ||
    !wx.requestSubscribeMessage
  ) {
    done();
    return;
  }

  let finished = false;
  const finish = function () {
    if (finished) return;
    finished = true;
    done();
  };

  try {
    wx.requestSubscribeMessage({
      tmplIds: [templateId],
      success: function (res) {
        if (res && res[templateId] === 'accept') {
          api
            .subscribeNotifications([{ code: code, count: 1 }])
            .catch(function () {});
        }
      },
      fail: finish,
      complete: finish
    });
  } catch (err) {
    finish();
  }
}

module.exports = {
  loadTemplates: loadTemplates,
  requestIfNeeded: requestIfNeeded
};
