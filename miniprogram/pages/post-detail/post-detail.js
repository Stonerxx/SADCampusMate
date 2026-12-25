const api = require('../../services/api');
const auth = require('../../services/auth');
const fmt = require('../../utils/format');
const config = require('../../config/env');

Page({
  data: {
    id: null,
    type: 'TEAM',
    post: null,
    loading: true,
    error: '',
    showSubscribe: false,
    showApply: false,
    applyReason: '',
    applyRole: '',
    submitting: false,
    user: null,
    userInitial: '孙'
  },

  onLoad(options) {
    const id = Number(options.id);
    const type = options.type === 'SEEK' ? 'SEEK' : 'TEAM';
    this.setData({ id: id, type: type });
    this.loadPost();
    this.loadUser();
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
      .catch(() => {});
  },

  loadPost() {
    this.setData({ loading: true, error: '' });
    const loader =
      this.data.type === 'TEAM' ? api.getTeamPost : api.getSeekPost;
    loader(this.data.id)
      .then((post) => {
        this.setData({
          post: this.decorate(post),
          loading: false
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '加载失败，请稍后重试'
        });
      });
  },

  decorate(post) {
    const isSeek = this.data.type === 'SEEK';
    const author = post.author || {};
    const match = post.match || null;
    const facts = (match && match.facts) || [];
    const deadlineText = isSeek
      ? fmt.expireText(post.expiresAt)
      : fmt.deadlineText(post.deadline);
    const canInvite = !!post.canInvite;
    const canApply = !!post.canApply;
    const actionText = isSeek
      ? canInvite
        ? '邀请 TA'
        : '暂不可邀请'
      : post.applied
      ? '已申请，等待审核'
      : canApply
      ? '申请加入'
      : deadlineText === '已截止'
      ? '已截止'
      : '当前不可申请';
    const actionClass =
      (isSeek ? canInvite : canApply) ? 'btn--primary' : 'btn--disabled';

    return Object.assign({}, post, {
      isSeek: isSeek,
      courseName: fmt.courseText(post.course),
      authorName: author.nickname || '同学',
      authorInitial: fmt.avatarText(author.nickname),
      authorMeta:
        (author.grade || '年级待补') + ' · ' + (author.major || '专业待补'),
      timeText: fmt.timeSlotFullText(post.timeSlots),
      myTimeText: !isSeek && config.mode === 'mock' && auth.getUser()
        ? fmt.timeSlotFullText(auth.getUser().timeSlots) : '',
      deadlineText: deadlineText,
      deadlineDate: isSeek
        ? fmt.dateText(post.expiresAt)
        : fmt.dateText(post.deadline),
      statusText: fmt.statusText(post.status),
      statusClass: fmt.statusClass(post.status),
      capacityText: isSeek
        ? post.expectedRole || '角色待定'
        : post.memberCount + '/' + post.capacity + ' 人',
      locationText: post.location || '地点待定',
      roleText: isSeek
        ? post.expectedRole || '角色待定'
        : post.roleRequirements || '未填写角色要求',
      descriptionText: isSeek ? post.intro : post.description,
      contactStatus: post.contactStatus || 'LOCKED',
      match: match,
      matchFacts: facts.map(f => f.code === 'TIME_OVERLAP' && f.detail === '可用时间未填写'
        ? { ...f, detail: '未提供时间，暂不比较' } : f),
      showMatch: !!(match && match.score),
      matchSource:
        match && match.reasonSource === 'LLM' ? 'AI 生成，仅供参考' : '规则匹配',
      canApply: canApply,
      applied: !!post.applied,
      isAuthor: !!post.isAuthor,
      canInvite: canInvite,
      actionText: actionText,
      actionClass: actionClass
    });
  },

  onApplyTap() {
    const post = this.data.post;
    if (!post) return;
    if (post.isAuthor) {
      wx.showToast({ title: '这是你自己的帖子', icon: 'none' });
      return;
    }
    if (post.applied) {
      wx.showToast({ title: '你已提交申请，等待对方审核', icon: 'none' });
      return;
    }
    if (!post.canApply) {
      wx.showToast({
        title: post.deadlineText === '已截止' ? '申请已截止' : '当前不可申请',
        icon: 'none'
      });
      return;
    }
    this.setData({ showSubscribe: true });
  },

  onSubscribeAllow() {
    this.setData({ showSubscribe: false });
    const templateId =
      config.subscribeTemplateIds &&
      config.subscribeTemplateIds.applicationResult;
    if (config.mode !== 'mock' && templateId && wx.requestSubscribeMessage) {
      wx.requestSubscribeMessage({
        tmplIds: [templateId],
        complete: () => {
          this.openApply();
        }
      });
    } else {
      this.openApply();
    }
  },

  onSubscribeCancel() {
    this.setData({ showSubscribe: false });
    this.openApply();
  },

  openApply() {
    this.setData({ showApply: true });
  },

  onApplyClose() {
    if (this.data.submitting) return;
    this.setData({ showApply: false });
  },

  noop() {},

  onReasonInput(e) {
    this.setData({ applyReason: e.detail.value });
  },

  onRoleInput(e) {
    this.setData({ applyRole: e.detail.value });
  },

  onSubmitApply() {
    const reason = this.data.applyReason.trim();
    const role = this.data.applyRole.trim();
    if (!reason || reason.length < 5) {
      wx.showToast({ title: '申请理由至少 5 个字', icon: 'none' });
      return;
    }
    if (!role) {
      wx.showToast({ title: '请填写期望角色', icon: 'none' });
      return;
    }
    if (this.data.submitting) return;

    this.setData({ submitting: true });
    api
      .applyToTeam(this.data.id, { reason: reason, expectedRole: role })
      .then(() => {
        this.setData({
          submitting: false,
          showApply: false,
          'post.applied': true,
          'post.canApply': false,
          'post.actionText': '已申请，等待审核',
          'post.actionClass': 'btn--disabled'
        });
        wx.showToast({ title: '申请已提交', icon: 'success' });
      })
      .catch((err) => {
        this.setData({ submitting: false });
        wx.showToast({
          title: (err && err.message) || '提交失败',
          icon: 'none'
        });
      });
  },

  onInviteTap() {
    const post = this.data.post;
    if (!post) return;
    if (post.isAuthor) {
      wx.showToast({ title: '这是你自己的求组帖', icon: 'none' });
      return;
    }
    if (!post.canInvite) {
      wx.showToast({
        title: post.acceptInvitation ? '当前暂不可邀请' : '对方暂不接受邀请',
        icon: 'none'
      });
      return;
    }
    wx.navigateTo({ url: '/pages/invite/invite?seek=' + post.id });
  },

  onRetry() {
    this.loadPost();
  },

  onShareAppMessage() {
    const post = this.data.post;
    return {
      title: post ? post.title : 'CampusMate',
      path:
        '/pages/post-detail/post-detail?id=' +
        this.data.id +
        '&type=' +
        this.data.type
    };
  }
});
