const config = require('../config/env');
const mock = require('./mock');

const ACCESS_KEY = 'cm_access_token';
const REFRESH_KEY = 'cm_refresh_token';

function getToken() {
  return wx.getStorageSync(ACCESS_KEY) || '';
}

function getRefreshToken() {
  return wx.getStorageSync(REFRESH_KEY) || '';
}

function setTokens(accessToken, refreshToken) {
  if (accessToken) wx.setStorageSync(ACCESS_KEY, accessToken);
  if (refreshToken) wx.setStorageSync(REFRESH_KEY, refreshToken);
}

function clearTokens() {
  wx.removeStorageSync(ACCESS_KEY);
  wx.removeStorageSync(REFRESH_KEY);
}

function makeError(code, message, statusCode, traceId) {
  const err = new Error(message || code || '请求失败');
  err.code = code || 'UNKNOWN';
  err.statusCode = statusCode || 0;
  err.traceId = traceId || '';
  return err;
}

function buildQuery(params) {
  if (!params) return '';
  const parts = [];
  Object.keys(params).forEach(function (key) {
    const value = params[key];
    if (value === undefined || value === null || value === '') return;
    parts.push(encodeURIComponent(key) + '=' + encodeURIComponent(value));
  });
  return parts.length ? '?' + parts.join('&') : '';
}

function httpRequest(path, method, data, header) {
  return new Promise(function (resolve, reject) {
    wx.request({
      url: config.local.apiBaseUrl + path,
      method: method,
      data: data,
      header: header,
      timeout: 12000,
      success: resolve,
      fail: function (err) {
        reject(makeError('NETWORK_ERROR', err.errMsg || '网络异常，请稍后重试'));
      }
    });
  });
}

function cloudRequest(path, method, data, header) {
  return new Promise(function (resolve, reject) {
    if (!wx.cloud) {
      reject(makeError('CLOUD_UNAVAILABLE', '当前基础库不支持云托管调用'));
      return;
    }
    wx.cloud.callContainer({
      config: { env: config.cloud.envId },
      path: config.cloud.apiPrefix + path,
      method: method,
      data: data,
      header: Object.assign({ 'X-WX-SERVICE': config.cloud.service }, header),
      success: resolve,
      fail: function (err) {
        reject(makeError('NETWORK_ERROR', err.errMsg || '网络异常，请稍后重试'));
      }
    });
  });
}

function handleResponse(res) {
  const body = res && res.data ? res.data : {};
  const statusCode = res ? res.statusCode : 0;
  if (body && body.code === 'OK') {
    return body.data;
  }
  if (body && body.code) {
    throw makeError(body.code, body.message, statusCode, body.traceId);
  }
  throw makeError('HTTP_' + statusCode, '请求失败，请稍后重试', statusCode);
}

function request(path, options) {
  const opts = options || {};
  const method = opts.method || 'GET';
  const header = Object.assign(
    { 'Content-Type': 'application/json' },
    opts.header || {}
  );

  if (opts.auth !== false && getToken()) {
    header.Authorization = 'Bearer ' + getToken();
  }
  if (config.mode === 'local') {
    header['X-DEV-OPENID'] = config.local.devOpenid;
  }

  const send = config.mode === 'cloud' ? cloudRequest : httpRequest;

  return send(path, method, opts.data, header)
    .then(handleResponse)
    .catch(function (err) {
      const needRefresh =
        err &&
        (err.code === 'TOKEN_EXPIRED' || err.statusCode === 401) &&
        getRefreshToken();
      if (!opts._retried && needRefresh) {
        return refresh().then(function () {
          return request(path, Object.assign({}, opts, { _retried: true }));
        });
      }
      throw err;
    });
}

function refresh() {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return Promise.reject(makeError('AUTH_REQUIRED', '请先登录'));
  }
  return request('/auth/refresh', {
    method: 'POST',
    data: { refreshToken: refreshToken },
    auth: false,
    _retried: true
  }).then(function (res) {
    setTokens(res.accessToken, res.refreshToken);
    return res;
  });
}

function login() {
  if (config.mode === 'mock') {
    return mock.login().then(function (res) {
      setTokens(res.accessToken, res.refreshToken);
      return res.user;
    });
  }
  return request('/auth/login', { method: 'POST', auth: false }).then(function (res) {
    setTokens(res.accessToken, res.refreshToken);
    return res.user;
  });
}

function logout() {
  const refreshToken = getRefreshToken();
  clearTokens();
  if (config.mode === 'mock') return Promise.resolve();
  if (!refreshToken) return Promise.resolve();
  return request('/auth/logout', {
    method: 'POST',
    data: { refreshToken: refreshToken },
    auth: false,
    _retried: true
  }).catch(function () {
    // 登出失败不阻塞前端
  });
}

function getMe() {
  if (config.mode === 'mock') return mock.getMe();
  return request('/me');
}

