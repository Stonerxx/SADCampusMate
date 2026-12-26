const fmt = require('../utils/format');

const courses = [
  {
    id: 1,
    code: 'CS301',
    name: '数据库系统',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2023级',
    targetMajor: '计算机科学与技术',
    teacher: '刘老师',
    campus: '主校区'
  },
  {
    id: 2,
    code: 'SE201',
    name: '软件工程',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2024级',
    targetMajor: '软件工程',
    teacher: '王老师',
    campus: '主校区'
  },
  {
    id: 3,
    code: 'CS302',
    name: '计算机网络',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2023级',
    targetMajor: '网络工程',
    teacher: '赵老师',
    campus: '主校区'
  },
  {
    id: 4,
    code: 'CS303',
    name: '操作系统',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2023级',
    targetMajor: '计算机科学与技术',
    teacher: '孙老师',
    campus: '主校区'
  },
  {
    id: 5,
    code: 'AI401',
    name: '人工智能导论',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2024级',
    targetMajor: '人工智能',
    teacher: '周老师',
    campus: '主校区'
  },
  {
    id: 6,
    code: 'CS304',
    name: 'Web 应用开发',
    academicYear: '2026-2027',
    term: '1',
    targetGrade: '2024级',
    targetMajor: '软件工程',
    teacher: '吴老师',
    campus: '主校区'
  }
];

const currentUser = {
  id: 1001,
  nickname: '孙铭坤',
  role: 'STUDENT',
  grade: '2024级',
  major: '软件工程',
  skills: ['JavaScript', 'Vue', '小程序'],
  profileCompleted: true,
  // 仅 mock 用于算匹配；真实接口里由求组帖/个人资料提供
  targetCourseId: 2,
  expectedRole: '前端',
  timeSlots: ['MON_EVENING', 'WED_EVENING', 'SAT_AM']
};

const teamPosts = [
  {
    id: 101,
    courseId: 1,
    author: {
      id: 2001,
      nickname: '张弛',
      grade: '2023级',
      major: '计算机科学与技术',
      skills: ['Java', 'MySQL']
    },
    title: '数据库课程设计找后端',
    description:
      '已有前端和文档，缺一名熟悉 Spring Boot 的同学一起做课程设计。项目是校园二手交易平台，数据库设计已经画了一版，想找同学一起把后端接口和事务补完整。',
    capacity: 4,
    memberCount: 2,
    roleRequirements: '后端 1 人，熟悉 Spring Boot / MySQL',
    skills: ['Java', 'Spring Boot', 'MySQL'],
    timeSlots: ['MON_EVENING', 'WED_EVENING', 'SAT_AM'],
    location: '图书馆 3 楼',
    deadline: '2026-12-20T23:59:59+08:00',
    expiresAt: '2026-12-28T23:59:59+08:00',
    status: 'RECRUITING',
    createdAt: '2026-12-12T10:00:00+08:00'
  },
  {
    id: 102,
    courseId: 2,
    author: {
      id: 2002,
      nickname: '林一',
      grade: '2024级',
      major: '软件工程',
      skills: ['Vue', 'JavaScript']
    },
    title: '软件工程课设缺前端',
    description:
      '我们做的是校园组队小程序，后端和数据库已经有人负责，想找 1–2 位前端一起把首页、详情和表单做出来。会用 Vue 或小程序都可以，主要是一起把课设做完。',
    capacity: 5,
    memberCount: 4,
    roleRequirements: '前端 2 人，熟悉 Vue 或小程序',
    skills: ['Vue', 'JavaScript', '小程序'],
    timeSlots: ['TUE_EVENING', 'THU_EVENING'],
    location: '线上 + 图书馆',
    deadline: '2026-12-22T23:59:59+08:00',
    expiresAt: '2026-12-30T23:59:59+08:00',
    status: 'RECRUITING',
    createdAt: '2026-12-13T09:30:00+08:00'
  },
  {
    id: 103,
    courseId: 3,
    author: {
      id: 2003,
      nickname: '陈默',
      grade: '2023级',
      major: '网络工程',
      skills: ['Wireshark', 'Linux']
    },
    title: '计算机网络实验组队',
    description:
      '实验课要抓包分析 TCP 三次握手和拥塞控制，想找两位同学一起做。一个人负责抓包和截图，一个人负责写实验报告，大家一起对数据。',
    capacity: 3,
    memberCount: 1,
    roleRequirements: '抓包 1 人，文档 1 人',
    skills: ['Wireshark', '文档'],
    timeSlots: ['FRI_PM', 'SAT_AM'],
    location: '实验楼 402',
    deadline: '2026-12-19T23:59:59+08:00',
    expiresAt: '2026-12-26T23:59:59+08:00',
    status: 'RECRUITING',
    createdAt: '2026-12-11T18:20:00+08:00'
  },
  {
    id: 104,
    courseId: 6,
    author: {
      id: 2004,
      nickname: '李雨桐',
      grade: '2024级',
      major: '软件工程',
      skills: ['Java', 'MySQL']
    },
    title: 'Web 应用开发找全栈',
    description:
      '课程项目做校园活动报名系统，目前后端和数据库已经搭好，想找一位前端/全栈同学一起把页面和联调做完。技术栈 Spring Boot + Vue，时间可以商量。',
    capacity: 4,
    memberCount: 3,
    roleRequirements: '前端/全栈 1 人',
    skills: ['Spring Boot', 'Vue', 'MySQL'],
    timeSlots: ['WED_EVENING', 'SAT_PM'],
    location: '线上',
    deadline: '2026-12-18T23:59:59+08:00',
    expiresAt: '2026-12-25T23:59:59+08:00',
    status: 'PAUSED',
    createdAt: '2026-12-10T20:00:00+08:00'
  }
];

