const api = require('../../services/api');
const fmt = require('../../utils/format');
const { run, toast } = require('../../utils/workspace');
const { categories, hasContact } = require('../../utils/buddy');

Page({
  data: {
    categories, category: '', description: '', place: '', date: '', time: '', today: '',
    capacities: ['不限', ...Array.from({ length: 19 }, (_, i) => (i + 2) + ' 人')], capacityIndex: 0
  },
  onShow() { this.setData({ today: fmt.todayStr() }); },
  choose(e) { this.setData({ category: e.currentTarget.dataset.code }); },
  edit(e) { this.setData({ [e.currentTarget.dataset.key]: e.detail.value }); },
  clearTime() { this.setData({ date: '', time: '' }); },
  submit() {
    if (this.data.published) return this.showPost();
    const { category, description, place, date, time, capacityIndex } = this.data;
    if (!category) return toast('请选择活动分类');
    if (!description.trim()) return toast('请填写活动内容');
    if (description.length > 500 || place.length > 128) return toast('活动内容或地点过长');
    if (hasContact(description)) return toast('请移除活动内容中的联系方式');
    if (hasContact(place)) return toast('请移除地点中的联系方式');
    if (!!date !== !!time) return toast('请同时选择日期和时间，或清空');
    const meetTime = date ? date + 'T' + time + ':00' : null;
    if (meetTime && fmt.parseDate(meetTime) <= new Date()) return toast('请选择未来的见面时间');
    return run(this, async () => {
      const post = await api.account('/buddy-posts', 'POST', {
        category, description: description.trim(), place: place.trim() || null,
        meetTime, capacity: Number(capacityIndex) ? Number(capacityIndex) + 1 : null
      });
      getApp().globalData.buddyRevision++;
      this.setData({ published: post.id });
      this.showPost();
    });
  },
  showPost() {
    wx.redirectTo({ url: '/pages/buddy-detail/buddy-detail?id=' + this.data.published + '&published=1' });
  }
});