function getCourses(params) {
  if (config.mode === 'mock') return mock.getCourses(params);
  return request('/courses' + buildQuery(params));
}

function listTeamPosts(params) {
  if (config.mode === 'mock') return mock.listTeamPosts(params);
  return request('/team-posts' + buildQuery(params));
}

function getTeamPost(id, params) {
  if (config.mode === 'mock') return mock.getTeamPost(id);
  return request('/team-posts/' + id + buildQuery(params));
}

function listSeekPosts(params) {
  if (config.mode === 'mock') return mock.listSeekPosts(params);
  return request('/seek-posts' + buildQuery(params));
}

function getSeekPost(id, params) {
  if (config.mode === 'mock') return mock.getSeekPost(id);
  return request('/seek-posts/' + id + buildQuery(params));
}

function createTeamPost(payload) {
  if (config.mode === 'mock') return mock.createTeamPost(payload);
  return request('/team-posts', { method: 'POST', data: payload });
}

function createSeekPost(payload) {
  if (config.mode === 'mock') return mock.createSeekPost(payload);
  return request('/seek-posts', { method: 'POST', data: payload });
}

function applyToTeam(teamPostId, payload) {
  if (config.mode === 'mock') return mock.applyToTeam(teamPostId, payload);
  return request('/team-posts/' + teamPostId + '/applications', {
    method: 'POST',
    data: payload
  });
}

function polishIntro(text) {
  if (config.mode === 'mock') return mock.polishIntro(text);
  return request('/ai/polish', { method: 'POST', data: { text: text } });
}

function getMyPosts(params) {
  if (config.mode === 'mock') return mock.getMyPosts(params);
  return request('/me/posts' + buildQuery(params));
}

function getNotificationSettings() {
  if (config.mode === 'mock') return mock.getNotificationSettings();
  return request('/notifications/settings');
}

function subscribeNotifications(templates) {
  if (config.mode === 'mock') return mock.subscribeNotifications(templates);
  return request('/notifications/subscribe', {
    method: 'POST',
    data: { templates: templates }
  });
}

function getContacts(teamPostId) {
  if (config.mode === 'mock') return mock.getContacts(teamPostId);
  return request('/team-posts/' + teamPostId + '/contacts');
}

function getMatchReason(teamPostId, seekPostId) {
  if (config.mode === 'mock') {
    return Promise.resolve({ reason: '', reasonSource: 'TEMPLATE' });
  }
  const body = { teamPostId: teamPostId };
  if (seekPostId) body.seekPostId = seekPostId;
  return request('/ai/match-reason', { method: 'POST', data: body });
}

module.exports = {
  getToken: getToken,
  getRefreshToken: getRefreshToken,
  clearTokens: clearTokens,
  login: login,
  logout: logout,
  getMe: getMe,
  getCourses: getCourses,
  listTeamPosts: listTeamPosts,
  getTeamPost: getTeamPost,
  listSeekPosts: listSeekPosts,
  getSeekPost: getSeekPost,
  createTeamPost: createTeamPost,
  createSeekPost: createSeekPost,
  applyToTeam: applyToTeam,
  polishIntro: polishIntro,
  getMyPosts: getMyPosts,
  getNotificationSettings: getNotificationSettings,
  subscribeNotifications: subscribeNotifications,
  getContacts: getContacts,
  getMatchReason: getMatchReason
};

// 个人中心与组队业务共用原有认证、刷新及错误处理。
module.exports.account = function (path, method = 'GET', data) {
  if (config.mode === 'mock') return mock.account(path, method, data);
  if (method === 'GET') return request(path + buildQuery(data));
  return request(path, { method, data });
};

module.exports.importCourses = async function (file) {
  if (config.mode === 'mock') return mock.importCourses(file);
  const bytes = await new Promise((resolve, reject) => wx.getFileSystemManager().readFile({
    filePath: file.path, success: res => resolve(new Uint8Array(res.data)), fail: reject
  }));
  if (bytes.length > 2097152) throw new Error('文件超过 2 MB');
  const boundary = 'CampusMate' + Date.now();
  const fileName = encodeURIComponent(file.name || 'courses.csv');
  const start = '--' + boundary + '\r\nContent-Disposition: form-data; name="file"; filename="' + fileName + '"\r\nContent-Type: text/csv\r\n\r\n';
  const end = '\r\n--' + boundary + '--\r\n';
  const body = new Uint8Array(start.length + bytes.length + end.length);
  body.set(start.split('').map(c => c.charCodeAt(0)));
  body.set(bytes, start.length);
  body.set(end.split('').map(c => c.charCodeAt(0)), start.length + bytes.length);
  return request('/admin/courses/import', { method: 'POST', data: body.buffer,
    header: { 'Content-Type': 'multipart/form-data; boundary=' + boundary } });
};
