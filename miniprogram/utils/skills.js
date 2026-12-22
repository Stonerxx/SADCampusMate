// 只拆新输入。已保存的标签即使包含标点也不再解析。
function parseSkills(input) {
  const result = [];
  let word = '';
  let close = '';
  const push = () => {
    if (word.trim()) result.push(word.trim());
    word = '';
  };
  for (const char of input) {
    if (close) {
      if (char === close) close = '';
      else word += char;
    } else if (!word.trim() && (char === '"' || char === '“')) {
      close = char === '“' ? '”' : '"';
    } else if (/[,，、。;；\s]/.test(char)) push();
    else word += char;
  }
  if (close) throw new Error('请补齐引号，或选择整项添加');
  push();
  return result;
}

function mergeSkills(saved, input, literal = false) {
  const added = literal ? [input.trim()] : parseSkills(input);
  const skills = [...new Set(saved.concat(added).filter(Boolean))];
  if (skills.length > 10) throw new Error('最多添加 10 项技能');
  if (skills.some(s => s.length > 20 || /[\r\n]/.test(s))) throw new Error('单项技能限一行、最多 20 字');
  return skills;
}
module.exports = { parseSkills, mergeSkills };
