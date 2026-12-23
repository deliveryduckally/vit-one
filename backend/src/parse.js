'use strict';
/**
 * HTML parsers for every VTOP stage. These are ports of the in-page JS
 * extractors in VTOPService.java / res/raw/*.js, rewritten with cheerio so
 * the backend makes the same HTTP POSTs and produces the same rows.
 */
const cheerio = require('cheerio');

const load = (html) => cheerio.load(html == null ? '' : String(html));
const txt = (v) => (v == null ? '' : String(v).replace(/\s+/g, ' ').trim());
const lower = (v) => txt(v).toLowerCase();
const num = (v) => { const n = parseFloat(txt(v).replace(/,/g, '')); return Number.isNaN(n) ? null : n; };
const pick = (arr, i) => (i >= 0 && i < arr.length ? arr[i] : '');
const intOr0 = (v) => parseInt(txt(v), 10) || 0;

function $(root, sel) { return root.find(sel); }
function cellsOf($, row) {
  const out = [];
  row.find('> th, > td').each((_, c) => out.push(txt($(c).text())));
  if (!out.length) row.children().each((_, c) => out.push(txt($(c).text())));
  return out;
}
function cellsFlat($, row) { // getElementsByTagName('td') equivalent
  const out = [];
  row.find('td').each((_, c) => out.push(txt($(c).text())));
  return out;
}
function rowsOf($, table) { const out = []; table.find('tr').each((_, r) => out.push($(r))); return out; }
function headingIndex(headings, pattern) {
  for (let i = 0; i < headings.length; i++) if (pattern.test(lower(headings[i]))) return i;
  return -1;
}
function firstMatch(headings, patterns) {
  for (const p of patterns) { const i = headingIndex(headings, p); if (i !== -1) return i; }
  return -1;
}

/** Column index in *rendered* (colspan-expanded) coordinates, like grade_history_scrape.js renderedCol. */
function renderedCol($, row, name) {
  const wanted =iquer(name);
  function iquer(s) { return String(s).toLowerCase(); }
  let col = 0; let found = -1;
  row.children().each((_, c) => {
    if (found >= 0) return;
    if (txt($(c).text()).toLowerCase().includes(wanted)) { found = col; return; }
    const span = parseInt($(c).attr('colspan') || '1', 10);
    col += Number.isNaN(span) || span < 1 ? 1 : span;
  });
  return found;
}
function findTableByNeedle($, needle) {
  let found = null;
  $('table').each((_, t) => {
    if (found) return;
    const rows = rowsOf($, $(t));
    for (let j = 0; j < Math.min(3, rows.length); j++) {
      if (cellsOf($, rows[j]).some((c) => c.toLowerCase().includes(needle.toLowerCase()))) { found = $(t); break; }
    }
  });
  return found;
}
function optionsOf($, select) {
  const out = [];
  select.find('option').each((_, o) => {
    const v = $(o).attr('value') || '';
    if (v) out.push({ id: v, name: txt($(o).text()) });
  });
  return out;
}

// ---------------------------------------------------------------- semesters
function parseSemesterOptions(html) {
  const $ = load(html);
  const sel = $('#semesterSubId').first();
  return sel.length ? optionsOf($, sel) : [];
}
function parseStudentName(html) {
  const $ = load(html);
  let name = null;
  $('td').each((_, c) => {
    if (name) return;
    const k = lower($(c).text());
    if (k.includes('student') && k.includes('name')) {
      const next = $(c).next();
      if (next.length) name = next.html() || '';
    }
  });
  return name;
}
function parseCreditsCgpa(html) {
  const $ = load(html);
  let cgpa = 0, totalCredits = 0;
  const tables = $('table').toArray();
  for (let i = tables.length - 1; i >= 0; i--) {
    const t = $(tables[i]);
    const firstRow = t.find('tr').first();
    const headings = cellsOf($, firstRow);
    if (!headings.length || !lower(headings[0]).includes('credits')) continue;
    let creditsIndex = -1, cgpaIndex = -1;
    headings.forEach((h, j) => {
      if (lower(h).includes('earned')) creditsIndex = j + headings.length;
      else if (lower(h).includes('cgpa')) cgpaIndex = j + headings.length;
    });
    const cells = cellsFlat($, t);
    if (cgpaIndex >= 0) cgpa = parseFloat(cells[cgpaIndex]) || 0;
    if (creditsIndex >= 0) totalCredits = parseFloat(cells[creditsIndex]) || 0;
    break;
  }
  return { cgpa, totalCredits };
}
/** Journey sections: every table + short caption from preceding siblings (getCreditsCGPA JS). */
function parseJourneySections(html) {
  const $ = load(html);
  const sections = [];
  $('table').each((_, t) => {
    const rows = rowsOf($, $(t));
    if (rows.length < 2) return;
    let caption = '';
    let prev = $(t).prev();
    for (let hops = 0; hops < 5 && prev.length && !caption; hops++) {
      const pt = txt(prev.text());
      if (pt && pt.length < 160) caption = pt;
      prev = prev.prev();
    }
    const outRows = [];
    rows.slice(0, 80).forEach((r) => {
      let cells = cellsOf($, r);
      if (!cells.length) { r.find('th').each((_, c) => cells.push(txt($(c).text()))); }
      if (cells.length) outRows.push(cells);
    });
    if (outRows.length) sections.push({ caption, rows: outRows });
  });
  return sections;
}
const parseJourneyDouble = (v) => {
  if (v == null) return null;
  const n = parseFloat(String(v).replace(/\*/g, '').replace(/,/g, '').trim());
  return Number.isNaN(n) ? null : n;
};
/** Port of saveAcademicJourney(): raw sections -> {curriculum, basket, totals}. */
function buildJourney(sections) {
  const curriculum = [], basket = [];
  for (const section of sections || []) {
    const caption = lower(section.caption || '');
    const rows = section.rows || [];
    let earnedIdx = -1, progressIdx = -1, requiredIdx = -1;
    const nameIdx = 0;
    const firstRowText = rows.length && Array.isArray(rows[0]) ? rows[0].join(' ').toLowerCase() : '';
    const isBasket = caption.includes('basket') || firstRowText.includes('basket');
    const target = isBasket ? basket : curriculum;
    for (const row of rows) {
      let isHeader = false;
      row.forEach((cell, c) => {
        const lc = lower(cell);
        if (lc.includes('earned')) { earnedIdx = c; isHeader = true; }
        else if (lc.includes('progress') || lc.includes('pursuing') || lc.includes('inprogress')) { progressIdx = c; isHeader = true; }
        else if (lc.includes('required')) { requiredIdx = c; isHeader = true; }
      });
      if (isHeader) continue;
      if (earnedIdx < 0 || requiredIdx < 0) {
        if (row.length < 4) continue;
        earnedIdx = 1; progressIdx = 2; requiredIdx = 3;
      }
      if (requiredIdx >= row.length || earnedIdx >= row.length) continue;
      const name = txt(row[nameIdx]);
      const earned = parseJourneyDouble(row[earnedIdx]);
      const required = parseJourneyDouble(row[requiredIdx]);
      if (!name || earned == null || required == null) continue;
      if (/^-?[\d.,]+$/.test(name)) continue;
      if (required <= 0 && earned <= 0) continue;
      const ln = name.toLowerCase();
      if (ln.includes('total') || ln === 'earned') continue;
      const progress = progressIdx >= 0 && progressIdx < row.length ? parseJourneyDouble(row[progressIdx]) : null;
      target.push({ name, earned, inProgress: progress == null ? 0 : progress, required });
    }
  }
  if (!curriculum.length && !basket.length) return null;
  let totalRequired = 0, countedEarned = 0;
  for (const cat of curriculum) {
    const n = cat.name.toLowerCase();
    if (n.includes('*') || n.includes('non-graded') || n.includes('non graded')) continue;
    totalRequired += cat.required; countedEarned += cat.earned;
  }
  return { curriculum, basket, totalRequired, countedEarned };
}

