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
    showContacts: false,
    contacts: [],
    contactsLoading: false,
    notifyTemplateId: '',
    notifyRemaining: 0,
    user: null,
    userInitial: '孙'
  },

  onLoad(options) {
    let id = options.id;
    let type = options.type === 'SEEK' ? 'SEEK' : 'TEAM';

    // 订阅消息跳转：pages/post-detail/post-detail?teamPostId=… / ?seekPostId=…
    if (options.teamPostId) {
      id = options.teamPostId;
      type = 'TEAM';
    } else if (options.seekPostId) {
      id = options.seekPostId;
      type = 'SEEK';
    }

    if (!id) {
      this.setData({ loading: false, error: '缺少帖子 ID' });
      return;
    }

    this.setData({ id: Number(id), type: type });
    this.loadPost();
    this.loadUser();
  },

  onShow() {
    if (this._loaded) {
      this.loadPost();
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
        this.loadNotifySettings();
      })
      .catch(() => {});
  },

  loadNotifySettings() {
    if (config.mode === 'mock') return;
    api
      .getNotificationSettings()
      .then((list) => {
        const t2 = (list || []).find(function (item) {
          return item.code === 'T2';
        });
        if (t2 && t2.templateId) {
          this.setData({
            notifyTemplateId: t2.templateId,
            notifyRemaining: Number(t2.remainingCount) || 0
          });
        }
      })
      .catch(() => {});
  },

  loadPost() {
    this.setData({ loading: true, error: '' });
    // 先等登录态，详情里的匹配/申请状态才按当前用户计算
    auth
      .ensureLogin()
      .catch(() => null)
      .then(() => this.fetchPost());
  },

  fetchPost() {
    if (this.data.type === 'SEEK') {
      api
        .getSeekPost(this.data.id)
        .then((post) => this.applyPost(post))
        .catch((err) => this.failPost(err));
      return;
    }

    // 招募帖：如果我有同课程的有效求组帖，带上 seekPostId，匹配更准确
    Promise.all([
      api.getTeamPost(this.data.id),
      api.getMyPosts({ page: 1, size: 50 }).catch(() => null)
    ])
      .then((results) => {
        const post = results[0];
        const my = results[1];
        const seek = this.findMySeekPost(post, my);
        this._seekPostId = seek ? seek.id : null;
        if (seek) {
          return api
            .getTeamPost(this.data.id, { seekPostId: seek.id })
            .catch(() => post);
        }
        return post;
      })
      .then((post) => this.applyPost(post))
      .catch((err) => this.failPost(err));
  },

  findMySeekPost(teamPost, my) {
    if (!my || !my.items) return null;
    const courseId =
      teamPost.courseId || (teamPost.course && teamPost.course.id);
    return (
      my.items.find(function (item) {
        const itemCourseId =
          item.targetCourseId || (item.course && item.course.id);
        return (
          item.type === 'SEEK' &&
          item.status === 'ACTIVE' &&
          Number(itemCourseId) === Number(courseId)
        );
      }) || null
    );
  },

  applyPost(post) {
    this._loaded = true;
    this.setData({
      post: this.decorate(post),
      loading: false
    });

    // 规则分数/事实先展示；再异步请求 AI 推荐理由，不阻塞页面
    if (this.data.type === 'TEAM' && config.mode !== 'mock' && post.match) {
      api
        .getMatchReason(this.data.id, this._seekPostId || null)
        .then((res) => {
          if (!res || !res.reason) return;
          this.setData({
            'post.match.reason': res.reason,
            'post.match.reasonSource': res.reasonSource || 'TEMPLATE',
            'post.matchSource':
              res.reasonSource === 'LLM' ? 'AI 生成，仅供参考' : '规则匹配'
          });
        })
        .catch(() => {});
    }
  },

  failPost(err) {
    this.setData({
      loading: false,
      error: (err && err.message) || '加载失败，请稍后重试'
    });
  },

  decorate(post) {
    const isSeek = this.data.type === 'SEEK';
    const author = post.author || {};
    const match = post.match || null;
    const facts = (match && match.facts) || [];
    const me = auth.getUser();
    const myTimeText =
      !isSeek && me && me.timeSlots && me.timeSlots.length
        ? fmt.timeSlotFullText(me.timeSlots)
        : '';
    const matchSourceLabel = match && match.source === 'PROFILE'
      ? '基于个人资料'
      : match && match.source === 'SEEK_POST'
      ? '基于求组帖'
      : '';
    const matchDenomText =
      match && match.maxScore ? '/' + match.maxScore + ' 分' : '分';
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
    const contactStatus = post.contactStatus || 'LOCKED';
    let contactHint = '双方确认组队后，才展示对方授权公开的手机号 / QQ';
    if (contactStatus === 'AVAILABLE') {
      contactHint = '已确认组队，可查看对方公开的联系方式';
    } else if (contactStatus === 'NOT_SHARED') {
      contactHint = '已确认组队，但对方暂未公开联系方式';
    }
    const canViewContacts = !isSeek && contactStatus === 'AVAILABLE';

    return Object.assign({}, post, {
      isSeek: isSeek,
      courseName: fmt.courseText(post.course),
      authorName: author.nickname || '同学',
      authorInitial: fmt.avatarText(author.nickname),
      authorMeta:
        (author.grade || '年级待补') + ' · ' + (author.major || '专业待补'),
      timeText: fmt.timeSlotFullText(post.timeSlots),
      myTimeText: myTimeText,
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
      contactStatus: contactStatus,
      contactHint: contactHint,
      canViewContacts: canViewContacts,
      match: match,
      matchSourceLabel: matchSourceLabel,
      matchDenomText: matchDenomText,
      matchFacts: facts.map(f => f.code === 'TIME_OVERLAP' && f.detail === '可用时间未填写'
        ? { ...f, detail: '未提供时间，暂不比较' } : f),
      showMatch: !!match,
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
    if (this.hasSubscribePrompt()) this.setData({ showSubscribe: true });
    else this.openApply();
  },

  hasSubscribePrompt() {
    const templateId =
      this.data.notifyTemplateId ||
      (config.subscribeTemplateIds &&
        config.subscribeTemplateIds.applicationResult) ||
      '';
    return config.mode !== 'mock' && !!templateId && !(this.data.notifyRemaining > 0);
  },

  onSubscribeAllow() {
    this.setData({ showSubscribe: false });
    const templateId =
      this.data.notifyTemplateId ||
      (config.subscribeTemplateIds &&
        config.subscribeTemplateIds.applicationResult) ||
      '';

    if (config.mode !== 'mock' && templateId && wx.requestSubscribeMessage) {
      wx.requestSubscribeMessage({
        tmplIds: [templateId],
        success: (res) => {
          if (res && res[templateId] === 'accept') {
            // T2 = 审核结果；一次授权一次下发
            api
              .subscribeNotifications([{ code: 'T2', count: 1 }])
              .catch(() => {});
          }
        },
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

  onViewContacts() {
    const post = this.data.post;
    if (!post || !post.canViewContacts || this.data.contactsLoading) return;
    this.setData({ contactsLoading: true });
    api
      .getContacts(this.data.id)
      .then((res) => {
        const members = ((res && res.members) || []).map(function (m) {
          return Object.assign({}, m, {
            roleText: m.role === 'INITIATOR' ? '发起者' : '成员'
          });
        });
        this.setData({
          contactsLoading: false,
          contacts: members,
          showContacts: true
        });
      })
      .catch((err) => {
        this.setData({ contactsLoading: false });
        wx.showToast({
          title: (err && err.message) || '无法查看联系方式',
          icon: 'none'
        });
      });
  },

  onContactsClose() {
    this.setData({ showContacts: false });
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
