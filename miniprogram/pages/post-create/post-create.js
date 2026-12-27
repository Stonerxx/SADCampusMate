const api = require('../../services/api');
const auth = require('../../services/auth');
const fmt = require('../../utils/format');
const subscribe = require('../../utils/subscribe');

const DAYS = [
  { day: 'MON', label: '周一' },
  { day: 'TUE', label: '周二' },
  { day: 'WED', label: '周三' },
  { day: 'THU', label: '周四' },
  { day: 'FRI', label: '周五' },
  { day: 'SAT', label: '周六' },
  { day: 'SUN', label: '周日' }
];
const SLOT_LABELS = [
  { key: 'AM', label: '上午' },
  { key: 'PM', label: '下午' },
  { key: 'EVENING', label: '晚上' }
];
const TIME_GROUPS = DAYS.map(function (d) {
  return {
    day: d.day,
    label: d.label,
    allActive: false,
    slots: SLOT_LABELS.map(function (s) {
      return {
        value: d.day + '_' + s.key,
        label: s.label,
        active: false
      };
    })
  };
});

function collectTimeSlots(groups) {
  const values = [];
  groups.forEach(function (group) {
    group.slots.forEach(function (slot) {
      if (slot.active) values.push(slot.value);
    });
  });
  return values;
}

