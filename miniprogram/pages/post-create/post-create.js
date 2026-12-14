const api = require('../../services/api');
const fmt = require('../../utils/format');

const TIME_OPTIONS = [
  { value: 'MON_AM', label: '周一上午' },
  { value: 'MON_PM', label: '周一下午' },
  { value: 'MON_EVENING', label: '周一晚上' },
  { value: 'TUE_AM', label: '周二上午' },
  { value: 'TUE_PM', label: '周二下午' },
  { value: 'TUE_EVENING', label: '周二晚上' },
  { value: 'WED_AM', label: '周三上午' },
  { value: 'WED_PM', label: '周三下午' },
  { value: 'WED_EVENING', label: '周三晚上' },
  { value: 'THU_AM', label: '周四上午' },
  { value: 'THU_PM', label: '周四下午' },
  { value: 'THU_EVENING', label: '周四晚上' },
  { value: 'FRI_AM', label: '周五上午' },
  { value: 'FRI_PM', label: '周五下午' },
  { value: 'FRI_EVENING', label: '周五晚上' },
  { value: 'SAT_AM', label: '周六上午' },
  { value: 'SAT_PM', label: '周六下午' },
  { value: 'SAT_EVENING', label: '周六晚上' },
  { value: 'SUN_AM', label: '周日上午' },
  { value: 'SUN_PM', label: '周日下午' },
  { value: 'SUN_EVENING', label: '周日晚上' }
];