// ------------------------------------------------------------- courses+TT
/** One processViewTimeTable response -> { courses(raw), timetableRaw:{lab,theory} } */
function parseTimeTablePage(html) {
  const $ = load(html);
  const result = { courses: [], lab: [], theory: [], classNumbers: {} };
  const details = $('#studentDetailsList').first();
  if (!details.length) return result;
  const table = details.find('table').first();
  if (!table.length) return result;
  const headings = [];
  table.find('th').each((_, h) => headings.push(txt($(h).text())));
  const cells = [];
  table.find('td').each((_, c) => cells.push(txt($(c).text())));
  let courseIndex = -1, creditsIndex = -1, slotVenueIndex = -1, facultyIndex = -1;
  let classNumberIndex = -1;
  headings.forEach((h, i) => {
    const lh = lower(h);
    if (lh === 'course') courseIndex = i;
    else if (lh === 'l t p j c') creditsIndex = i;
    else if (lh.includes('slot')) slotVenueIndex = i;
    else if (lh.includes('faculty')) facultyIndex = i;
    if (/class.*number|class.*no|class.*id|course.*id/.test(lh)) classNumberIndex = i;
  });
  const headingOffset = headings.length && lower(headings[0]).includes('invoice') ? -1 : 0;
  const cellOffset = cells.length && lower(cells[0]).includes('invoice') ? 1 : 0;
  const offset = headingOffset + cellOffset;
  while (courseIndex >= 0 && courseIndex < cells.length && creditsIndex < cells.length &&
         slotVenueIndex < cells.length && facultyIndex < cells.length) {
    const rawCourse = (cells[courseIndex + offset] || '').replace(/\t/g, '').replace(/\n/g, ' ');
    const rawCourseType = (rawCourse.split('(').pop() || '').toLowerCase();
    const rawCredits = (cells[creditsIndex + offset] || '').replace(/\t/g, '').replace(/\n/g, ' ').trim().split(' ');
    const rawSlotVenue = (cells[slotVenueIndex + offset] || '').replace(/\t/g, '').replace(/\n/g, '').split('-');
    const rawFaculty = (cells[facultyIndex + offset] || '').replace(/\t/g, '').replace(/\n/g, '').split('-');
    const codeMatch = rawCourse.match(/[A-Z]{3,5}[0-9]{3,4}[A-Z]?/);
    const slot0 = (rawSlotVenue[0] || '').trim().split('+')[0].trim().toUpperCase();
    result.courses.push({
      code: codeMatch ? codeMatch[0] : rawCourse.split('-')[0].trim(),
      title: rawCourse.split('-').slice(1).join('-').split('(')[0].trim(),
      type: rawCourseType.includes('lab') ? 'lab' : rawCourseType.includes('project') ? 'project' : 'theory',
      credits: parseInt(rawCredits[rawCredits.length - 1], 10) || 0,
      slots: (rawSlotVenue[0] || '').trim().split('+').map((s) => s.trim()).filter(Boolean),
      venue: rawSlotVenue.slice(1).join(' - ').trim(),
      faculty: (rawFaculty[0] || '').trim(),
    });
    if (classNumberIndex >= 0) {
      const cn = cells[classNumberIndex + offset];
      if (cn && slot0 && !result.classNumbers[slot0]) result.classNumbers[slot0] = txt(cn);
    }
    courseIndex += headings.length + headingOffset;
    creditsIndex += headings.length + headingOffset;
    slotVenueIndex += headings.length + headingOffset;
    facultyIndex += headings.length + headingOffset;
  }
  // Timetable grid (flat cell stream, same logic as downloadTimetable JS)
  const tt = $('#timeTableStyle').first();
  if (tt.length) {
    let key = null, type = null, j = 0;
    const dayKeys = [['SUN', 'sunday'], ['MON', 'monday'], ['TUE', 'tuesday'], ['WED', 'wednesday'], ['THU', 'thursday'], ['FRI', 'friday'], ['SAT', 'saturday']];
    tt.find('td').each((_, c) => {
      const content = txt($(c).text()).toUpperCase();
      if (content.includes('THEORY')) { type = 'theory'; j = 0; return; }
      if (content.includes('LAB')) { type = 'lab'; j = 0; return; }
      if (content.includes('START')) { key = 'start_time'; return; }
      if (content.includes('END')) { key = 'end_time'; return; }
      for (const [needle, k] of dayKeys) if (content.includes(needle)) { key = k; return; }
      if (content.includes('LUNCH')) return;
      if (!type || !key) return;
      const arr = result[type];
      if (key === 'start_time') { arr.push({ start_time: content.trim() }); return; }
      if (!arr[j]) return;
      if (key === 'end_time') { arr[j++].end_time = content.trim(); return; }
      if (content.split('-').length > 1) arr[j++][key] = content.split('-')[0].trim();
      else arr[j++][key] = null;
    });
  }
  return result;
}
const COURSE_TYPE = { lab: 1, project: 2, theory: 3 };
/** Assign Room ids exactly as VTOPService.downloadCourses/downloadTimetable do. */
function buildCoursesAndTimetable(parsed) {
  const courses = [], slots = [];
  const theorySlots = {}, labSlots = {}, projectSlots = {};
  const theoryCourses = {}, labCourses = {}, projectCourses = {};
  let slotId = 1;
  parsed.courses.forEach((raw, i) => {
    const course = { id: i + 1, code: raw.code, title: raw.title, type: raw.type, credits: raw.credits, venue: raw.venue, faculty: raw.faculty, slots: [] };
    courses.push(course);
    const slotRef = raw.type === 'lab' ? labSlots : raw.type === 'project' ? projectSlots : theorySlots;
    const courseRef = raw.type === 'lab' ? labCourses : raw.type === 'project' ? projectCourses : theoryCourses;
    courseRef[course.id] = course;
    for (const s of raw.slots) {
      const slot = { id: slotId++, slot: s, courseId: course.id };
      slots.push(slot); slotRef[s] = slot; course.slots.push(slot);
    }
  });
  const slotIdFor = (slot, type) => {
    if (!slot) return null;
    const ref = type === 'lab' ? labSlots : type === 'project' ? projectSlots : theorySlots;
    const s = ref[String(slot).trim()];
    return s ? s.id : null;
  };
  const courseIdFor = (slot, type) => {
    if (!slot) return null;
    const ref = type === 'lab' ? labSlots : type === 'project' ? projectSlots : theorySlots;
    const s = ref[String(slot).trim()];
    return s ? s.courseId : null;
  };
  const fmtTime = (t) => {
    if (!t) return t;
    // Java: times < 08:00 are 12-hour PM times (e.g. 01:00 -> 13:00).
    const m = /^(\d{1,2}):(\d{2})$/.exec(txt(t));
    if (!m) return t;
    let h = parseInt(m[1], 10);
    if (h < 8) h += 12;
    return `${String(h).padStart(2, '0')}:${m[2]}`;
  };
  const timetable = [];
  const n = Math.min(parsed.lab.length, parsed.theory.length);
  const days = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'];
  for (let i = 0; i < n; i++) {
    for (const [obj, type, id] of [[parsed.lab[i], 'lab', i * 2 + 1], [parsed.theory[i], 'theory', i * 2 + 2]]) {
      const row = { id, startTime: fmtTime(obj.start_time), endTime: fmtTime(obj.end_time) };
      for (const d of days) row[d] = slotIdFor(obj[d], type);
      timetable.push(row);
    }
  }
  return { courses, slots, timetable, theorySlots, labSlots, projectSlots, theoryCourses, labCourses, projectCourses, courseIdFor, slotIdFor };
}