const seekPosts = [
  {
    id: 201,
    targetCourseId: 1,
    author: {
      id: 2004,
      nickname: '李雨桐',
      grade: '2024级',
      major: '软件工程',
      skills: ['Java', 'MySQL']
    },
    title: '想找数据库课设队伍',
    intro:
      '做过两次课程项目，熟悉 Java 和 MySQL，能写后端接口和数据库设计。希望找一支已经在做数据库课设的队伍，时间可以配合。',
    expectedRole: '后端',
    skills: ['Java', 'MySQL'],
    timeSlots: ['MON_EVENING', 'SAT_AM'],
    acceptInvitation: true,
    expiresAt: '2026-12-27T23:59:59+08:00',
    status: 'ACTIVE',
    createdAt: '2026-12-12T14:00:00+08:00'
  },
  {
    id: 202,
    targetCourseId: 2,
    author: {
      id: 2005,
      nickname: '雷凯',
      grade: '2024级',
      major: '软件工程',
      skills: ['Vue', 'JavaScript']
    },
    title: '前端找软件工程队伍',
    intro:
      '会 Vue 和 JavaScript，做过两个小程序页面，想找软件工程课设的队伍做前端。可以负责页面、组件和联调，时间比较灵活。',
    expectedRole: '前端',
    skills: ['Vue', 'JavaScript'],
    timeSlots: ['MON_EVENING', 'WED_EVENING'],
    acceptInvitation: true,
    expiresAt: '2026-12-29T23:59:59+08:00',
    status: 'ACTIVE',
    createdAt: '2026-12-13T11:00:00+08:00'
  },
  {
    id: 203,
    targetCourseId: 6,
    author: {
      id: 2003,
      nickname: '陈默',
      grade: '2023级',
      major: '网络工程',
      skills: ['Spring Boot', 'Vue']
    },
    title: '全栈想找 Web 课设队伍',
    intro:
      '会 Spring Boot 和 Vue，想找 Web 应用开发的队伍一起做课程项目。可以负责后端接口和部分前端页面。',
    expectedRole: '全栈',
    skills: ['Spring Boot', 'Vue'],
    timeSlots: ['TUE_EVENING', 'THU_EVENING'],
    acceptInvitation: false,
    expiresAt: '2026-12-28T23:59:59+08:00',
    status: 'ACTIVE',
    createdAt: '2026-12-11T16:30:00+08:00'
  }
];

const appliedTeamPostIds = new Set();
let nextId = 3000;

function clone(value) {
  return JSON.parse(JSON.stringify(value));
}

function delay() {
  return new Promise(function (resolve) {
    setTimeout(resolve, 220);
  });
}

function getCourse(id) {
  return courses.find(function (c) {
    return c.id === Number(id);
  });
}

function overlapCount(a, b) {
  const listA = a || [];
  const listB = b || [];
  return listA.filter(function (item) {
    return listB.indexOf(item) >= 0;
  }).length;
}

function jaccard(a, b) {
  const listA = a || [];
  const listB = b || [];
  const union = new Set(listA.concat(listB));
  if (union.size === 0) return 0;
  return overlapCount(listA, listB) / union.size;
}

