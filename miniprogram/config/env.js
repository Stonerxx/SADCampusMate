/**
 * 运行模式：
 * - mock  ：不连后端，用 services/mock.js 的演示数据，适合先做页面/答辩 Demo
 * - local ：连本地 Spring Boot（http://localhost:8080），开发者工具需勾选“不校验合法域名”
 * - cloud ：连微信云托管，用 wx.cloud.callContainer（需填 cloud.envId + 小程序 AppID）
 *
 * 后端已实现：默认仍用 mock 方便演示；本地联调改 local，云托管部署改 cloud。
 */
const MODE = 'local'; // 'mock' | 'local' | 'cloud'

module.exports = {
  mode: MODE,

  local: {
    apiBaseUrl: 'http://localhost:8080/api/v1',
    // 仅 local profile 生效；server 的 AuthController 会读取
    devOpenid: 'dev-sun'
  },

  cloud: {
    envId: '', // 填云托管环境 ID
    service: 'campusmate-api',
    apiPrefix: '/api/v1'
  },

  mock: {
    latency: 220
  },

  // 订阅消息模板兜底：优先用后端 GET /notifications/settings 返回的 templateId
  subscribeTemplateIds: {
    applicationResult: ''
  },

  version: '0.1.0'
};