function emptyErrors() {
  return {
    course: '',
    title: '',
    description: '',
    intro: '',
    expectedRole: '',
    skills: '',
    timeSlots: '',
    deadline: ''
  };
}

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
    timeGroups: TIME_GROUPS,
    timeSlots: [],
    errors: emptyErrors(),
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
    const user = require('../../services/auth').getUser();
    if (user && user.timeSlots && user.timeSlots.length) {
      const groups = TIME_GROUPS.map(group => {
        const slots = group.slots.map(s => ({ ...s, active: user.timeSlots.includes(s.value) }));
        return { ...group, slots, allActive: slots.every(s => s.active) };
      });
      this.setData({ timeGroups: groups, timeSlots: collectTimeSlots(groups) });
    }
    this.setData({
      today: today,
      maxDate: maxDate,
      'form.deadline': fmt.addDays(today, 7),
      expiresText: fmt.addDays(today, 15)
    });
    this.loadCourses();
    this.loadNotifyTemplates();
  },

  loadNotifyTemplates() {
    auth
      .ensureLogin()
      .catch(function () {
        return null;
      })
      .then(() => subscribe.loadTemplates())
      .then((templates) => {
        this.notifyTemplates = templates || {};
      });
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
      submitText: type === 'TEAM' ? '发布招募帖' : '发布求组帖',
      errors: emptyErrors()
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
    if (this.data.errors[field]) {
      patch['errors.' + field] = '';
    }
    this.setData(patch);
  },

  onCourseChange(e) {
    const index = Number(e.detail.value);
    const course = this.data.courses[index - 1];
    this.setData({
      courseIndex: index,
      courseName: index === 0 ? '选择课程' : fmt.courseText(course),
      'form.courseId': index === 0 ? null : course.id,
      'errors.course': ''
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
      skillInput: '',
      'errors.skills': ''
    });
  },

  onRemoveSkill(e) {
    const index = Number(e.currentTarget.dataset.index);
    const skills = this.data.skills.slice();
    skills.splice(index, 1);
    this.setData({ skills: skills });
  },

  onToggleDay(e) {
    const dayIndex = Number(e.currentTarget.dataset.day);
    const targetAll = !this.data.timeGroups[dayIndex].allActive;
    const groups = this.data.timeGroups.map(function (group, index) {
      if (index !== dayIndex) return group;
      return Object.assign({}, group, {
        allActive: targetAll,
        slots: group.slots.map(function (slot) {
          return Object.assign({}, slot, { active: targetAll });
        })
      });
    });
    this.setData({
      timeGroups: groups,
      timeSlots: collectTimeSlots(groups),
      'errors.timeSlots': ''
    });
  },

  onToggleSlot(e) {
    const dayIndex = Number(e.currentTarget.dataset.day);
    const slotIndex = Number(e.currentTarget.dataset.slot);
    const groups = this.data.timeGroups.map(function (group, gi) {
      if (gi !== dayIndex) return group;
      const slots = group.slots.map(function (slot, si) {
        if (si !== slotIndex) return slot;
        return Object.assign({}, slot, { active: !slot.active });
      });
      return Object.assign({}, group, {
        slots: slots,
        allActive: slots.every(function (slot) {
          return slot.active;
        })
      });
    });
    this.setData({
      timeGroups: groups,
      timeSlots: collectTimeSlots(groups),
      'errors.timeSlots': ''
    });
  },

  onDeadlineChange(e) {
    this.setData({
      'form.deadline': e.detail.value,
      'errors.deadline': ''
    });
  },

  onValidityChange(e) {
    const index = Number(e.detail.value);
    const days = this.data.validityDays[index];
    this.setData({
      validityIndex: index,
      validityLabel: this.data.validityOptions[index],
      expiresText: fmt.addDays(fmt.todayStr(), days),
      'errors.deadline': ''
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
    auth
      .ensureLogin()
      .catch(() => null)
      .then(() => api.polishIntro(intro))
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
      showPolish: false,
      'errors.intro': ''
    });
    wx.showToast({ title: '已应用建议', icon: 'success' });
  },

  onIgnorePolish() {
    this.setData({ showPolish: false });
  },

  validate() {
    const form = this.data.form;
    const type = this.data.type;
    const errors = emptyErrors();

    if (!form.courseId) errors.course = '请选择课程';
    if (!form.title.trim() || form.title.trim().length < 2) {
      errors.title = '标题至少 2 个字';
    }
    if (this.data.skills.length === 0) {
      errors.skills = '至少添加 1 个技能标签';
    }
    if (this.data.timeSlots.length === 0) {
      errors.timeSlots = '至少选择 1 个可用时间';
    }

    if (type === 'TEAM') {
      if (!form.description.trim() || form.description.trim().length < 10) {
        errors.description = '项目简介至少 10 个字';
      }
      if (!form.deadline) {
        errors.deadline = '请选择申请截止日期';
      } else if (form.deadline < this.data.today) {
        errors.deadline = '截止日期不能早于今天';
      } else {
        const expires = fmt.addDays(
          fmt.todayStr(),
          this.data.validityDays[this.data.validityIndex]
        );
        if (form.deadline > expires) {
          errors.deadline = '截止日期不能晚于有效期，请延长有效期';
        }
      }
    } else {
      if (!form.intro.trim() || form.intro.trim().length < 10) {
        errors.intro = '自我介绍至少 10 个字';
      }
      if (!form.expectedRole.trim()) {
        errors.expectedRole = '请填写期望角色';
      }
    }

    const order =
      type === 'TEAM'
        ? ['course', 'title', 'description', 'deadline', 'skills', 'timeSlots']
        : ['course', 'title', 'intro', 'expectedRole', 'skills', 'timeSlots'];

    let firstField = '';
    for (let i = 0; i < order.length; i += 1) {
      if (errors[order[i]]) {
        firstField = order[i];
        break;
      }
    }

    return {
      valid: !firstField,
      errors: errors,
      firstField: firstField
    };
  },

  onSubmit() {
    if (this.data.submitting) return;
    const result = this.validate();
    this.setData({ errors: result.errors });
    if (!result.valid) {
      wx.showToast({
        title: result.errors[result.firstField],
        icon: 'none'
      });
      const idMap = {
        course: 'field-course',
        title: 'field-title',
        description: 'field-description',
        intro: 'field-intro',
        expectedRole: 'field-role',
        deadline: 'field-deadline',
        skills: 'field-skills',
        timeSlots: 'field-time'
      };
      wx.pageScrollTo({
        selector: '#' + (idMap[result.firstField] || 'field-course'),
        duration: 250
      });
      return;
    }

    this.setData({ submitting: true });
    const code = this.data.type === 'TEAM' ? 'T1' : 'T3';
    subscribe.requestIfNeeded(this.notifyTemplates, code, () => this.publishPost());
  },

  publishPost() {
    const form = this.data.form;
    const days = this.data.validityDays[this.data.validityIndex];
    auth
      .ensureLogin()
      .catch(() => null)
      .then(() => {
        if (this.data.type === 'TEAM') {
          return api.createTeamPost({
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
        }
        return api.createSeekPost({
          targetCourseId: form.courseId,
          title: form.title.trim(),
          intro: form.intro.trim(),
          expectedRole: form.expectedRole.trim(),
          skills: this.data.skills,
          timeSlots: this.data.timeSlots,
          acceptInvitation: this.data.acceptInvitation,
          validityDays: days
        });
      })
      .then(() => {
        const app = getApp();
        if (app && app.globalData) {
          app.globalData.feedDirty = true;
          app.globalData.resetFeedFilters = true;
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