// ------------------------------------------------------------------ marks
function parseMarks(html) {
  const $ = load(html);
  const marks = [];
  if (lower(html).includes('no data found')) return marks;
  const table = $('#fixedTableContainer').first();
  if (!table.length) return marks;
  const rows = [];
  table.find('tr').each((_, r) => rows.push($(r)));
  if (!rows.length) return marks;
  const headings = cellsFlat($, rows[0]);
  let courseTypeIndex = -1, slotIndex = -1;
  headings.forEach((h, i) => {
    const lh = lower(h);
    if (lh.includes('course') && lh.includes('type')) courseTypeIndex = i;
    else if (lh.includes('slot')) slotIndex = i;
  });
  for (let i = 1; i < rows.length; i++) {
    const outerCells = cellsFlat($, rows[i]);
    const rawType = lower(pick(outerCells, courseTypeIndex));
    const courseType = rawType.includes('lab') ? 'lab' : rawType.includes('project') ? 'project' : 'theory';
    i++; // slot row (JS: rows[i++] for slot)
    if (i >= rows.length) break;
    const slot = (cellsFlat($, rows[i])[slotIndex] || '').split('+')[0].trim();
    i++; // inner-table row
    if (i >= rows.length) break;
    const innerTable = rows[i].find('table').first();
    if (!innerTable.length) continue;
    const innerRows = [];
    innerTable.find('tr').each((_, r) => innerRows.push($(r)));
    if (!innerRows.length) continue;
    const innerHeadings = cellsFlat($, innerRows[0]);
    let titleIndex = -1, scoreIndex = -1, maxScoreIndex = -1, weightageIndex = -1, maxWeightageIndex = -1, averageIndex = -1, statusIndex = -1;
    innerHeadings.forEach((h, j) => {
      const lh = lower(h);
      if (lh.includes('title')) titleIndex = j + innerHeadings.length;
      else if (lh.includes('max')) maxScoreIndex = j + innerHeadings.length;
      else if (lh.includes('%')) maxWeightageIndex = j + innerHeadings.length;
      else if (lh.includes('status')) statusIndex = j + innerHeadings.length;
      else if (lh.includes('scored')) scoreIndex = j + innerHeadings.length;
      else if (lh.includes('weightage') && lh.includes('mark')) weightageIndex = j + innerHeadings.length;
      else if (lh.includes('average')) averageIndex = j + innerHeadings.length;
    });
    const innerCells = cellsFlat($, innerTable);
    while (titleIndex >= 0 && titleIndex < innerCells.length && scoreIndex < innerCells.length &&
           maxScoreIndex < innerCells.length && weightageIndex < innerCells.length && maxWeightageIndex < innerCells.length &&
           averageIndex < innerCells.length && statusIndex < innerCells.length) {
      marks.push({
        slot, course_type: courseType,
        title: txt(innerCells[titleIndex]),
        score: parseFloat(innerCells[scoreIndex]) || 0,
        max_score: parseFloat(innerCells[maxScoreIndex]) || null,
        weightage: parseFloat(innerCells[weightageIndex]) || 0,
        max_weightage: parseFloat(innerCells[maxWeightageIndex]) || null,
        average: parseFloat(innerCells[averageIndex]) || null,
        status: txt(innerCells[statusIndex]),
      });
      titleIndex += innerHeadings.length; scoreIndex += innerHeadings.length;
      maxScoreIndex += innerHeadings.length; weightageIndex += innerHeadings.length;
      maxWeightageIndex += innerHeadings.length; averageIndex += innerHeadings.length; statusIndex += innerHeadings.length;
    }
    i += innerRows.length - 1;
  }
  return marks;
}
/** CumulativeMark port (downloadMarks tail + CumulativeMark.addWeightage). */
function buildCumulativeMarks(marks, ctx) {
  const byCode = new Map();
  const typeNum = (t) => (t === 'lab' ? COURSE_TYPE.lab : t === 'project' ? COURSE_TYPE.project : COURSE_TYPE.theory);
  const courseOf = (courseId, t) => {
    const ref = t === COURSE_TYPE.lab ? ctx.labCourses : t === COURSE_TYPE.project ? ctx.projectCourses : ctx.theoryCourses;
    return ref[courseId] || null;
  };
  for (const mark of marks) {
    const t = typeNum(mark.course_type);
    const courseId = ctx.courseIdFor(mark.slot, mark.course_type);
    const course = courseOf(courseId, t);
    const code = course ? course.code : null;
    if (!byCode.has(code)) {
      byCode.set(code, {
        id: byCode.size + 1, courseCode: code,
        theoryTotal: null, theoryMax: null, labTotal: null, labMax: null, projectTotal: null, projectMax: null,
        grandTotal: null, grandMax: null, grade: null,
        theoryCredits: 0, labCredits: 0, projectCredits: 0,
      });
    }
    const cm = byCode.get(code);
    const credits = course ? course.credits : null;
    if (mark.weightage == null || credits == null) continue;
    if (t === COURSE_TYPE.theory) { cm.theoryTotal = (cm.theoryTotal || 0) + mark.weightage; cm.theoryMax = (cm.theoryMax || 0) + (mark.max_weightage || 0); cm.theoryCredits = credits; }
    else if (t === COURSE_TYPE.lab) { cm.labTotal = (cm.labTotal || 0) + mark.weightage; cm.labMax = (cm.labMax || 0) + (mark.max_weightage || 0); cm.labCredits = credits; }
    else { cm.projectTotal = (cm.projectTotal || 0) + mark.weightage; cm.projectMax = (cm.projectMax || 0) + (mark.max_weightage || 0); cm.projectCredits = credits; }
  }
  for (const cm of byCode.values()) {
    const tt = cm.theoryTotal == null ? 0 : cm.theoryTotal, tm = cm.theoryTotal == null ? 0 : cm.theoryMax;
    const lt = cm.labTotal == null ? 0 : cm.labTotal, lm = cm.labTotal == null ? 0 : cm.labMax;
    const pt = cm.projectTotal == null ? 0 : cm.projectTotal, pm = cm.projectTotal == null ? 0 : cm.projectMax;
    const totalCredits = cm.theoryCredits + cm.labCredits + cm.projectCredits;
    cm.grandTotal = totalCredits ? (tt * cm.theoryCredits + lt * cm.labCredits + pt * cm.projectCredits) / totalCredits : 0;
    cm.grandMax = totalCredits ? (tm * cm.theoryCredits + lm * cm.labCredits + pm * cm.projectCredits) / totalCredits : 0;
    cm.theoryTotal = tt; cm.theoryMax = tm; cm.labTotal = lt; cm.labMax = lm; cm.projectTotal = pt; cm.projectMax = pm;
  }
  return [...byCode.values()];
}
function parseGrades(html) {
  const $ = load(html);
  const res = { grades: [], gpa: null };
  if (lower(html).includes('no records')) return res;
  const table = $('table').first();
  if (!table.length) return res;
  const headings = [];
  table.find('th').each((_, h) => headings.push({ text: txt($(h).text()), colSpan: parseInt($(h).attr('colspan') || '1', 10) || 1 }));
  let courseCodeIndex = -1, gradeIndex = -1, creditsIndex = -1, creditsSpan = 1;
  headings.forEach((h, i) => {
    const lh = lower(h.text);
    if (lh.includes('code')) courseCodeIndex = i;
    else if (lh.includes('credits')) { creditsIndex = i; creditsSpan = h.colSpan; }
    else if (lh.includes('grade')) gradeIndex = i;
  });
  if (courseCodeIndex > creditsIndex && creditsIndex >= 0) courseCodeIndex += creditsSpan - 1;
  if (gradeIndex > creditsIndex && creditsIndex >= 0) gradeIndex += creditsSpan - 1;
  const cells = cellsFlat($, table);
  while (courseCodeIndex >= 0 && courseCodeIndex < cells.length && gradeIndex < cells.length) {
    res.grades.push({ course_code: txt(cells[courseCodeIndex]), grade: txt(cells[gradeIndex]) });
    courseCodeIndex += headings.length - 1; gradeIndex += headings.length - 1;
  }
  const last = cells[cells.length - 1] || '';
  if (last.includes(':')) res.gpa = last.split(':').slice(1).join(':').trim();
  return res;
}

