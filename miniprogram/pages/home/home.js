const api = require('../../services/api');
const auth = require('../../services/auth');
const fmt = require('../../utils/format');

const TIME_OPTIONS = [
  { value: 'MON_EVENING', label: '周一晚' },
  { value: 'TUE_EVENING', label: '周二晚' },
  { value: 'WED_EVENING', label: '周三晚' },
  { value: 'THU_EVENING', label: '周四晚' },
  { value: 'FRI_EVENING', label: '周五晚' },
  { value: 'SAT_AM', label: '周六上午' },
  { value: 'SAT_PM', label: '周六下午' },
  { value: 'SUN_AM', label: '周日上午' },
  { value: 'SUN_PM', label: '周日下午' }
];

const SKILL_OPTIONS = [
  'Java',
  'Spring Boot',
  'MySQL',
  'Vue',
  'JavaScript',
  '小程序',
  'Python',
  '前端',
  '后端',
  '文档'
];

Page({
  data: {
    keyword: '',
    teamPosts: [],
    seekPosts: [],
    teamTotal: 0,
    seekTotal: 0,
    skeletons: [1, 2, 3],
    loading: true,
    error: '',
    showFilter: false,
    courses: [],
    courseNames: ['全部课程'],
    courseIndex: 0,
    filterCourseId: null,
    filterCourseName: '',
    skillOptions: SKILL_OPTIONS,
    filterSkill: '',
    timeOptions: TIME_OPTIONS,
    filterTime: '',
    filterTimeLabel: '',
    hasFilter: false,
    user: null,
    userInitial: '孙'
  },

  onLoad() {
    this.loadUser();
    this.loadCourses();
    this.loadFeed();
  },

  onShow() {
    const app = getApp();
    if (app.globalData.user) this.refreshBadge();
    else if (!auth.getUser() && this.data.user) this.setData({ user: null, userInitial: '?' });
    if (app.globalData.feedDirty) {
      app.globalData.feedDirty = false;
      if (app.globalData.resetFeedFilters) {
        app.globalData.resetFeedFilters = false;
        this.setData({
          keyword: '',
          courseIndex: 0,
          filterCourseId: null,
          filterCourseName: '',
          filterSkill: '',
          filterTime: '',
          filterTimeLabel: '',
          hasFilter: false
        });
      }
      this.loadFeed();
    }
    if (app.globalData.user && app.globalData.user !== this.data.user) {
      this.setData({
        user: app.globalData.user,
        userInitial: fmt.avatarText(app.globalData.user.nickname)
      });
    }
  },

  refreshBadge() {
    api.account('/messages/unread-count').then(({ unread }) => {
      if (!auth.getUser()) return;
      if (unread) wx.setTabBarBadge({ index: 1, text: unread > 99 ? '99+' : String(unread) });
      else wx.removeTabBarBadge({ index: 1 });
    }).catch(() => {}); // 消息计数失败不影响首页
  },

  loadUser() {
    auth
      .ensureLogin()
      .then((user) => {
        this.refreshBadge();
        this.setData({
          user: user,
          userInitial: fmt.avatarText(user && user.nickname)
        });
      })
      .catch(() => {
        // 未登录也能浏览公开列表
      });
  },

  loadCourses() {
    api
      .getCourses({ page: 1, size: 50 })
      .then((res) => {
        const items = (res && res.items) || [];
        this.setData({
          courses: items,
          courseNames: ['全部课程'].concat(
            items.map((c) => fmt.courseText(c))
          )
        });
      })
      .catch(() => {});
  },

  decorate(post) {
    const author = post.author || {};
    const isSeek = post.type === 'SEEK';
    return Object.assign({}, post, {
      courseName: fmt.courseText(post.course),
      authorName: author.nickname || '同学',
      authorMeta:
        (author.grade || '年级待补') + ' · ' + (author.major || '专业待补'),
      authorInitial: fmt.avatarText(author.nickname),
      skillsText: fmt.skillText(post.skills),
      timeText: fmt.timeSlotText(post.timeSlots, 2),
      deadlineText: isSeek
        ? fmt.expireText(post.expiresAt)
        : fmt.deadlineText(post.deadline),
      statusText: fmt.statusText(post.status),
      statusClass: fmt.statusClass(post.status),
      capacityText: isSeek
        ? post.expectedRole || '角色待定'
        : post.memberCount + '/' + post.capacity + ' 人',
      inviteText: isSeek
        ? post.acceptInvitation
          ? '可接受邀请'
          : '暂不接受邀请'
        : '',
      matchText:
        !isSeek && post.matchScore !== null && post.matchScore !== undefined
          ? '匹配 ' + post.matchScore + (post.matchMax ? '/' + post.matchMax : '')
          : '',
      matchSourceText: !isSeek && post.matchSource === 'SEEK_POST'
        ? '基于求组帖'
        : !isSeek && post.matchSource === 'PROFILE'
        ? '基于个人资料'
        : '',
      matchScore: post.matchScore || 0,
      isSeek: isSeek
    });
  },

  loadFeed() {
    const seq = (this._seq || 0) + 1;
    this._seq = seq;

    const params = {
      keyword: this.data.keyword.trim(),
      courseId: this.data.filterCourseId || undefined,
      skill: this.data.filterSkill || undefined,
      timeSlot: this.data.filterTime || undefined,
      page: 1,
      size: 20
    };

    this.setData({ loading: true, error: '' });

    // 先等登录态就绪，列表里的 matchScore 才会按当前用户计算
    auth
      .ensureLogin()
      .catch(function () {
        return null;
      })
      .then(() => {
        if (seq !== this._seq) return null;
        return Promise.all([api.listTeamPosts(params), api.listSeekPosts(params)]);
      })
      .then((results) => {
        if (!results || seq !== this._seq) return;
        const teamRes = results[0] || {};
        const seekRes = results[1] || {};
        this.setData({
          teamPosts: (teamRes.items || []).map((p) =>
            this.decorate(Object.assign({ type: 'TEAM' }, p))
          ),
          seekPosts: (seekRes.items || []).map((p) =>
            this.decorate(Object.assign({ type: 'SEEK' }, p))
          ),
          teamTotal: teamRes.total || 0,
          seekTotal: seekRes.total || 0,
          loading: false
        });
        wx.stopPullDownRefresh();
      })
      .catch((err) => {
        if (seq !== this._seq) return;
        this.setData({
          loading: false,
          error: (err && err.message) || '加载失败，请稍后重试'
        });
        wx.stopPullDownRefresh();
      });
  },

  onKeywordInput(e) {
    const keyword = e.detail.value;
    this.setData({ keyword: keyword });
    clearTimeout(this._searchTimer);
    this._searchTimer = setTimeout(() => {
      this.loadFeed();
    }, 350);
  },

  onSearchConfirm() {
    clearTimeout(this._searchTimer);
    this.loadFeed();
  },

  onToggleFilter() {
    this.setData({ showFilter: true });
  },

  onCloseFilter() {
    this.setData({ showFilter: false });
  },

  noop() {},

  onCourseChange(e) {
    const index = Number(e.detail.value);
    const course = this.data.courses[index - 1];
    this.setData({
      courseIndex: index,
      filterCourseId: index === 0 ? null : course.id,
      filterCourseName: index === 0 ? '' : fmt.courseText(course)
    });
  },

  onSkillTap(e) {
    const value = e.currentTarget.dataset.value;
    this.setData({
      filterSkill: this.data.filterSkill === value ? '' : value
    });
  },

  onTimeTap(e) {
    const value = e.currentTarget.dataset.value;
    const option = TIME_OPTIONS.find(function (item) {
      return item.value === value;
    });
    this.setData({
      filterTime: this.data.filterTime === value ? '' : value,
      filterTimeLabel:
        this.data.filterTime === value ? '' : option ? option.label : ''
    });
  },

  refreshFilterFlag() {
    const hasFilter = !!(
      this.data.filterCourseId ||
      this.data.filterSkill ||
      this.data.filterTime
    );
    this.setData({ hasFilter: hasFilter });
  },

  onApplyFilter() {
    this.refreshFilterFlag();
    this.setData({ showFilter: false });
    this.loadFeed();
  },

  onResetFilters() {
    this.setData({
      courseIndex: 0,
      filterCourseId: null,
      filterCourseName: '',
      filterSkill: '',
      filterTime: '',
      filterTimeLabel: '',
      hasFilter: false,
      showFilter: false
    });
    this.loadFeed();
  },

  onPostTap(e) {
    const id = e.currentTarget.dataset.id;
    const type = e.currentTarget.dataset.type;
    wx.navigateTo({
      url:
        '/pages/post-detail/post-detail?id=' + id + '&type=' + (type || 'TEAM')
    });
  },

  onCreateTap() {
    wx.navigateTo({ url: '/pages/post-create/post-create' });
  },

  onMeTap() {
    wx.switchTab({ url: '/pages/me/me' });
  },

  onPullDownRefresh() {
    this.loadFeed();
  },

  onRetry() {
    this.loadFeed();
  },

  onRefreshTap() {
    this.loadFeed();
  },

  onShareAppMessage() {
    return {
      title: 'CampusMate · 找到一起做课设的人',
      path: '/pages/home/home'
    };
  }
});
