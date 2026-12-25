const api = require('../../services/api');
const auth = require('../../services/auth');
const { all, run, toast } = require('../../utils/workspace');
const config = require('../../config/env');

async function loadHistory() {
  const { dateTime } = require('../../utils/format');
  return (await all('/admin/courses/imports')).map(row => ({ ...row, date: dateTime(row.createdAt) }));
}

Page({
  data: { allowed: false, demo: config.mode === 'mock' },
  onShow() {
    return run(this, async () => {
      const allowed = auth.getUser().role === 'ADMIN';
      this.setData({ allowed });
      if (allowed) this.setData({ history: await loadHistory() });
    });
  },
  onPullDownRefresh() { this.onShow(); },
  choose() {
    this.setData({ file: null, result: null });
    wx.chooseMessageFile({ count: 1, type: 'file', extension: ['csv'],
      success: res => {
        const file = res.tempFiles[0];
        if (!/\.csv$/i.test(file.name) || !file.size || file.size > 2097152) return toast('请选择不超过 2 MB 的非空 CSV');
        this.setData({ file });
      }, fail: err => { if (!/cancel/.test(err.errMsg)) toast('选择文件失败'); }
    });
  },
  upload() {
    if (!this.data.allowed || !this.data.file) return;
    return run(this, async () => {
      const result = await api.importCourses(this.data.file);
      this.setData({ result, file: null });
      this.setData({ history: await loadHistory() });
    });
  }
});
