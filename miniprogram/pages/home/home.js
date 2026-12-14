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
    tab: 'TEAM',
    keyword: '',
    posts: [],
    skeletons: [1, 2, 3],
    loadMoreText: '',
    page: 1,
    size: 10,
    hasNext: false,
    loading: false,
    loadingMore: false,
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
    this.loadPosts(true);
  },

  onShow() {
    const app = getApp();
    if (app.globalData.user && !this.data.user) {
      this.setData({
        user: app.globalData.user,
        userInitial: fmt.avatarText(app.globalData.user.nickname)
      });
    }
  },

  loadUser() {
    auth
      .ensureLogin()
      .then((user) => {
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
      .catch(() => {
        // 课程加载失败不阻塞首页
      });
  },

  decorate(post) {
    const author = post.author || {};
    const isSeek = post.type === 'SEEK';
    return Object.assign({}, post, {
      courseName: fmt.courseText(post.course),
      authorName: author.nickname || '同学',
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
      matchScore: post.matchScore || 0,
      isSeek: isSeek
    });
  },

  loadPosts(reset) {
    if (!reset && (this.data.loading || this.data.loadingMore)) return;

    const seq = (this._seq || 0) + 1;
    this._seq = seq;

    const page = reset ? 1 : this.data.page + 1;
    const params = {
      keyword: this.data.keyword.trim(),
      courseId: this.data.filterCourseId || undefined,
      skill: this.data.filterSkill || undefined,
      timeSlot: this.data.filterTime || undefined,
      page: page,
      size: this.data.size
    };

    this.setData(
      reset
        ? { loading: true, loadingMore: false, error: '', loadMoreText: '' }
        : { loadingMore: true, error: '', loadMoreText: '加载中…' }
    );

    const loader =
      this.data.tab === 'TEAM' ? api.listTeamPosts : api.listSeekPosts;

    loader(params)
      .then((res) => {
        if (seq !== this._seq) return;
        const type = this.data.tab === 'TEAM' ? 'TEAM' : 'SEEK';
        const items = ((res && res.items) || []).map((p) =>
          this.decorate(Object.assign({ type: type }, p))
        );
        this.setData({
          posts: reset ? items : this.data.posts.concat(items),
          page: (res && res.page) || page,
          hasNext: !!(res && res.hasNext),
          loading: false,
          loadingMore: false,
          loadMoreText: res && res.hasNext ? '上拉加载更多' : '没有更多了'
        });
        wx.stopPullDownRefresh();
      })
      .catch((err) => {
        if (seq !== this._seq) return;
        this.setData({
          loading: false,
          loadingMore: false,
          loadMoreText: '',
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
      this.loadPosts(true);
    }, 350);
  },

  onSearchConfirm() {
    clearTimeout(this._searchTimer);
    this.loadPosts(true);
  },

  onTabChange(e) {
    const tab = e.currentTarget.dataset.tab;
    if (tab === this.data.tab) return;
    this.setData({ tab: tab, posts: [], page: 1, hasNext: false });
    this.loadPosts(true);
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
    this.loadPosts(true);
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
    this.loadPosts(true);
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
    this.loadPosts(true);
  },

  onRetry() {
    this.loadPosts(true);
  },

  onReachBottom() {
    if (this.data.hasNext && !this.data.loadingMore) {
      this.loadPosts(false);
    }
  },

  onShareAppMessage() {
    return {
      title: 'CampusMate · 找到一起做课设的人',
      path: '/pages/home/home'
    };
  }
});