// ------------------------------------------------------------------- exams
function parseExams(html, ctx) {
  const $ = load(html);
  const exams = [];
  if (lower(html).includes('not found')) return exams;
  const rows = [];
  $('tr').each((_, r) => rows.push($(r)));
  if (!rows.length) return exams;
  const columns = cellsFlat($, rows[0]);
  let slotIndex = -1, dateIndex = -1, timingIndex = -1, venueIndex = -1, locationIndex = -1, numberIndex = -1;
  columns.forEach((h, i) => {
    const lh = lower(h);
    if (lh.includes('slot')) slotIndex = i;
    else if (lh.includes('date')) dateIndex = i;
    else if (lh.includes('exam') && lh.includes('time')) timingIndex = i;
    else if (lh.includes('venue')) venueIndex = i;
    else if (lh.includes('location')) locationIndex = i;
    else if (lh.includes('seat') && lh.includes('no.')) numberIndex = i;
  });
  const cells = [];
  $('td').each((_, c) => cells.push({ text: txt($(c).text()), colSpan: parseInt($(c).attr('colspan') || '1', 10) || 1 }));
  let examTitle = '', exam = {}, titleCount = 0;
  const toEpoch = (date, time) => {
    if (!date) return null;
    const dm = /^(\d{1,2})-([A-Za-z]{3})-(\d{4})$/.exec(txt(date).toUpperCase());
    if (!dm) return null;
    const months = { JAN: 0, FEB: 1, MAR: 2, APR: 3, MAY: 4, JUN: 5, JUL: 6, AUG: 7, SEP: 8, OCT: 9, NOV: 10, DEC: 11 };
    let h = 0, min = 0;
    if (time) {
      const tm = /^(\d{1,2}):(\d{2})\s*(AM|PM)?$/i.exec(txt(time));
      if (tm) { h = parseInt(tm[1], 10); min = parseInt(tm[2], 10); if (/pm/i.test(tm[3]) && h < 12) h += 12; if (/am/i.test(tm[3]) && h === 12) h = 0; }
    }
    // VTOP times are IST; Java parsed in the device zone (IST for VIT students).
    return Date.UTC(parseInt(dm[3], 10), months[dm[2]], parseInt(dm[1], 10), h, min) - (5 * 60 + 30) * 60000;
  };
  for (let i = columns.length; i < cells.length; i++) {
    const cell = cells[i];
    if (cell.colSpan > 1) { examTitle = txt(cell.text); titleCount++; continue; }
    const idx = (i - titleCount) % columns.length;
    if (idx === slotIndex) exam.slot = txt(cell.text).split('+')[0].trim();
    else if (idx === dateIndex) exam.date = txt(cell.text).toUpperCase() || null;
    else if (idx === timingIndex) {
      const t = txt(cell.text).split('-');
      if (t.length === 2) { exam.start_time = t[0].trim(); exam.end_time = t[1].trim(); } else { exam.start_time = null; exam.end_time = null; }
    }
    else if (idx === venueIndex) { const v = txt(cell.text); exam.venue = v.replace(/-/g, '') === '' ? null : v; }
    else if (idx === locationIndex) { const v = txt(cell.text); exam.seat_location = v.replace(/-/g, '') === '' ? null : v; }
    else if (idx === numberIndex) { const v = txt(cell.text); exam.seat_number = v.replace(/-/g, '') === '' ? null : parseInt(v, 10); }
    if (Object.keys(exam).length >= 6) {
      const title0 = examTitle;
      let title = title0;
      const m = /\d/.exec(title0);
      if (m) title = (title0.slice(0, m.index) + ' ' + title0.slice(m.index)).replace(/\s+/g, ' ').trim();
      exams.push({
        courseId: ctx ? ctx.courseIdFor(exam.slot, 'theory') : null,
        title,
        startTime: exam.date ? toEpoch(exam.date, exam.start_time) : null,
        endTime: exam.date ? toEpoch(exam.date, exam.end_time) : null,
        venue: exam.venue || null, seatLocation: exam.seat_location || null, seatNumber: exam.seat_number ?? null,
      });
      exam = {};
    }
  }
  return exams;
}