function matchForTeam(post) {
  const course = getCourse(post.courseId);
  const courseScore = course && course.id === currentUser.targetCourseId ? 30 : 0;

  const required = post.skills || [];
  const overlap = required.filter(function (s) {
    return currentUser.skills.indexOf(s) >= 0;
  });
  const skillScore = required.length
    ? Math.round((25 * overlap.length) / required.length)
    : 0;

  const roleText = post.roleRequirements || '';
  const roleScore = /前端|全栈/.test(roleText)
    ? 20
    : overlap.length > 0
    ? 10
    : 0;

  const timeScore = Math.round(15 * jaccard(currentUser.timeSlots, post.timeSlots));
  const overlapTimes = (currentUser.timeSlots || []).filter(function (slot) {
    return (post.timeSlots || []).indexOf(slot) >= 0;
  });

  let gradeScore = 0;
  if (course) {
    const gradeOk = course.targetGrade === currentUser.grade;
    const majorOk = course.targetMajor === currentUser.major;
    gradeScore = gradeOk && majorOk ? 5 : gradeOk || majorOk ? 2 : 0;
  }

  const freshnessScore = 5;
  const score = Math.min(
    100,
    courseScore + skillScore + roleScore + timeScore + gradeScore + freshnessScore
  );

  const facts = [
    {
      code: 'COURSE_SAME',
      weight: courseScore,
      detail: courseScore ? '目标课程相同' : '目标课程不同'
    },
    {
      code: 'SKILL_OVERLAP',
      weight: skillScore,
      detail: required.length
        ? '技能匹配 ' + overlap.length + '/' + required.length
        : '团队未填技能要求'
    },
    {
      code: 'ROLE_MATCH',
      weight: roleScore,
      detail:
        roleScore === 20
          ? '期望角色与团队需求一致'
          : roleScore
          ? '期望角色与团队需求部分匹配'
          : '期望角色暂未匹配'
    },
    {
      code: 'TIME_OVERLAP',
      weight: timeScore,
      detail: !currentUser.timeSlots.length || !(post.timeSlots || []).length
        ? '未提供时间，暂不比较' : overlapTimes.length
        ? '可用时间有 ' + overlapTimes.length + ' 个交集'
        : '可用时间暂无交集'
    },
    {
      code: 'GRADE_MAJOR',
      weight: gradeScore,
      detail:
        gradeScore === 5
          ? '年级/专业与课程目标一致'
          : gradeScore
          ? '年级/专业部分匹配'
          : '年级/专业未匹配'
    },
    {
      code: 'FRESHNESS',
      weight: freshnessScore,
      detail: '帖子较新'
    }
  ];

  const positives = facts.filter(function (f) {
    return f.weight > 0 && f.code !== 'COURSE_SAME' && f.code !== 'GRADE_MAJOR';
  });

  const reason = positives.length
    ? '你们' +
      facts
        .filter(function (f) {
          return f.weight > 0;
        })
        .map(function (f) {
          return f.detail;
        })
        .join('；') +
      '。'
    : '匹配信息还不多，建议先看看课程和技能是否合适。';

  return {
    score: score,
    facts: facts,
    reason: reason,
    reasonSource: 'TEMPLATE',
    source: 'SEEK_POST',
    maxScore: 100
  };
}

function decorateTeam(post) {
  const match = matchForTeam(post);
  return Object.assign({}, clone(post), {
    type: 'TEAM',
    course: clone(getCourse(post.courseId)),
    matchScore: match.score,
    matchSource: match.source,
    matchMax: match.maxScore,
    match: match
  });
}

function decorateSeek(post) {
  return Object.assign({}, clone(post), {
    type: 'SEEK',
    course: clone(getCourse(post.targetCourseId)),
    authorInitial: fmt.avatarText(post.author && post.author.nickname)
  });
}

function textOf(post) {
  // 与后端一致：keyword 只搜标题/课程/角色要求（团队）或期望角色（求组），
  // 不搜简介/自我介绍；技能用 skill 参数过滤
  return [
    post.title,
    post.roleRequirements,
    post.expectedRole,
    getCourse(post.courseId || post.targetCourseId)
      ? getCourse(post.courseId || post.targetCourseId).name
      : ''
  ]
    .filter(Boolean)
    .join(' ')
    .toLowerCase();
}

