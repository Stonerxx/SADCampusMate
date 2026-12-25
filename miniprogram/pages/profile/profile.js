const api = require('../../services/api');
const auth = require('../../services/auth');
const { run, toast } = require('../../utils/workspace');

const { mergeSkills } = require('../../utils/skills');
const { TIME_SLOT_LABELS } = require('../../utils/format');
const config = require('../../config/env');

function schedule(selected) {
  const days = [];
  Object.keys(TIME_SLOT_LABELS).forEach((code, index) => {
    const label = TIME_SLOT_LABELS[code];
    if (index % 3 === 0) days.push({ day: label.slice(0, 2), slots: [] });
    days[days.length - 1].slots.push({ code, label: label.slice(2), active: selected.includes(code) });
  });
  return days;
}

Page({
  data: { ready: false, skills: [], draft: '', slots: [], demo: config.mode === 'mock' },
  onLoad() {
    return run(this, async () => {
      const me = await api.getMe();
      const c = await api.account('/me/contact');
      const now = new Date();
      // 9 月开始新学年，春季仍属于上一年入学的年级。
      const latest = now.getFullYear() - (now.getMonth() < 8 ? 1 : 0);
      const grades = Array.from({ length: latest - 2010 + 1 }, (_, i) => (2010 + i) + '级');
      const grade = me.grade || '2024级';
      const index = grades.indexOf(grade);
      this.setData({ nickname: me.nickname, grade, grades, gradeIndex: index < 0 ? grades.indexOf('2024级') : index,
        major: me.major || '', skills: me.skills || [], slots: me.timeSlots || [], days: schedule(me.timeSlots || []), phone: c.phone || '', qq: c.qq || '',
        phoneVisible: c.phoneVisible, qqVisible: c.qqVisible, ready: true });
    });
  },
  edit(e) {
    this.setData({ [e.currentTarget.dataset.key]: e.detail.value });
  },
  pickGrade(e) {
    const gradeIndex = Number(e.detail.value);
    this.setData({ gradeIndex, grade: this.data.grades[gradeIndex] });
  },
  add(e) {
    if (this.data.busy) return;
    try {
      const skills = mergeSkills(this.data.skills, this.data.draft, e.currentTarget.dataset.mode === 'literal');
      this.setData({ skills, draft: '', error: '' });
    } catch (err) { toast(err.message); }
  },
  remove(e) {
    if (!this.data.busy) this.setData({ skills: this.data.skills.filter((_, i) => i !== Number(e.currentTarget.dataset.i)) });
  },
  toggleSlot(e) {
    const code = e.currentTarget.dataset.code;
    const values = new Set(this.data.slots);
    if (values.has(code)) values.delete(code);
    else values.add(code);
    const slots = [...values];
    this.setData({ slots, days: schedule(slots) });
  },
  save() {
    return run(this, async () => {
      const d = this.data;
      const skills = mergeSkills(d.skills, d.draft);
      if (!d.nickname.trim()) return toast('请填写昵称');
      if (!skills.length) return toast('请至少添加一项技能');
      const profile = { nickname: d.nickname.trim(), grade: d.grade.trim(), major: d.major.trim() };
      if (d.demo) profile.timeSlots = d.slots.slice();
      const me = await api.account('/me', 'PATCH', profile);
      auth.setUser(me);
      getApp().globalData.user = me;
      const user = await api.account('/me/skills', 'PUT', { skills });
      auth.setUser(user);
      getApp().globalData.user = user;
      getApp().globalData.feedDirty = true;
      this.setData({ skills: user.skills, draft: '' });
      toast('个人资料已保存');
    });
  },
  privacy() {
    return run(this, async () => {
      const { phone, qq, phoneVisible, qqVisible } = this.data;
      if (phone && !/^1\d{10}$/.test(phone)) return toast('请输入正确的手机号');
      if (qq && !/^\d{5,12}$/.test(qq)) return toast('QQ 号应为 5–12 位数字');
      if ((!phone && phoneVisible) || (!qq && qqVisible)) return toast('请填写要公开的号码或关闭开关');
      await api.account('/me/contact', 'PUT', { phone: phone || null, qq: qq || null, phoneVisible, qqVisible });
      const saved = await api.account('/me/contact');
      if ((saved.phone || '') !== phone || (saved.qq || '') !== qq ||
          saved.phoneVisible !== phoneVisible || saved.qqVisible !== qqVisible) {
        throw new Error('保存结果与输入不一致，请重新进入核对');
      }
      toast('隐私设置已保存');
    });
  }
});