// -------------------------------------------------------------------- staff
function parseKeyValueCells($, container) {
  const out = [];
  const cells = [];
  container.find('td').each((_, c) => cells.push($(c)));
  for (let i = 0; i < cells.length; i++) {
    if ((cells[i].html() || '').includes('img')) continue;
    const key = txt(cells[i].text()) || null;
    const val = cells[i + 1] ? (txt(cells[i + 1].text()) || null) : null;
    out.push({ key, value: val });
    i++;
  }
  return out;
}
function parseProctor(html) {
  const $ = load(html);
  const el = $('#showDetails').first();
  return el.length ? parseKeyValueCells($, el).map((r) => ({ type: 'proctor', ...r })) : [];
}
function parseDeanHod(html) {
  const $ = load(html);
  const out = [];
  const headings = [];
  $('h3').each((_, h) => headings.push(txt($(h).text())));
  $('table').each((i, t) => {
    let type = lower(headings[i] || '');
    if (type.includes('dean')) type = 'dean'; else if (type.includes('hod')) type = 'hod';
    for (const r of parseKeyValueCells($, $(t))) out.push({ type, ...r });
  });
  return out;
}

// --------------------------------------------------------------- attendance
function parseDetailTable($, table) {
  const rows = rowsOf($, table);
  if (!rows.length) return [];
  let headings = cellsOf($, rows[0]);
  let start = 1;
  const headingText = lower(headings.join(' '));
  const hasHeader = rows[0].find('th').length > 0 || /(date|day|time|slot|type|attend|status|present|absent)/.test(headingText);
  if (!hasHeader) { headings = []; start = 0; }
  const classDateIndex = firstMatch(headings, [/class.*date/, /attendance.*date/, /^date/, /date/]);
  const dayTimeIndex = firstMatch(headings, [/day.*time/, /time/, /day/, /session/]);
  const slotIndex = headingIndex(headings, /slot/);
  let attendanceTypeIndex = firstMatch(headings, [/attendance.*type/, /type.*attendance/, /attend.*type/, /type.*attend/, /class.*type/, /type/]);
  let statusIndex = firstMatch(headings, [/status/, /present/, /absent/, /attendance/, /attended/]);
  if (statusIndex === attendanceTypeIndex) statusIndex = -1;
  const details = [];
  for (let i = start; i < rows.length; i++) {
    const rowCells = cellsOf($, rows[i]);
    if (!rowCells.length || !rowCells.join('').trim()) continue;
    if (headings.length && rowCells.join(' ') === headings.join(' ')) continue;
    let classDate = pick(rowCells, classDateIndex) || (classDateIndex === -1 && !headings.length ? pick(rowCells, 0) : '');
    let attendanceType = pick(rowCells, attendanceTypeIndex);
    const status = pick(rowCells, statusIndex);
    if (attendanceTypeIndex !== -1 && classDateIndex === attendanceTypeIndex && txt(attendanceType).includes('/')) {
      const parts = attendanceType.split('/');
      classDate = parts[0].trim(); attendanceType = parts.slice(1).join('/').trim();
    }
    if (!attendanceType) {
      for (const c of rowCells) if (/^(present|absent|attended|not attended|on duty|od|regular|extra|extra class)$/i.test(c)) { attendanceType = c; break; }
    }
    details.push({
      class_date: classDate, day_time: pick(rowCells, dayTimeIndex), slot: pick(rowCells, slotIndex),
      attendance_type: attendanceType, status, details: rowCells.join(' | '),
    });
  }
  return details;
}
function looksLikeDetailTable($, table) {
  if (!table || $(table).attr('id') === 'getStudentDetails') return false;
  const rows = rowsOf($, table);
  if (!rows.length) return false;
  const headingText = lower(cellsOf($, rows[0]).join(' '));
  if (headingText.includes('course code') && headingText.includes('course title')) return false;
  if (/(class.*date|attendance.*date|day.*time|attendance.*type|type.*attendance|class.*type|slot|status|present|absent)/.test(headingText)) return true;
  if (rows[0].find('th').length && headingText.includes('date')) return true;
  for (let i = 1; i < Math.min(4, rows.length); i++) {
    const rt = lower(cellsOf($, rows[i]).join(' '));
    if (/\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}/.test(rt) || /present|absent|on duty/.test(rt)) return true;
  }
  return false;
}
function scrapeReturnedDetails(html) {
  if (!html || typeof html !== 'string' || !html.includes('<')) return [];
  const $ = load(html.includes('<table') ? html : `<table>${html}</table>`);
  const preferred = $('#StudentAttendanceDetailDataTable').first();
  if (preferred.length) {
    const d = parseDetailTable($, preferred);
    if (d.length) return d;
  }
  const out = [];
  $('table').each((_, t) => { if (looksLikeDetailTable($, $(t))) out.push(...parseDetailTable($, $(t))); });
  if (out.length) return out;
  let first = [];
  $('table').each((_, t) => { if (!first.length) first = parseDetailTable($, $(t)); });
  return first;
}
function onclickArgs(onclick, fn, count) {
  const normalized = txt(onclick).replace(/&#39;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, '&');
  const pattern = fn + '\\s*\\(\\s*' + Array.from({ length: count }, (_, i) => (i ? '\\s*,\\s*' : '') + `(["'])(.*?)\\${i * 2 + 1}\\s*`).join('');
  const m = normalized.match(new RegExp(pattern));
  if (!m) return [];
  const vals = [];
  for (let i = 0; i < count; i++) vals.push(m[i * 2 + 2] || '');
  return vals;
}
function slotKey(v) { return txt(v).split('-')[0].split('+')[0].trim().toUpperCase(); }

/** Parse processViewStudentAttendance page; detail fetcher is supplied by the session layer. */
async function parseAttendance(html, fetchDetailsForRow, timetableClassNumbers) {
  const $ = load(html);
  const table = $('#getStudentDetails').first();
  if (!table.length) return [];
  const rows = rowsOf($, table);
  if (rows.length < 2) return [];
  const headings = cellsOf($, rows[0]);
  let courseTypeIndex = -1, courseDetailIndex = -1, slotIndex = -1, classDetailIndex = -1;
  let attendedIndex = -1, totalIndex = -1, percentageIndex = -1, attendanceTypeIndex = -1, classNumberIndex = -1;
  headings.forEach((h, i) => {
    const lh = lower(h);
    if (lh.includes('course') && lh.includes('type')) courseTypeIndex = i;
    else if (lh.includes('course') && lh.includes('detail')) courseDetailIndex = i;
    else if (lh.includes('slot')) slotIndex = i;
    else if (lh.includes('class') && lh.includes('detail')) classDetailIndex = i;
    else if (lh.includes('attended')) attendedIndex = i;
    else if (lh.includes('total')) totalIndex = i;
    else if (lh.includes('percentage')) percentageIndex = i;
    else if ((lh.includes('attendance') || lh.includes('class')) && lh.includes('type')) attendanceTypeIndex = i;
    else if (lh === 'type' || lh === 'attendance type') attendanceTypeIndex = i;
    if (/class.*number|class.*no|class.*id|course.*id/.test(lh)) classNumberIndex = i;
  });
  if (((courseTypeIndex === -1 && courseDetailIndex === -1) || (slotIndex === -1 && classDetailIndex === -1) ||
       attendedIndex === -1 || totalIndex === -1 || percentageIndex === -1)) return [];
  const attendance = [];
  for (let r = 1; r < rows.length; r++) {
    const row = rows[r];
    const rowCells = cellsOf($, row);
    const required = Math.max(courseTypeIndex, courseDetailIndex, slotIndex, classDetailIndex, attendedIndex, totalIndex, percentageIndex);
    if (rowCells.length <= required) continue;
    const courseType = rowCells[courseTypeIndex === -1 ? courseDetailIndex : courseTypeIndex];
    let slot;
    if (slotIndex !== -1) slot = rowCells[slotIndex].split('+')[0].trim();
    else {
      const parts = rowCells[classDetailIndex].trim().split(/\s+-\s+/);
      if (parts.length < 2) continue;
      slot = parts[1].split('+')[0].trim();
    }
    // eye/detail control
    const clickables = row.find('a,button,input,i,span,img,[onclick],[role="button"],[data-toggle]').toArray();
    let onclick = '';
    for (const el of clickables) {
      const hay = lower([$(el).attr('class'), $(el).attr('title'), $(el).attr('onclick'), $(el).attr('href'), $(el).html()].join(' '));
      if (hay.includes('eye') || hay.includes('fa-eye') || hay.includes('view') || hay.includes('detail') || hay.includes('attendance')) {
        onclick = $(el).attr('onclick') || ''; break;
      }
    }
    let detailRows = [];
    // inline tables inside the row first
    row.find('table').each((_, t) => { if (!detailRows.length) detailRows = parseDetailTable($, $(t)); });
    if (!detailRows.length && onclick) {
      const pArgs = onclickArgs(onclick, 'processViewAttendanceDetail', 2);
      const cArgs = onclickArgs(onclick, 'callStudentAttendanceDetailDisplay', 4);
      if (pArgs.length === 2) detailRows = await fetchDetailsForRow({ classId: pArgs[0], slotName: pArgs[1], slot: pArgs[1] });
      else if (cArgs.length === 4) detailRows = await fetchDetailsForRow({ registerNumber: cArgs[1], registrationNumber: cArgs[1], courseId: cArgs[2], courseType: cArgs[3], semesterSubIdOverride: cArgs[0] });
    }
    let classNumber = '';
    const ttNum = timetableClassNumbers && timetableClassNumbers[slotKey(slot)];
    if (ttNum) classNumber = ttNum;
    else if (classNumberIndex >= 0) classNumber = pick(rowCells, classNumberIndex);
    else if (onclick) {
      const pArgs = onclickArgs(onclick, 'processViewAttendanceDetail', 2);
      const cArgs = onclickArgs(onclick, 'callStudentAttendanceDetailDisplay', 4);
      if (pArgs.length === 2) classNumber = pArgs[0];
      else if (cArgs.length === 4) classNumber = cArgs[2];
    }
    attendance.push({
      slot, course_type: courseType,
      attended: intOr0(rowCells[attendedIndex]), total: intOr0(rowCells[totalIndex]),
      percentage: intOr0(rowCells[percentageIndex]),
      attendance_type: pick(rowCells, attendanceTypeIndex),
      class_number: classNumber,
      attendance_details: detailRows,
    });
  }
  return attendance;
}

// -------------------------------------------------------------- grade history
function parseGradeHistoryList(html) {
  const $ = load(html);
  const sel = $('#semesterSubId').first();
  return sel.length ? optionsOf($, sel) : [];
}
function parseGradeHistorySemester(html, semesterSubId, fetchDetails) {
  const $ = load(html);
  const res = { semesterSubId, courses: [], gpa: null, error: '' };
  const table = findTableByNeedle($, 'Course Code');
  if (!table) { res.error = 'Could not find grade table.'; return Promise.resolve(res); }
  const rows = rowsOf($, table);
  let headerRow = null, headerIndex = -1;
  rows.forEach((r, i) => { if (headerRow === null && renderedCol($, r, 'Course Code') >= 0) { headerRow = r; headerIndex = i; } });
  if (!headerRow) { res.error = 'Could not find grade table headers.'; return Promise.resolve(res); }
  const courseCodeCol = renderedCol($, headerRow, 'Course Code');
  const courseTitleCol = renderedCol($, headerRow, 'Course Title');
  const courseTypeCol = renderedCol($, headerRow, 'Course Type');
  const creditsCol = renderedCol($, headerRow, 'Credits');
  const gradingTypeCol = renderedCol($, headerRow, 'Grading Type');
  const grandTotalCol = renderedCol($, headerRow, 'Grand Total');
  const gradeCol = renderedCol($, headerRow, 'Grade');
  const rawCourses = [];
  for (let i = headerIndex + 1; i < rows.length; i++) {
    const row = rows[i];
    const button = row.find('button').first();
    if (!button.length) continue;
    const onclick = button.attr('onclick') || '';
    if (!onclick.includes('getGradeViewDetails')) continue;
    const m = onclick.match(/getGradeViewDetails\s*\(\s*'([^']+)'/) || onclick.match(/getGradeViewDetails\s*\(\s*"([^"]+)"/);
    const rowCells = cellsOf($, row);
    const style = lower(row.attr('style') || '');
    rawCourses.push({
      courseId: m ? m[1] : '',
      courseCode: pick(rowCells, courseCodeCol), courseTitle: pick(rowCells, courseTitleCol),
      courseType: pick(rowCells, courseTypeCol),
      creditL: num(pick(rowCells, creditsCol)) || 0, creditP: num(pick(rowCells, creditsCol + 1)) || 0,
      creditJ: num(pick(rowCells, creditsCol + 2)) || 0, creditC: num(pick(rowCells, creditsCol + 3)) || 0,
      gradingType: pick(rowCells, gradingTypeCol), grandTotal: num(pick(rowCells, grandTotalCol)) || 0,
      grade: pick(rowCells, gradeCol), notCountedInGpa: style.includes('c0d8c0'), details: null,
    });
  }
  $('tr').each((_, r) => {
    if (res.gpa != null) return;
    const t = txt($(r).text());
    const m = t.match(/GPA\s*:\s*([\d.]+)/i);
    if (m && t.toUpperCase().includes('GPA')) res.gpa = parseFloat(m[1]);
  });
  res.courses = rawCourses;
  if (!fetchDetails) return Promise.resolve(res);
  return (async () => {
    for (const course of rawCourses) {
      if (!course.courseId) continue;
      const html2 = await fetchDetails(course.courseId);
      if (html2) course.details = parseGradeDetails(html2);
    }
    return res;
  })();
}
function parseGradeDetails(html) {
  const $ = load(html);
  const details = {
    classStrength: null, gradingStrength: null, mean: null, sd: null,
    ranges: [], sGradePolicy: false, classNumber: '', courseType: '', assessments: [], scoredTotal: null,
  };
  const statsTable = findTableByNeedle($, 'Class Strength');
  if (statsTable) {
    const rows = rowsOf($, statsTable);
    let lettersRow = null, statsDataRow = null;
    for (const r of rows) {
      const rc = cellsOf($, r);
      const low = rc.map((c) => c.toLowerCase());
      if (lettersRow === null && low.includes('s') && low.includes('a') && low.includes('b')) lettersRow = r;
      if (num(rc[0]) !== null && num(rc[1]) !== null) { statsDataRow = r; break; }
    }
    if (statsDataRow) {
      const sc = cellsOf($, statsDataRow);
      details.classStrength = num(sc[0]); details.gradingStrength = num(sc[1]);
      details.mean = num(sc[2]); details.sd = num(sc[3]);
      const letters = lettersRow ? cellsOf($, lettersRow).slice(0, 7) : ['S', 'A', 'B', 'C', 'D', 'E', 'F'];
      sc.slice(4, 11).forEach((rawRange, k) => {
        if (rawRange.includes('#')) details.sGradePolicy = true;
        details.ranges.push({ grade: letters[k] || '', range: txt(rawRange).replace(/\s*#\s*$/, '') });
      });
    }
  }
  const marksTable = findTableByNeedle($, 'Mark Title');
  if (marksTable) {
    const rows = rowsOf($, marksTable);
    let headerRow = null, headerIndex = -1;
    rows.forEach((r, i) => { if (headerRow === null && renderedCol($, r, 'Mark Title') >= 0) { headerRow = r; headerIndex = i; } });
    if (headerRow) {
      const slNoCol = renderedCol($, headerRow, 'Sl.No');
      const titleCol = renderedCol($, headerRow, 'Mark Title');
      let maxCol = renderedCol($, headerRow, 'Max. Mark'); if (maxCol < 0) maxCol = renderedCol($, headerRow, 'Max');
      let weightageCol = renderedCol($, headerRow, 'Weightage %'); if (weightageCol < 0) weightageCol = renderedCol($, headerRow, 'Weightage');
      const statusCol = renderedCol($, headerRow, 'Status');
      let scoredCol = renderedCol($, headerRow, 'Scored Mark'); if (scoredCol < 0) scoredCol = renderedCol($, headerRow, 'Scored');
      const weightageMarkCol = renderedCol($, headerRow, 'Weightage Mark');
      if (headerIndex > 0) {
        const meta = cellsOf($, rows[headerIndex - 1]);
        if (meta.length >= 1) details.classNumber = txt(meta[0]).replace(/^Class\s*Number\s*:\s*/i, '');
        if (meta.length >= 2) details.courseType = txt(meta[1]).replace(/^Course\s*Type\s*:\s*/i, '');
      }
      for (let i = headerIndex + 1; i < rows.length; i++) {
        const ac = cellsOf($, rows[i]);
        if (!ac.length) continue;
        const first = lower(ac[0]), second = ac.length > 1 ? lower(ac[1]) : '';
        if (first === 'completed' || first === 'total' || second === 'total') { details.scoredTotal = num(ac[ac.length - 1]); break; }
        if (num(pick(ac, slNoCol)) === null) {
          if (first === 'completed') details.scoredTotal = num(ac[ac.length - 1]);
          continue;
        }
        details.assessments.push({
          title: pick(ac, titleCol), maxMark: num(pick(ac, maxCol)), weightage: num(pick(ac, weightageCol)),
          status: pick(ac, statusCol), scoredMark: num(pick(ac, scoredCol)), weightageMark: num(pick(ac, weightageMarkCol)),
        });
      }
    }
  }
  return details;
}

// ---------------------------------------------------------- academic calendar
function parseCalendarPage(html) {
  const $ = load(html);
  const sem = $('#semesterSubId').first();
  const cg = $('#classGroupId').first();
  const months = [];
  $('#getListForSemester a').each((_, a) => months.push(txt($(a).text())));
  return {
    hasSemesterSelect: sem.length > 0,
    semesters: sem.length ? optionsOf($, sem) : [],
    classGroups: cg.length ? optionsOf($, cg) : [],
    months,
    formActions: $('form').toArray().map((f) => $(f).attr('action') || ''),
    scriptUrls: $('script').toArray().map((s) => $(s).text()).join('\n').match(/url\s*:\s*'([^']+)'/g) || [],
  };
}

module.exports = {
  txt, lower, num, load,
  parseSemesterOptions, parseStudentName, parseCreditsCgpa, parseJourneySections, buildJourney,
  parseTimeTablePage, buildCoursesAndTimetable,
  parseMarks, buildCumulativeMarks, parseGrades, parseExams,
  parseProctor, parseDeanHod,
  parseDetailTable, scrapeReturnedDetails, parseAttendance,
  parseGradeHistoryList, parseGradeHistorySemester, parseGradeDetails,
  parseCalendarPage, COURSE_TYPE,
};
