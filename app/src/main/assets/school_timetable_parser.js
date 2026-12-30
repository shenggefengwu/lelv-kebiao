/*
 * 乐律管家 · 教务课表解析器（强智 jsxsd / xskb_list.do）
 *
 * 运行位置：已登录的教务课表 WebView 页面里，由 SchoolImportActivity 通过
 * evaluateJavascript 注入。脚本只读取当前页面 DOM，不发起网络请求、不改页面、
 * 不读取账号密码，返回一个 JSON 字符串给原生层。
 *
 * 适配的典型结构（广东财经大学等强智 jsxsd 学校）：
 *   <table id="kbtable">
 *     <tr><td>节次</td><td>星期一</td>…<td>星期日</td></tr>
 *     <tr>
 *       <td>第一大节</td>
 *       <td><div id="…-3-2" class="kbcontent">
 *             线性代数与解析几何A<br>
 *             <font title="老师">廉春波</font><br>
 *             <font title="周次">4-18(周)</font><br>
 *             <font title="节次">[0102节]</font><br>
 *             <font title="教室">21B 502中</font>
 *           </div></td>
 *     </tr>
 *   </table>
 *
 * 同时兼容：rowspan/colspan、一个格子多门课、font title="周次(节次)"、
 * 课程代码单独一行、无表头时按列推断、无表格但有 .kbcontent 的页面。
 */