function listTeamPosts(params) {
  const query = params || {};
  const page = Number(query.page || 1);
  const size = Number(query.size || 10);
  const keyword = String(query.keyword || '').trim().toLowerCase();

  let list = teamPosts.filter(function (post) {
    if (post.status !== 'RECRUITING') return false;
    if (keyword && textOf(post).indexOf(keyword) < 0) return false;
    if (query.courseId && post.courseId !== Number(query.courseId)) return false;
    if (query.skill && (post.skills || []).indexOf(query.skill) < 0) return false;
    if (query.timeSlot && (post.timeSlots || []).indexOf(query.timeSlot) < 0) return false;
    return true;
  });

  list = list.sort(function (a, b) {
    return new Date(b.createdAt) - new Date(a.createdAt);
  });

  const total = list.length;
  const start = (page - 1) * size;
  const items = list.slice(start, start + size).map(decorateTeam);

  return delay().then(function () {
    return {
      items: items,
      page: page,
      size: size,
      total: total,
      hasNext: start + size < total
    };
  });
}

function getTeamPost(id) {
  const post = teamPosts.find(function (p) {
    return p.id === Number(id);
  });
  if (!post) {
    return Promise.reject({ code: 'NOT_FOUND', message: '帖子不存在' });
  }
  const match = matchForTeam(post);
  const isAuthor = post.author.id === currentUser.id;
  const applied = appliedTeamPostIds.has(post.id);
  const canApply =
    post.status === 'RECRUITING' &&
    post.memberCount < post.capacity &&
    new Date(post.deadline).getTime() > Date.now() &&
    !isAuthor &&
    !applied && !accountMock.hasRelationship(post.id);

  return delay().then(function () {
    return Object.assign({}, decorateTeam(post), {
      match: match,
      contactStatus: 'LOCKED',
      isAuthor: isAuthor,
      applied: applied,
      canApply: canApply
    });
  });
}

function listSeekPosts(params) {
  const query = params || {};
  const page = Number(query.page || 1);
  const size = Number(query.size || 10);
  const keyword = String(query.keyword || '').trim().toLowerCase();

  let list = seekPosts.filter(function (post) {
    if (post.status !== 'ACTIVE') return false;
    if (keyword && textOf(post).indexOf(keyword) < 0) return false;
    if (query.courseId && post.targetCourseId !== Number(query.courseId)) {
      return false;
    }
    if (query.skill && (post.skills || []).indexOf(query.skill) < 0) return false;
    if (query.timeSlot && (post.timeSlots || []).indexOf(query.timeSlot) < 0) {
      return false;
    }
    if (
      query.acceptInvitation === true ||
      query.acceptInvitation === 'true'
    ) {
      if (!post.acceptInvitation) return false;
    }
    return true;
  });

  list = list.sort(function (a, b) {
    return new Date(b.createdAt) - new Date(a.createdAt);
  });

  const total = list.length;
  const start = (page - 1) * size;
  const items = list.slice(start, start + size).map(decorateSeek);

  return delay().then(function () {
    return {
      items: items,
      page: page,
      size: size,
      total: total,
      hasNext: start + size < total
    };
  });
}

function getSeekPost(id) {
  const post = seekPosts.find(function (p) {
    return p.id === Number(id);
  });
  if (!post) {
    return Promise.reject({ code: 'NOT_FOUND', message: '帖子不存在' });
  }
  const isAuthor = post.author.id === currentUser.id;
  const canInvite =
    post.status === 'ACTIVE' && post.acceptInvitation && !isAuthor;

  return delay().then(function () {
    return Object.assign({}, decorateSeek(post), {
      isAuthor: isAuthor,
      canInvite: canInvite
    });
  });
}

function getCourses(params) {
  const query = params || {};
  const page = Number(query.page || 1);
  const size = Number(query.size || 50);
  const keyword = String(query.q || '').trim().toLowerCase();

  const list = courses
    .filter(function (c) {
      if (!keyword) return true;
      return (
        String(c.name).toLowerCase().indexOf(keyword) >= 0 ||
        String(c.code).toLowerCase().indexOf(keyword) >= 0
      );
    })
    .sort(function (a, b) {
      return a.id - b.id;
    });

  const total = list.length;
  const start = (page - 1) * size;
  const items = list.slice(start, start + size).map(clone);

  return delay().then(function () {
    return {
      items: items,
      page: page,
      size: size,
      total: total,
      hasNext: start + size < total
    };
  });
}

function createTeamPost(payload) {
  const course = getCourse(payload.courseId);
  const post = {
    id: nextId++,
    courseId: Number(payload.courseId),
    author: clone(currentUser),
    title: payload.title,
    description: payload.description,
    capacity: Number(payload.capacity),
    memberCount: 1,
    roleRequirements: payload.roleRequirements || '',
    skills: payload.skills || [],
    timeSlots: payload.timeSlots || [],
    location: payload.location || '',
    deadline: payload.deadline,
    expiresAt:
      fmt.addDays(fmt.todayStr(), payload.validityDays || 15) +
      'T23:59:59+08:00',
    status: 'RECRUITING',
    createdAt: new Date().toISOString(),
    course: course
  };
  teamPosts.unshift(post);
  return delay().then(function () {
    return decorateTeam(post);
  });
}

