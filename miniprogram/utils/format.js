const STATUS_TEXT = {
  RECRUITING: '招募中',
  PAUSED: '已暂停',
  FILLED: '已找到',
  CLOSED: '已关闭',
  EXPIRED: '已过期',
  ACTIVE: '找团队中'
};

const STATUS_CLASS = {
  RECRUITING: 'recruiting',
  PAUSED: 'paused',
  FILLED: 'filled',
  CLOSED: 'closed',
  EXPIRED: 'expired',
  ACTIVE: 'active'
};

const TIME_SLOT_LABELS = {
  MON_AM: '周一上午',
  MON_PM: '周一下午',
  MON_EVENING: '周一晚上',
  TUE_AM: '周二上午',
  TUE_PM: '周二下午',
  TUE_EVENING: '周二晚上',
  WED_AM: '周三上午',
  WED_PM: '周三下午',
  WED_EVENING: '周三晚上',
  THU_AM: '周四上午',
  THU_PM: '周四下午',
  THU_EVENING: '周四晚上',
  FRI_AM: '周五上午',
  FRI_PM: '周五下午',
  FRI_EVENING: '周五晚上',
  SAT_AM: '周六上午',
  SAT_PM: '周六下午',
  SAT_EVENING: '周六晚上',
  SUN_AM: '周日上午',
  SUN_PM: '周日下午',
  SUN_EVENING: '周日晚上'
};

function pad2(n) {
  return n < 10 ? '0' + n : '' + n;
}

function parseDate(value) {
  if (!value) return null;
  if (value instanceof Date) return value;
  if (/(Z|[+-]\d{2}:?\d{2})$/i.test(String(value))) {
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? null : date;
  }
  const m = String(value).match(
    /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/
  );
  if (m) {
    return new Date(
      Number(m[1]),
      Number(m[2]) - 1,
      Number(m[3]),
      Number(m[4]),
      Number(m[5])
    );
  }
  const d = new Date(value);
  return isNaN(d.getTime()) ? null : d;
}

function dateText(value) {
  const d = parseDate(value);
  if (!d) return '时间待定';
  const year = d.getFullYear() === new Date().getFullYear() ? '' : d.getFullYear() + '-';
  return year + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
}

function dateTime(value) {
  const d = parseDate(value);
  if (!d) return '时间待定';
  return dateText(d) + ' ' + pad2(d.getHours()) + ':' + pad2(d.getMinutes());
}

function daysUntil(value) {
  const d = parseDate(value);
  if (!d) return null;
  return Math.ceil((d.getTime() - Date.now()) / 86400000);
}

function deadlineText(value) {
  const days = daysUntil(value);
  if (days === null) return '时间待定';
  if (days < 0) return '已截止';
  if (days === 0) return '今天截止';
  if (days === 1) return '明天截止';
  return '剩 ' + days + ' 天';
}

function expireText(value) {
  const days = daysUntil(value);
  if (days !== null && days < 0) return '已过期';
  return dateText(value) + ' 到期';
}

function statusText(status) {
  return STATUS_TEXT[status] || status || '未知';
}

function statusClass(status) {
  return STATUS_CLASS[status] || 'closed';
}

function timeSlotText(slots, max) {
  if (!slots || slots.length === 0) return '时间待定';
  const limit = max || 2;
  const labels = slots.map(function (s) {
    return TIME_SLOT_LABELS[s] || s;
  });
  if (labels.length <= limit) return labels.join('、');
  return labels.slice(0, limit).join('、') + ' 等 ' + labels.length + ' 个时段';
}

function timeSlotFullText(slots) {
  if (!slots || slots.length === 0) return '时间待定';
  return slots
    .map(function (s) {
      return TIME_SLOT_LABELS[s] || s;
    })
    .join('、');
}

function avatarText(name) {
  if (!name) return '?';
  return String(name).trim().charAt(0).toUpperCase();
}

function courseText(course) {
  if (!course) return '课程待定';
  return course.name || course.code || '课程待定';
}

function skillText(skills) {
  if (!skills || skills.length === 0) return '技能待补充';
  return skills.join(' · ');
}

function todayStr() {
  const d = new Date();
  return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
}

function addDays(dateStr, days) {
  const base = parseDate(dateStr + 'T00:00:00');
  if (!base) return todayStr();
  base.setDate(base.getDate() + Number(days || 0));
  return (
    base.getFullYear() +
    '-' +
    pad2(base.getMonth() + 1) +
    '-' +
    pad2(base.getDate())
  );
}

function maxDateStr(days) {
  return addDays(todayStr(), days || 30);
}

function deadlineToIso(dateStr) {
  return dateStr + 'T23:59:59+08:00';
}

module.exports = {
  STATUS_TEXT: STATUS_TEXT,
  STATUS_CLASS: STATUS_CLASS,
  TIME_SLOT_LABELS: TIME_SLOT_LABELS,
  parseDate: parseDate,
  dateText: dateText,
  dateTime,
  daysUntil: daysUntil,
  deadlineText: deadlineText,
  expireText: expireText,
  statusText: statusText,
  statusClass: statusClass,
  timeSlotText: timeSlotText,
  timeSlotFullText: timeSlotFullText,
  avatarText: avatarText,
  courseText: courseText,
  skillText: skillText,
  todayStr: todayStr,
  addDays: addDays,
  maxDateStr: maxDateStr,
  deadlineToIso: deadlineToIso
};