(function () {
  'use strict';

  var out = {
    ok: false,
    code: 'error',
    message: '',
    url: location.href,
    title: document.title || '',
    semester: '',
    tableFound: false,
    rowCount: 0,
    blockCount: 0,
    dayColumns: [],
    courses: [],
    warnings: [],
    diagnostics: []
  };

  function clean(value) {
    return String(value == null ? '' : value)
      .replace(/\u00a0/g, ' ')
      .replace(/[ \t\r\f\v]+/g, ' ')
      .replace(/\n{2,}/g, '\n')
      .trim();
  }

  function oneLine(value) {
    return clean(value).replace(/\s+/g, ' ');
  }

  function dayNumber(ch) {
    if (ch === '一' || ch === '1') return 1;
    if (ch === '二' || ch === '2') return 2;
    if (ch === '三' || ch === '3') return 3;
    if (ch === '四' || ch === '4') return 4;
    if (ch === '五' || ch === '5') return 5;
    if (ch === '六' || ch === '6') return 6;
    if (ch === '日' || ch === '天' || ch === '7') return 7;
    return 0;
  }

  function parseDay(text) {
    var s = oneLine(text);
    if (!s || s.length > 16) return 0;
    var m = s.match(/(?:星期|周|礼拜)\s*([一二三四五六日天1-7])/);
    if (m) return dayNumber(m[1]);
    if (/^[一二三四五六日天]$/.test(s)) return dayNumber(s);
    if (/^[1-7]$/.test(s)) return parseInt(s, 10);
    return 0;
  }

  function chineseNumber(ch) {
    var map = { '一': 1, '二': 2, '三': 3, '四': 4, '五': 5, '六': 6, '七': 7, '八': 8, '九': 9, '十': 10 };
    return map[ch] || 0;
  }

  /** 把“十一 / 十二 / 十”解析成 11 / 12 / 10；单个汉字仍走 chineseNumber。 */
  function chineseNumberValue(raw) {
    var s = oneLine(raw).replace(/\s+/g, '');
    if (!s) return 0;
    if (/^\d+$/.test(s)) return parseInt(s, 10);
    var ten = s.indexOf('十');
    if (ten >= 0) {
      var before = s.slice(0, ten);
      var after = s.slice(ten + 1);
      var tens = before ? chineseNumber(before.charAt(before.length - 1)) : 1;
      var ones = after ? chineseNumber(after.charAt(0)) : 0;
      return tens * 10 + ones;
    }
    return chineseNumber(s.charAt(0));
  }

  /** “第一二节 / 第三四节 / 第十一十二节”这种中文节次标签。 */
  function chinesePeriodsFromLabel(text) {
    var s = oneLine(text)
      .replace(/\s+/g, '')
      .replace(/^第/, '')
      .replace(/节.*$/, '');
    if (!s || !/^[一二三四五六七八九十]+$/.test(s)) return null;
    var parts = s.match(/十[一二三四五六七八九]?|[一二三四五六七八九]/g) || [];
    var values = [];
    for (var i = 0; i < parts.length; i++) {
      var value = chineseNumberValue(parts[i]);
      if (value >= 1 && value <= 20) values.push(value);
    }
    if (!values.length) return null;
    return [Math.min.apply(null, values), Math.max.apply(null, values)];
  }

  // ---------- 0. 登录页判断（只认真正的登录表单，避免把菜单文字误判） ----------
  var loginUser = document.querySelector(
    'input[name="USERNAME"], input[name="userAccount"], input#xh'
  );
  var loginPassword = document.querySelector(
    'input[name="PASSWORD"], input[name="userPassword"], input[type="password"]'
  );
  if (loginUser && loginPassword) {
    out.code = 'login';
    out.message = '当前还是教务登录页。请先输入学号和密码，输完验证码登录。';
    return JSON.stringify(out);
  }

  // ---------- 1. 定位课表表格 ----------
  var table = document.querySelector('#kbtable');
  if (table && table.tagName !== 'TABLE') {
    table = table.querySelector('table') || table;
  }
  if (!table || table.tagName !== 'TABLE') {
    var allTables = document.querySelectorAll('table');
    for (var ti = 0; ti < allTables.length; ti++) {
      if (allTables[ti].querySelector('[class*="kbcontent"]')) {
        table = allTables[ti];
        break;
      }
    }
  }
  var tableFound = !!(table && table.tagName === 'TABLE');
  out.tableFound = tableFound;
  out.blockCount = document.querySelectorAll('[class*="kbcontent"]').length;

  if (!tableFound) {
    // 少数新版页面不再用 table，只剩 .kbcontent。若每块都带节次 font，仍可救回。
    var loose = parseLooseBlocks();
    if (loose.length) {
      out.courses = loose;
      out.ok = true;
      out.code = 'ok';
      out.semester = findSemester();
      out.warnings.push('页面没有课表表格，已按课程块和课程编号还原，请核对星期与节次。');
      out.message = '已读取 ' + loose.length + ' 门课程';
      return JSON.stringify(out);
    }
    out.code = 'no_table';
    out.message = '当前页面没有找到课表表格。请先在网页里打开「我的课表 / 学期理论课表」，选好学年学期并点查询，再点「读取课表」。';
    out.diagnostics.push('title=' + out.title);
    out.diagnostics.push('blocks=' + out.blockCount);
    return JSON.stringify(out);
  }

  // ---------- 2. 把表格还原成二维网格（处理 rowspan / colspan） ----------
  var rows = table.rows || [];
  out.rowCount = rows.length;
  var grid = [];
  for (var r = 0; r < rows.length; r++) {
    if (!grid[r]) grid[r] = [];
    var cells = rows[r].cells || [];
    var col = 0;
    for (var ci = 0; ci < cells.length; ci++) {
      while (grid[r][col]) col++;
      var cell = cells[ci];
      var rowSpan = Math.max(1, cell.rowSpan || 1);
      var colSpan = Math.max(1, cell.colSpan || 1);
      for (var dr = 0; dr < rowSpan && r + dr < rows.length; dr++) {
        if (!grid[r + dr]) grid[r + dr] = [];
        for (var dc = 0; dc < colSpan; dc++) {
          grid[r + dr][col + dc] = { cell: cell, origin: dr === 0 && dc === 0 };
        }
      }
      col += colSpan;
    }
  }

  // ---------- 3. 星期列映射 ----------
  var dayCols = {};
  var bestDayCount = 0;
  var scanRows = Math.min(grid.length, 8);
  for (var hr = 0; hr < scanRows; hr++) {
    if (!grid[hr]) continue;
    var map = {};
    var count = 0;
    for (var hc = 0; hc < grid[hr].length; hc++) {
      var head = grid[hr][hc];
      if (!head || !head.origin) continue;
      var day = parseDay(head.cell.innerText || head.cell.textContent);
      if (!day) continue;
      var span = Math.max(1, head.cell.colSpan || 1);
      for (var k = 0; k < span; k++) {
        map[hc + k] = day;
        count++;
      }
    }
    if (count > bestDayCount) {
      bestDayCount = count;
      dayCols = map;
    }
  }
  out.dayColumns = Object.keys(dayCols)
    .map(Number)
    .sort(function (a, b) { return a - b; })
    .map(function (c) { return dayCols[c]; });

  // 3.1 表头没有星期（或只有“一、二、三”）时按列数/内容列兜底
  if (bestDayCount < 3) {
    dayCols = {};
    var contentCols = {};
    for (var rr = 0; rr < grid.length; rr++) {
      for (var cc = 0; cc < grid[rr].length; cc++) {
        var g = grid[rr][cc];
        if (g && g.origin && g.cell.querySelector && g.cell.querySelector('[class*="kbcontent"]')) {
          contentCols[cc] = true;
        }
      }
    }
    var cols = Object.keys(contentCols).map(Number).sort(function (a, b) { return a - b; });
    if (cols.length >= 7) {
      for (var d7 = 0; d7 < 7; d7++) dayCols[cols[0] + d7] = d7 + 1;
    } else if (cols.length === 5) {
      for (var d5 = 0; d5 < 5; d5++) dayCols[cols[0] + d5] = d5 + 1;
    } else if (grid[0]) {
      var width = grid[0].length;
      if (width === 8) {
        for (var d8 = 1; d8 <= 7; d8++) dayCols[d8] = d8;
      } else if (width === 7) {
        for (var d77 = 0; d77 < 7; d77++) dayCols[d77] = d77 + 1;
      }
    }
    if (Object.keys(dayCols).length) {
      out.warnings.push('表头没有读到星期，已按列顺序推断为周一至周日。');
    }
  }

  // ---------- 4. 节次解析 ----------
  function periodsFromLabel(text) {
    var s = oneLine(text).replace(/[（）()]/g, ' ');
    if (!s || s.length > 48) return null;
    var big = s.match(/第\s*([一二三四五六七八九十])\s*大节/);
    if (big) {
      var n = chineseNumber(big[1]);
      if (n >= 1) return [n * 2 - 1, n * 2];
    }
    var chinese = chinesePeriodsFromLabel(s);
    if (chinese) return chinese;
    var range = s.match(/(\d{1,2})\s*[-~—–至到]\s*(\d{1,2})/);
    if (range) {
      var a = parseInt(range[1], 10);
      var b = parseInt(range[2], 10);
      if (a >= 1 && b >= a && b <= 20) return [a, b];
    }
    var four = s.match(/(\d{4})\s*节/);
    if (four) {
      var f = parseInt(four[1].slice(0, 2), 10);
      var e = parseInt(four[1].slice(2, 4), 10);
      if (f >= 1 && e >= f && e <= 20) return [f, e];
    }
    var comma = s.match(/^(\d{1,2})\s*[,，、]\s*(\d{1,2})$/);
    if (comma) {
      var ca = parseInt(comma[1], 10);
      var cb = parseInt(comma[2], 10);
      if (ca >= 1 && cb >= ca && cb <= 20) return [ca, cb];
    }
    var single = s.match(/(?:第\s*)?(\d{1,2})\s*节/);
    if (single) {
      var v = parseInt(single[1], 10);
      if (v >= 1 && v <= 20) return [v, v];
    }
    if (/^\d{1,2}$/.test(s)) {
      var only = parseInt(s, 10);
      if (only >= 1 && only <= 20) return [only, only];
    }
    return null;
  }

  /**
   * 从 “[01-02-03]节 / [0102节] / [1-3节] / [1,3节] / 第1-3节” 里取节次。
   *
   * 广财强智的真实课表里，节次常常只是格子里的普通文本，并不包在
   * <font title="节次"> 里；而且三节连上的课会写成 [01-02-03]，旧实现只取到
   * 前两个数字，导致第一二节 / 第三四节各落一门，最后变成四节。
   */
  function sectionsFromText(text) {
    var raw = oneLine(text);
    if (!raw) return null;
    var bracket = raw.match(/[\[【]([^\]】]+)[\]】]/);
    var candidate = bracket ? bracket[1] : raw;
    candidate = candidate.replace(/节/g, ' ').trim();
    if (!candidate) return null;

    // 1) 1-3 / 01-02-03 / 05-06-07
    var range = candidate.match(/(\d{1,2})\s*[-~—–至到]\s*(\d{1,2})(?:\s*[-~—–至到]\s*(\d{1,2}))?/);
    if (range) {
      var vals = [parseInt(range[1], 10), parseInt(range[2], 10)];
      if (range[3]) vals.push(parseInt(range[3], 10));
      var validRange = true;
      for (var vi = 0; vi < vals.length; vi++) {
        if (!(vals[vi] >= 1 && vals[vi] <= 20)) validRange = false;
      }
      if (validRange) {
        return [Math.min.apply(null, vals), Math.max.apply(null, vals)];
      }
    }

    // 2) 1,3 / 1,3,5（逗号分隔）
    var comma = candidate.match(/\d{1,2}(?:\s*[,，、]\s*\d{1,2})+/);
    if (comma) {
      var commaNums = (comma[0].match(/\d{1,2}/g) || [])
        .map(function (v) { return parseInt(v, 10); })
        .filter(function (v) { return v >= 1 && v <= 20; });
      if (commaNums.length) {
        return [Math.min.apply(null, commaNums), Math.max.apply(null, commaNums)];
      }
    }

    // 3) 0102 / 010203（强智常见四位/六位压缩写法）
    var digits = candidate.replace(/[^\d]/g, '');
    if (digits.length >= 2) {
      var nums = [];
      if (digits.length % 2 === 0) {
        for (var di = 0; di < digits.length; di += 2) {
          nums.push(parseInt(digits.slice(di, di + 2), 10));
        }
      } else {
        nums = digits.split('').map(function (ch) { return parseInt(ch, 10); });
      }
      nums = nums.filter(function (v) { return v >= 1 && v <= 20; });
      if (nums.length) {
        return [Math.min.apply(null, nums), Math.max.apply(null, nums)];
      }
    }

    // 3) 单独一个“第 3 节”
    var single = candidate.match(/(?:第\s*)?(\d{1,2})/);
    if (single) {
      var one = parseInt(single[1], 10);
      if (one >= 1 && one <= 20) return [one, one];
    }
    return null;
  }

  /** 判断一行是不是纯节次行，避免把课名/周次当成节次。 */
  function looksLikeSectionLine(line) {
    var s = oneLine(line);
    if (!s || s.indexOf('节') < 0) return false;
    if (/周次|周数|老师|教师|教室|地点|场地/.test(s)) return false;
    var withoutLabel = s.replace(/[第节]/g, '');
    if (/[\u4e00-\u9fa5]/.test(withoutLabel)) return false;
    return /[\[【]?\s*\d{1,2}(?:\s*[-~—–,，、]\s*\d{1,2}){1,3}\s*[\]】]?\s*节/.test(s) ||
      /[\[【]\s*\d{4,6}\s*[\]】]\s*节/.test(s);
  }

  // ---------- 5. 课程块字段 ----------
  function isCourseCode(text) {
    return /^[A-Za-z0-9][A-Za-z0-9._\-\/]{4,}$/.test(text) && /[0-9_\-]/.test(text);
  }

  /**
   * 把一个课程块拆成带元信息标记的文本行。
   * <font title="老师">黄元南讲师</font> 会变成 \u0001老师\u0002黄元南讲师\u0001，
   * 这样后续既能按课程分段，又不会把老师/周次/教室混进课名。
   */
  function textLinesFromHtml(block) {
    var clone = block.cloneNode(true);
    var metas = clone.querySelectorAll('font[title], span[title]');
    for (var i = metas.length - 1; i >= 0; i--) {
      var el = metas[i];
      var title = String(el.getAttribute('title') || '').trim();
      var value = oneLine(el.textContent || '');
      var marker = document.createTextNode('\n\u0001' + title + '\u0002' + value + '\u0001\n');
      if (el.parentNode) el.parentNode.replaceChild(marker, el);
    }
    var html = clone.innerHTML
      .replace(/<br\b[^>]*\/?>/gi, '\n')
      .replace(/<\/(div|p|li|tr|td)>/gi, '\n');
    var tmp = document.createElement('div');
    tmp.innerHTML = html;
    return String(tmp.textContent || '')
      .replace(/\u00a0/g, ' ')
      .split(/\n+/)
      .map(oneLine)
      .filter(Boolean);
  }

  /**
   * 强智一个 td 里可能用“----------------------”把同一时段的多门课/多个教室
   * 分开。旧实现把整个 td 当成一门课，导致课名拼成一长串、周次和教室只取第一段。
   */
  function splitCourseSegments(container) {
    var lines = textLinesFromHtml(container);
    var segments = [];
    var current = newSegment();

    function newSegment() {
      return { nameLines: [], teacher: '', weeks: '', room: '', section: '', rawLines: [] };
    }

    function flush() {
      if (current.nameLines.length || current.teacher || current.weeks ||
          current.room || current.section) {
        current.rawLines = current.nameLines.concat(
          [current.teacher, current.weeks, current.room, current.section]
        ).filter(Boolean);
        segments.push(current);
      }
      current = newSegment();
    }

    for (var i = 0; i < lines.length; i++) {
      var line = lines[i];
      if (/^[-—–_=]{3,}$/.test(line)) {
        flush();
        continue;
      }
      var marker = line.match(/^\u0001([^\u0002]*)\u0002([\s\S]*)\u0001$/);
      if (marker) {
        var title = marker[1].trim();
        var value = markerValue(title, marker[2]);
        if (/周次|周数|上课周|week/i.test(title)) {
          current.weeks = value;
        } else if (/老师|教师|teacher/i.test(title)) {
          current.teacher = value;
        } else if (/教室|地点|场地|classroom|room|place|class/i.test(title)) {
          current.room = value;
        } else if (/节次|section/i.test(title)) {
          current.section = value;
        } else {
          current.nameLines.push(value);
        }
        continue;
      }
      if (looksLikeSectionLine(line)) {
        if (!current.section) current.section = line;
        continue;
      }
      current.nameLines.push(line);
    }
    flush();
    return segments;
  }

  function nameFromLines(lines) {
    var cleaned = [];
    for (var i = 0; i < lines.length; i++) {
      var line = oneLine(lines[i]);
      if (!line || line.charAt(0) === '\u0001') continue;
      if (/^[-—–_=]{3,}$/.test(line)) continue;
      if (looksLikeSectionLine(line) && !/[\u4e00-\u9fa5]/.test(line.replace(/[第节]/g, ''))) continue;
      cleaned.push(line);
    }
    var name = cleaned[0] || '';
    // 强智常见：第一行是课程代码/教学班代码，第二行才是课程名
    if (cleaned.length > 1 && isCourseCode(name) && !/[\u4e00-\u9fa5]/.test(name)) {
      name = cleaned[1];
    }
    // 同行的代码前缀，例如 “19040172b-1 SQL Server开发”“B03001-1 数据结构”
    var prefix = name.match(/^([A-Za-z0-9._-]{6,})\s+(.+)$/);
    if (prefix && /[0-9]/.test(prefix[1]) && /[A-Za-z_-]/.test(prefix[1]) &&
        /[\u4e00-\u9fa5]/.test(prefix[2])) {
      name = prefix[2];
    }
    // 节次有时和课名挤在同一行，例如 “算法分析与设计[01-02-03]节”
    name = name.replace(/\s*[\[【]?\s*\d{1,2}(?:\s*[-~—–,，、]\s*\d{1,2}){0,3}\s*[\]】]?\s*节\s*$/, '');
    if (/-{3,}/.test(name)) name = name.split(/-{3,}/)[0];
    name = name.replace(/^[*#·•\-\s]+/, '').replace(/[*#\s]+$/, '');
    return oneLine(name);
  }

  function blockName(block) {
    var name = nameFromLines(textLinesFromHtml(block));
    if (!name) name = oneLine(block.getAttribute('title') || '');
    return name;
  }

  /**
   * 少数模板把值只写在 title="周次=4-18(周)" 里，页面文字只有“周次”。
   * 课程分段时也要按同样规则取值，否则老师/教室会变成空字符串。
   */
  function markerValue(title, text) {
    var value = oneLine(text);
    if (!value || /^(老师|教师|周次|周数|上课周|节次|教室|地点|场地|teacher|week|section|classroom|room|place|class)$/i.test(value)) {
      var sep = String(title || '').search(/[=:：]/);
      if (sep >= 0) {
        var fromTitle = oneLine(String(title).slice(sep + 1));
        if (fromTitle) value = fromTitle;
      }
    }
    return value;
  }

  /**
   * 有些强智版本把课名单独放在前一个 div.kbcontent1 里，详情放在 div.kbcontent 里。
   * 详情块自己没有课名时，向前找同一个单元格里的课名块。
   */
  function nameFromNeighbor(block) {
    var node = block.previousElementSibling;
    while (node) {
      if (/kbcontent/i.test(String(node.className || ''))) {
        var n = blockName(node);
        if (n && !/^[\d\s,，、\-]+$/.test(n)) return n;
      }
      node = node.previousElementSibling;
    }
    var parent = block.parentElement;
    if (parent && parent.children) {
      for (var i = 0; i < parent.children.length; i++) {
        var kid = parent.children[i];
        if (kid === block) break;
        if (/kbcontent/i.test(String(kid.className || ''))) {
          var n2 = blockName(kid);
          if (n2 && !/^[\d\s,，、\-]+$/.test(n2)) return n2;
        }
      }
    }
    return '';
  }

  function fontValue(block, includes, excludes) {
    var fonts = block.querySelectorAll('font[title], span[title]');
    for (var i = 0; i < fonts.length; i++) {
      var title = fonts[i].getAttribute('title') || '';
      var skip = false;
      if (excludes) {
        for (var e = 0; e < excludes.length; e++) {
          if (excludes[e].test(title)) { skip = true; break; }
        }
      }
      if (skip) continue;
      for (var p = 0; p < includes.length; p++) {
        if (includes[p].test(title)) {
          var text = oneLine(fonts[i].textContent || '');
          // 少数模板把值只放在 title="周次=4-18(周)" 里，页面文字只有“周次”。
          if (!text || /^(老师|教师|周次|周数|上课周|节次|教室|地点|场地|teacher|week|section|classroom|room|place|class)$/i.test(text)) {
            var sep = title.search(/[=:：]/);
            if (sep >= 0) {
              var fromTitle = oneLine(title.slice(sep + 1));
              if (fromTitle) text = fromTitle;
            }
          }
          return text;
        }
      }
    }
    return '';
  }

  function weeksFromText(text) {
    var t = oneLine(text);
    var m = t.match(/(\d{1,2}(?:\s*[-~—–至到]\s*\d{1,2})?(?:\s*[,，、]\s*\d{1,2})*)\s*\(?\s*周\s*\)?/);
    return m ? oneLine(m[0]) : '';
  }

  function weeksFromBlock(block) {
    var byFont = fontValue(block, [/周次/, /周数/, /上课周/, /week/i]);
    if (byFont) return byFont;
    return weeksFromText(block.textContent || '');
  }

  function roomFromText(text) {
    var s = oneLine(text);
    var labelled = s.match(/(?:教室|地点|场地)[:：]?\s*([^\s,，;；]{2,40})/);
    if (labelled) return labelled[1];
    var building = s.match(/([^\s,，;；]{2,40}(?:楼|教室|机房|实验室|场|馆|中心)[^\s,，;；]{0,20})/);
    return building ? building[1] : '';
  }

  var seen = {};
  var courses = [];
  var inferredRows = 0;
  var dataRowIndex = 0;

  /**
   * 一个 td 里优先取真正的详情块 .kbcontent；只有它时才退回 .kbcontent1。
   * 两者在广财页面上是同一份数据的“无老师版 / 有老师版”，同时处理会重复。
   */
  function courseContainers(root) {
    var all = root.querySelectorAll ? root.querySelectorAll('[class*="kbcontent"]') : [];
    var exact = [];
    for (var i = 0; i < all.length; i++) {
      var cls = ' ' + String(all[i].className || '') + ' ';
      if (/(^|\s)kbcontent(\s|$)/.test(cls)) exact.push(all[i]);
    }
    return exact.length ? exact : Array.prototype.slice.call(all);
  }

  function pushCourseInfo(info, day, sections, fallbackLabel) {
    if (!info || !day) return;
    var name = oneLine(info.name || '');
    var teacher = oneLine(info.teacher || '');
    if (!name || (teacher && name === teacher)) return;
    if (/^(无|空|没有|未安排|暂无|午休|晚饭|课间|休息)$/.test(name)) return;

    var useSections = sections || fallbackLabel;
    if (!useSections) {
      out.warnings.push('有一门课没读到节次：' + name);
      return;
    }
    var start = useSections[0];
    var end = useSections[1];
    if (!start || !end || end < start) return;

    var room = oneLine(info.room || roomFromText(info.rawText || ''));
    var weeks = oneLine(info.weeks || weeksFromText(info.rawText || ''));
    var key = [day, start, end, name, room, weeks].join('|');
    if (seen[key]) return;
    seen[key] = true;
    courses.push({
      name: name,
      teacher: teacher,
      room: room,
      day: day,
      start: start,
      end: end,
      weeks: weeks
    });
  }

  function pushCourse(block, day, sections, fallbackLabel) {
    if (!block || !day) return;
    var teacher = fontValue(block, [/老师/, /教师/, /teacher/i], null);
    var name = blockName(block);
    if (!name || (teacher && name === teacher)) {
      var sibling = nameFromNeighbor(block);
      if (sibling) name = sibling;
    }
    if (!name) return;
    // 单独的课名块（kbcontent1）没有节次，真正的详情在紧邻的 kbcontent 里，不当成一门课。
    if (!sections) {
      var next = block.nextElementSibling;
      while (next) {
        if (/kbcontent/i.test(String(next.className || '')) &&
            fontValue(next, [/节次/, /section/i], [/周次/, /周数/, /week/i])) {
          return;
        }
        next = next.nextElementSibling;
      }
    }
    pushCourseInfo({
      name: name,
      teacher: teacher,
      room: fontValue(block, [/教室/, /地点/, /场地/, /classroom/i, /room/i, /place/i], null),
      weeks: weeksFromBlock(block),
      rawText: block.textContent || ''
    }, day, sections, fallbackLabel);
  }

  for (var r2 = 0; r2 < grid.length; r2++) {
    if (!grid[r2]) continue;

    // 行的节次：找第一个不属于星期列的表头/标签单元格
    var rowPeriod = null;
    var rowLabel = '';
    for (var c2 = 0; c2 < grid[r2].length; c2++) {
      var g2 = grid[r2][c2];
      if (!g2 || !g2.origin) continue;
      if (dayCols[c2]) continue;
      rowLabel = oneLine(g2.cell.innerText || g2.cell.textContent);
      if (!rowLabel) continue;
      rowPeriod = periodsFromLabel(rowLabel);
      if (rowPeriod) break;
    }

    var rowHasCourse = false;
    for (var c3 = 0; c3 < grid[r2].length; c3++) {
      var g3 = grid[r2][c3];
      if (g3 && g3.origin && dayCols[c3] && g3.cell.querySelector &&
          g3.cell.querySelector('[class*="kbcontent"]')) {
        rowHasCourse = true;
        break;
      }
    }
    if (!rowHasCourse) continue;

    dataRowIndex++;
    var fallbackPeriod = rowPeriod || [dataRowIndex * 2 - 1, dataRowIndex * 2];
    if (!rowPeriod) inferredRows++;

    for (var c4 = 0; c4 < grid[r2].length; c4++) {
      var g4 = grid[r2][c4];
      if (!g4 || !g4.origin) continue;
      var day = dayCols[c4];
      if (!day) continue;
      var containers = g4.cell.querySelectorAll ? courseContainers(g4.cell) : [];
      for (var bi = 0; bi < containers.length; bi++) {
        var container = containers[bi];
        var segments = splitCourseSegments(container);
        if (!segments.length) {
          // 兼容老页面：没有分段标记时继续按整个块处理。
          pushCourse(container, day, null, fallbackPeriod);
          continue;
        }
        for (var si = 0; si < segments.length; si++) {
          var segment = segments[si];
          var segmentName = nameFromLines(segment.nameLines) || nameFromNeighbor(container);
          if (!segmentName) continue;
          var rawText = segment.rawLines.join(' ');
          pushCourseInfo({
            name: segmentName,
            teacher: segment.teacher,
            room: segment.room || roomFromText(rawText),
            weeks: segment.weeks || weeksFromText(rawText),
            rawText: rawText
          }, day, segment.section ? sectionsFromText(segment.section) : null, fallbackPeriod);
        }
      }
    }
  }

  if (inferredRows > 0) {
    out.warnings.push('有 ' + inferredRows + ' 行没读到节次，已按大节顺序推断。');
  }

  // ---------- 6. 兜底：没有表格，只有 .kbcontent ----------
  function parseLooseBlocks() {
    var list = [];
    var containers = courseContainers(document);
    var localSeen = {};
    for (var i = 0; i < containers.length; i++) {
      var container = containers[i];
      var idMatch = String(container.id || '').match(/-(\d)-(\d+)$/);
      var day = idMatch ? parseInt(idMatch[1], 10) : 0;
      if (!(day >= 1 && day <= 7)) day = 0;
      if (!day) continue;

      var segments = splitCourseSegments(container);
      if (!segments.length) {
        var sectionText = fontValue(container, [/节次/, /section/i], [/周次/, /周数/, /week/i]);
        var sections = sectionText ? sectionsFromText(sectionText) : null;
        if (!sections) continue;
        var name = blockName(container) || nameFromNeighbor(container);
        if (!name) continue;
        var key = [day, sections[0], sections[1], name].join('|');
        if (localSeen[key]) continue;
        localSeen[key] = true;
        list.push({
          name: name,
          teacher: fontValue(container, [/老师/, /教师/], null),
          room: fontValue(container, [/教室/, /地点/, /场地/], null),
          day: day,
          start: sections[0],
          end: sections[1],
          weeks: weeksFromBlock(container)
        });
        continue;
      }

      for (var si = 0; si < segments.length; si++) {
        var segment = segments[si];
        var rawText = segment.rawLines.join(' ');
        var segmentSections = segment.section ? sectionsFromText(segment.section) : null;
        if (!segmentSections) continue;
        var segmentName = nameFromLines(segment.nameLines) || nameFromNeighbor(container);
        if (!segmentName) continue;
        var segmentRoom = segment.room || roomFromText(rawText);
        var segmentWeeks = segment.weeks || weeksFromText(rawText);
        var segmentKey = [day, segmentSections[0], segmentSections[1], segmentName, segmentRoom, segmentWeeks].join('|');
        if (localSeen[segmentKey]) continue;
        localSeen[segmentKey] = true;
        list.push({
          name: segmentName,
          teacher: segment.teacher,
          room: segmentRoom,
          day: day,
          start: segmentSections[0],
          end: segmentSections[1],
          weeks: segmentWeeks
        });
      }
    }
    return list;
  }

  // ---------- 7. 学期名称 ----------
  function findSemester() {
    var selects = document.querySelectorAll('select');
    for (var i = 0; i < selects.length; i++) {
      var sel = selects[i];
      var tag = String(sel.name || '') + ' ' + String(sel.id || '');
      if (!/xnxq|学期|xq/i.test(tag)) continue;
      var opt = sel.options && sel.options[sel.selectedIndex];
      var text = opt ? oneLine(opt.textContent || opt.text) : '';
      if (/学年|学期/.test(text) ||
          /^20\d{2}\s*[-—–]\s*20\d{2}\s*[-—–]\s*[12]$/.test(text)) {
        return text;
      }
    }
    var body = document.body ? (document.body.innerText || document.body.textContent || '') : '';
    var m = body.match(/(20\d{2})\s*[-—–~至]\s*(20\d{2})\s*学年\s*第?\s*([一二1-2])\s*学期/);
    if (m) return oneLine(m[0]).replace(/\s+/g, '');
    m = body.match(/(20\d{2})\s*[-—–]\s*(20\d{2})\s*[-—–]\s*([12])(?!\d)/);
    if (m) {
      return m[1] + '-' + m[2] + '学年' + (m[3] === '1' ? '第一学期' : '第二学期');
    }
    return '';
  }

  out.courses = courses;
  out.semester = findSemester();

  if (!courses.length) {
    out.code = 'no_courses';
    out.message = '课表页已经打开，但没有解析到课程。可能是本学期没有课、学分费未缴清导致课表未开放，或页面结构已改版。';
    out.diagnostics.push('rows=' + rows.length);
    out.diagnostics.push('dayColumns=' + out.dayColumns.join(','));
    out.diagnostics.push('blocks=' + out.blockCount);
    return JSON.stringify(out);
  }

  out.ok = true;
  out.code = 'ok';
  out.message = '已读取 ' + courses.length + ' 门课程';
  return JSON.stringify(out);
})();