function createSeekPost(payload) {
  const course = getCourse(payload.targetCourseId);
  const post = {
    id: nextId++,
    targetCourseId: Number(payload.targetCourseId),
    author: clone(currentUser),
    title: payload.title,
    intro: payload.intro,
    expectedRole: payload.expectedRole,
    skills: payload.skills || [],
    timeSlots: payload.timeSlots || [],
    acceptInvitation: payload.acceptInvitation !== false,
    expiresAt:
      fmt.addDays(fmt.todayStr(), payload.validityDays || 15) +
      'T23:59:59+08:00',
    status: 'ACTIVE',
    createdAt: new Date().toISOString(),
    course: course
  };
  seekPosts.unshift(post);
  return delay().then(function () {
    return decorateSeek(post);
  });
}

function applyToTeam(id, payload) {
  const post = teamPosts.find(function (p) {
    return p.id === Number(id);
  });
  if (!post) {
    return Promise.reject({ code: 'NOT_FOUND', message: '帖子不存在' });
  }
  if (accountMock.hasRelationship(post.id)) {
    return Promise.reject({ code: 'CONFLICT', message: '已有待处理邀请或已加入团队' });
  }
  if (appliedTeamPostIds.has(post.id)) {
    return Promise.reject({
      code: 'DUPLICATE_APPLICATION',
      message: '你已有待处理的申请'
    });
  }
  appliedTeamPostIds.add(post.id);
  accountMock.recordApplication(post, payload);
  return delay().then(function () {
    return {
      id: nextId++,
      teamPostId: post.id,
      status: 'PENDING',
      reason: payload && payload.reason,
      expectedRole: payload && payload.expectedRole
    };
  });
}

function login() {
  return delay().then(function () {
    return {
      accessToken: 'mock-access-token',
      refreshToken: 'mock-refresh-token',
      expiresIn: 7200,
      user: clone(currentUser)
    };
  });
}

function getMe() {
  return delay().then(function () {
    return clone(currentUser);
  });
}

function polishIntro(text) {
  const base = String(text || '')
    .trim()
    .replace(/[。.!！]$/, '');
  const suggestion =
    base +
    '。希望能加入一支认真做课设的队伍，我可以负责前端页面和联调，时间可以配合团队安排。';
  return delay().then(function () {
    return {
      suggestion: suggestion,
      status: 'READY',
      source: 'MOCK'
    };
  });
}

function getMyPosts(params) {
  const query = params || {};
  const page = Number(query.page || 1);
  const size = Number(query.size || 20);
  const all = [];

  teamPosts
    .filter(function (post) {
      return post.author && post.author.id === currentUser.id;
    })
    .forEach(function (post) {
      all.push(decorateTeam(post));
    });
  seekPosts
    .filter(function (post) {
      return post.author && post.author.id === currentUser.id;
    })
    .forEach(function (post) {
      all.push(decorateSeek(post));
    });

  all.sort(function (a, b) {
    return new Date(b.createdAt) - new Date(a.createdAt);
  });

  const total = all.length;
  const start = (page - 1) * size;
  const items = all.slice(start, start + size);

  return delay().then(function () {
    return {
      items: items,
      page: page,
      size: size,
      total: total,
      hasNext: start + size < total
    };
  });
}

function getNotificationSettings() {
  return Promise.resolve([]);
}

function subscribeNotifications() {
  return Promise.resolve([]);
}

function getContacts(teamPostId) {
  return delay().then(function () {
    return {
      teamPostId: teamPostId,
      contactStatus: 'LOCKED',
      members: []
    };
  });
}

module.exports = {
  courses: courses,
  currentUser: currentUser,
  listTeamPosts: listTeamPosts,
  getTeamPost: getTeamPost,
  listSeekPosts: listSeekPosts,
  getSeekPost: getSeekPost,
  getCourses: getCourses,
  createTeamPost: createTeamPost,
  createSeekPost: createSeekPost,
  applyToTeam: applyToTeam,
  login: login,
  getMe: getMe,
  polishIntro: polishIntro,
  getMyPosts: getMyPosts,
  getNotificationSettings: getNotificationSettings,
  subscribeNotifications: subscribeNotifications,
  getContacts: getContacts
};

const accountMock = require('./account-mock')(currentUser, teamPosts, seekPosts, courses, fmt);
module.exports.account = accountMock.account;
module.exports.importCourses = accountMock.importCourses;