Page({
  data: {
    type: 'TEAM',
    courses: [],
    courseNames: ['选择课程'],
    courseName: '选择课程',
    courseIndex: 0,
    form: {
      courseId: null,
      title: '',
      description: '',
      capacity: 4,
      roleRequirements: '',
      location: '',
      deadline: '',
      intro: '',
      expectedRole: ''
    },
    skills: [],
    skillInput: '',
    timeOptions: TIME_OPTIONS.map(function (item) {
      return Object.assign({}, item, { active: false });
    }),
    timeSlots: [],
    validityOptions: ['7 天', '15 天', '30 天'],
    validityDays: [7, 15, 30],
    validityIndex: 1,
    validityLabel: '15 天',
    today: '',
    maxDate: '',
    expiresText: '',
    acceptInvitation: true,
    polishSuggestion: '',
    showPolish: false,
    polishing: false,
    submitText: '发布招募帖',
    submitting: false
  },

  onLoad() {
    const today = fmt.todayStr();
    const maxDate = fmt.maxDateStr(30);
    this.setData({
      today: today,
      maxDate: maxDate,
      'form.deadline': fmt.addDays(today, 7),
      expiresText: fmt.addDays(today, 15)
    });
    this.loadCourses();
  },

  loadCourses() {
    api
      .getCourses({ page: 1, size: 50 })
      .then((res) => {
        const items = (res && res.items) || [];
        this.setData({
          courses: items,
          courseNames: ['选择课程'].concat(
            items.map((c) => fmt.courseText(c))
          )
        });
      })
      .catch(() => {});
  },

  onTypeChange(e) {
    const type = e.currentTarget.dataset.type;
    this.setData({
      type: type,
      showPolish: type === 'SEEK' ? this.data.showPolish : false,
      submitText: type === 'TEAM' ? '发布招募帖' : '发布求组帖'
    });
  },

  onFieldInput(e) {
    const field = e.currentTarget.dataset.field;
    const value = e.detail.value;
    const patch = {};
    patch['form.' + field] = value;
    if (field === 'intro') {
      patch.showPolish = false;
    }
    this.setData(patch);
  },

  onCourseChange(e) {
    const index = Number(e.detail.value);
    const course = this.data.courses[index - 1];
    this.setData({
      courseIndex: index,
      courseName: index === 0 ? '选择课程' : fmt.courseText(course),
      'form.courseId': index === 0 ? null : course.id
    });
  },

  onCapacityMinus() {
    const next = Math.max(2, this.data.form.capacity - 1);
    this.setData({ 'form.capacity': next });
  },

  onCapacityPlus() {
    const next = Math.min(20, this.data.form.capacity + 1);
    this.setData({ 'form.capacity': next });
  },

  onSkillInput(e) {
    this.setData({ skillInput: e.detail.value });
  },

  onAddSkill() {
    const skill = this.data.skillInput.trim();
    if (!skill) return;
    if (this.data.skills.indexOf(skill) >= 0) {
      wx.showToast({ title: '这个标签已经加过了', icon: 'none' });
      return;
    }
    if (this.data.skills.length >= 8) {
      wx.showToast({ title: '最多 8 个技能标签', icon: 'none' });
      return;
    }
    this.setData({
      skills: this.data.skills.concat([skill]),
      skillInput: ''
    });
  },

  onRemoveSkill(e) {
    const index = Number(e.currentTarget.dataset.index);
    const skills = this.data.skills.slice();
    skills.splice(index, 1);
    this.setData({ skills: skills });
  },

  onToggleTime(e) {
    const value = e.currentTarget.dataset.value;
    const slots = this.data.timeSlots.slice();
    const index = slots.indexOf(value);
    if (index >= 0) {
      slots.splice(index, 1);
    } else {
      if (slots.length >= 6) {
        wx.showToast({ title: '最多选 6 个时间段', icon: 'none' });
        return;
      }
      slots.push(value);
    }
    const timeOptions = this.data.timeOptions.map(function (item) {
      return Object.assign({}, item, {
        active: slots.indexOf(item.value) >= 0
      });
    });
    this.setData({ timeSlots: slots, timeOptions: timeOptions });
  },

  onDeadlineChange(e) {
    this.setData({ 'form.deadline': e.detail.value });
  },

  onValidityChange(e) {
    const index = Number(e.detail.value);
    const days = this.data.validityDays[index];
    this.setData({
      validityIndex: index,
      validityLabel: this.data.validityOptions[index],
      expiresText: fmt.addDays(fmt.todayStr(), days)
    });
  },

  onAcceptChange(e) {
    this.setData({ acceptInvitation: e.detail.value });
  },

  onPolishTap() {
    if (this.data.type !== 'SEEK') return;
    const intro = this.data.form.intro.trim();
    if (intro.length < 10) {
      wx.showToast({ title: '先写至少 10 个字的自我介绍', icon: 'none' });
      return;
    }
    if (this.data.polishing) return;

    this.setData({ polishing: true });
    api
      .polishIntro(intro)
      .then((res) => {
        this.setData({
          polishing: false,
          polishSuggestion: (res && res.suggestion) || '',
          showPolish: !!(res && res.suggestion)
        });
      })
      .catch(() => {
        this.setData({ polishing: false });
        wx.showToast({
          title: 'AI 润色暂不可用，可直接发布',
          icon: 'none'
        });
      });
  },

  onApplyPolish() {
    if (!this.data.polishSuggestion) return;
    this.setData({
      'form.intro': this.data.polishSuggestion,
      showPolish: false
    });
    wx.showToast({ title: '已应用建议', icon: 'success' });
  },

  onIgnorePolish() {
    this.setData({ showPolish: false });
  },

  validate() {
    const form = this.data.form;
    if (!form.courseId) return '请选择课程';
    if (!form.title.trim() || form.title.trim().length < 2) {
      return '标题至少 2 个字';
    }
    if (this.data.skills.length === 0) return '至少添加 1 个技能标签';
    if (this.data.timeSlots.length === 0) return '至少选择 1 个可用时间';

    if (this.data.type === 'TEAM') {
      if (!form.description.trim() || form.description.trim().length < 10) {
        return '项目简介至少 10 个字';
      }
      if (form.capacity < 2 || form.capacity > 20) {
        return '团队人数需在 2–20 之间';
      }
      if (!form.deadline) return '请选择申请截止日期';
      if (form.deadline < this.data.today) return '截止日期不能早于今天';
      const expires = fmt.addDays(
        fmt.todayStr(),
        this.data.validityDays[this.data.validityIndex]
      );
      if (form.deadline > expires) {
        return '截止日期不能晚于有效期，请延长有效期';
      }
    } else {
      if (!form.intro.trim() || form.intro.trim().length < 10) {
        return '自我介绍至少 10 个字';
      }
      if (!form.expectedRole.trim()) return '请填写期望角色';
    }
    return null;
  },

  onSubmit() {
    if (this.data.submitting) return;
    const error = this.validate();
    if (error) {
      wx.showToast({ title: error, icon: 'none' });
      return;
    }

    const form = this.data.form;
    const days = this.data.validityDays[this.data.validityIndex];
    this.setData({ submitting: true });

    let task;
    if (this.data.type === 'TEAM') {
      task = api.createTeamPost({
        courseId: form.courseId,
        title: form.title.trim(),
        description: form.description.trim(),
        capacity: form.capacity,
        roleRequirements: form.roleRequirements.trim(),
        skills: this.data.skills,
        timeSlots: this.data.timeSlots,
        location: form.location.trim(),
        deadline: fmt.deadlineToIso(form.deadline),
        validityDays: days
      });
    } else {
      task = api.createSeekPost({
        targetCourseId: form.courseId,
        title: form.title.trim(),
        intro: form.intro.trim(),
        expectedRole: form.expectedRole.trim(),
        skills: this.data.skills,
        timeSlots: this.data.timeSlots,
        acceptInvitation: this.data.acceptInvitation,
        validityDays: days
      });
    }

    task
      .then(() => {
        const app = getApp();
        if (app && app.globalData) {
          app.globalData.feedDirty = true;
        }
        this.setData({ submitting: false });
        wx.showToast({
          title: this.data.type === 'TEAM' ? '招募帖已发布' : '求组帖已发布',
          icon: 'success'
        });
        setTimeout(function () {
          wx.navigateBack();
        }, 700);
      })
      .catch((err) => {
        this.setData({ submitting: false });
        wx.showToast({
          title: (err && err.message) || '发布失败，请稍后重试',
          icon: 'none'
        });
      });
  }
});
