'use strict';
/**
 * Orchestrates one sync request: login (image captcha auto-solved) ->
 * semester resolution -> requested stages (+carried prerequisites, exactly
 * like VTOPService.expandFastSyncDependencies) -> one JSON response.
 */
const { Session, VtopError } = require('./session');
const P = require('./parse');

const ALL_SERVICES = ['basic', 'courses', 'timetable', 'attendance', 'marks', 'performance', 'exams', 'staff', 'other', 'basic_more', 'grade_history', 'journey', 'academic_calendar', 'semesters'];

function expand(services) {
  const set = new Set(services);
  const wants = (s) => set.has(s);
  if (wants('basic_more')) { set.add('basic'); set.add('other'); set.add('courses'); }
  if (wants('other')) { set.add('timetable'); set.add('staff'); }
  if (wants('journey')) { set.add('basic'); set.add('grade_history'); }
  // COURSES prerequisite bundle (mirrors expandFastSyncDependencies)
  if (wants('attendance') || wants('marks') || wants('performance') || wants('exams') || wants('timetable') || wants('other')) {
    set.add('courses');
  }
  if (wants('performance')) set.add('marks');
  if (wants('courses')) { set.add('timetable'); set.add('attendance'); set.add('exams'); set.add('marks'); }
  return set;
}

class SyncRunner {
  constructor(session) {
    this.s = session;
    this.ttPageCache = new Map(); // semesterId -> processViewTimeTable html
    this.ctx = null;              // courses/timetable context (built on demand)
    this.parsedTT = null;
  }
  baseForm(extra = {}) {
    return { authorizedID: this.s.authorizedID, _csrf: this.s.csrf, nocache: String(Date.now()), ...extra };
  }
  async post(path, form) {
    const r = await this.s.post(path, form);
    return r.text;
  }

  async getSemesters() {
    const html = await this.post('academics/common/StudentTimeTableChn', this.baseForm({ verifyMenu: 'true' }));
    if (P.lower(html).includes('not authorized')) {
      throw new VtopError('unauthorized_user_agent', 'Unauthorised user agent');
    }
    let semesters = [];
    if (P.lower(html).includes('time table')) semesters = P.parseSemesterOptions(html);
    // Supplement from grade-view dropdown (same quirk workaround as the app).
    try {
      const byId = new Map(semesters.map((x) => [x.id, x]));
      let minYear = Infinity;
      for (const s of semesters) { const m = s.name.match(/(\d{4})-\d{2}/); if (m) minYear = Math.min(minYear, parseInt(m[1], 10)); }
      if (semesters.length) {
        const gvHtml = await this.post('examinations/examGradeView/StudentGradeView', this.baseForm({ verifyMenu: 'true' }));
        const gv = P.parseGradeHistoryList(gvHtml);
        const plain = /^(Fall|Winter|Summer) Semester \d{4}-\d{2}$/;
        const extras = [];
        for (const g of gv) {
          if (byId.has(g.id) || !plain.test(g.name)) continue;
          const ym = g.name.match(/(\d{4})-\d{2}/);
          if (ym && parseInt(ym[1], 10) < minYear) continue;
          const probe = await this.post('processViewTimeTable', { _csrf: this.s.csrf, semesterSubId: g.id, authorizedID: this.s.authorizedID });
          this.ttPageCache.set(g.id, probe);
          if (probe.includes('studentDetailsList')) extras.push(g);
        }
        if (extras.length) {
          const merged = [], seen = new Set();
          for (const g of gv) {
            const hit = byId.get(g.id) || extras.find((e) => e.id === g.id);
            if (hit && !seen.has(g.id)) { merged.push(hit); seen.add(g.id); }
          }
          for (const t of semesters) if (!seen.has(t.id)) merged.push(t);
          semesters = merged;
        }
      }
    } catch (_) { /* supplement is best-effort */ }
    return semesters;
  }

  async timeTablePage(semesterId) {
    if (this.ttPageCache.has(semesterId)) return this.ttPageCache.get(semesterId);
    const html = await this.post('processViewTimeTable', { _csrf: this.s.csrf, semesterSubId: semesterId, authorizedID: this.s.authorizedID });
    this.ttPageCache.set(semesterId, html);
    return html;
  }
  async ensureCourses(semesterId) {
    if (this.ctx) return this.ctx;
    const html = await this.timeTablePage(semesterId);
    this.parsedTT = P.parseTimeTablePage(html);
    this.ctx = P.buildCoursesAndTimetable(this.parsedTT);
    return this.ctx;
  }

  async run(payload) {
    const services = normalizeServices(payload);
    const wanted = expand(services);
    const isAll = services.includes('all');
    if (isAll) { wanted.clear(); for (const s of ['basic', 'courses', 'timetable', 'attendance', 'marks', 'performance', 'exams', 'staff', 'other']) wanted.add(s); }

    await this.s.login(payload.username, payload.password, { captchaText: payload.captchaText });
    const data = {};

    const semesters = await this.getSemesters();
    if (!semesters.length && !payload.semesterId) {
      throw new VtopError('no_semesters', 'No semesters are available.');
    }
    data.semesters = semesters;

    let semesterId = payload.semesterId || '';
    let semesterName = payload.semesterName || '';
    if (!semesterId && semesters.length) {
      const match = semesterName ? semesters.find((x) => x.name === semesterName) : null;
      const chosen = match || semesters[0];
      semesterId = chosen.id; semesterName = chosen.name;
    }
    data.semesterId = semesterId;
    data.semesterName = semesterName;

    const onlySemesters = wanted.size === 1 && wanted.has('semesters');
    if (onlySemesters) { data.stages = ['semesters']; return data; }

    const directGradeHistory = wanted.has('grade_history') && !services.includes('journey-unbundled');
    const journeyOnly = services.includes('journey') && !directGradeHistory;

    // basic (+ journey sections when requested)
    if (wanted.has('basic')) {
      const profile = {};
      const nameHtml = await this.post('studentsRecord/StudentProfileAllView', this.baseForm({ verifyMenu: 'true' }));
      if (P.lower(nameHtml).includes('personal information')) {
        const name = P.parseStudentName(nameHtml);
        if (name) profile.name = name.replace(/<[^>]*>/g, '').trim();
      }
      const ghHtml = await this.post('examinations/examGradeView/StudentGradeHistory', this.baseForm({ verifyMenu: 'true' }));
      Object.assign(profile, P.parseCreditsCgpa(ghHtml));
      if (services.includes('journey') || isAll && services.includes('journey')) {
        profile.journey = P.buildJourney(P.parseJourneySections(ghHtml));
      }
      if (wanted.has('journey')) profile.journey = P.buildJourney(P.parseJourneySections(ghHtml));
      data.profile = profile;
      data.stages = [...(data.stages || []), 'basic'];
    }

    // courses (prerequisite for most stages)
    if (wanted.has('courses') || wanted.has('timetable') || wanted.has('attendance') || wanted.has('marks') || wanted.has('performance') || wanted.has('exams') || wanted.has('other')) {
      const ctx = await this.ensureCourses(semesterId);
      if (wanted.has('courses')) {
        data.courses = ctx.courses.map((c) => ({ id: c.id, code: c.code, title: c.title, type: c.type, credits: c.credits, venue: c.venue, faculty: c.faculty }));
        data.slots = ctx.slots;
        markStage(data, 'courses');
      }
      if (wanted.has('timetable')) { data.timetable = ctx.timetable; markStage(data, 'timetable'); }
    }

    // attendance
    if (wanted.has('attendance')) {
      const ctx = this.ctx || (await this.ensureCourses(semesterId));
      const html = await this.post('processViewStudentAttendance', { _csrf: this.s.csrf, semesterSubId: semesterId, authorizedID: this.s.authorizedID });
      const fetchDetails = async (extra) => {
        const { semesterSubIdOverride, ...rest } = extra;
        const form = { _csrf: this.s.csrf, semesterSubId: semesterSubIdOverride || semesterId, authorizedID: this.s.authorizedID, x: new Date().toUTCString(), ...rest };
        const r = await this.post('processViewAttendanceDetail', form);
        return P.scrapeReturnedDetails(r);
      };
      const raw = await P.parseAttendance(html, fetchDetails, this.parsedTT ? this.parsedTT.classNumbers : {});
      if (!raw.length) throw new VtopError('no_attendance', 'No attendance rows were found in the VTOP response.');
      let attended = 0, total = 0;
      data.attendance = raw.map((a, i) => {
        const type = P.lower(a.course_type).includes('lab') ? 'lab' : 'theory';
        const pct = a.total ? Math.ceil((a.attended * 100.0) / a.total) : null;
        if (a.attended != null && a.total) { attended += a.attended; total += a.total; }
        return {
          id: i + 1, courseId: ctx.courseIdFor(a.slot, type),
          attended: a.attended, total: a.total, percentage: pct,
          attendanceType: a.attendance_type || '', classNumber: a.class_number || '',
          details: (a.attendance_details || []).map((d) => ({
            classDate: d.class_date, dayTime: d.day_time, slot: d.slot,
            attendanceType: d.attendance_type || a.attendance_type || '', status: d.status, details: d.details,
          })),
        };
      });
      data.overallAttendance = total ? Math.floor((attended * 100) / total) : 0;
      data.overallAttendanceAttended = attended;
      data.overallAttendanceTotal = total;
      markStage(data, 'attendance');
    }

    // marks (+ cumulative)
    let cumulative = null;
    if (wanted.has('marks') || wanted.has('performance')) {
      const ctx = this.ctx || (await this.ensureCourses(semesterId));
      const html = await this.post('examinations/doStudentMarkView', { semesterSubId: semesterId, authorizedID: this.s.authorizedID, _csrf: this.s.csrf });
      const rawMarks = P.parseMarks(html);
      data.marks = rawMarks.map((m, i) => ({ ...m, id: i + 1, courseId: ctx.courseIdFor(m.slot, m.course_type) }));
      cumulative = P.buildCumulativeMarks(data.marks, ctx);
      markStage(data, 'marks');
    }

    // performance (grades + gpa onto cumulative marks)
    if (wanted.has('performance')) {
      const ctx = this.ctx;
      const html = await this.post('examinations/examGradeView/doStudentGradeView', { semesterSubId: semesterId, authorizedID: this.s.authorizedID, _csrf: this.s.csrf });
      const { grades, gpa } = P.parseGrades(html);
      data.gpa = gpa;
      if (cumulative) {
        for (const g of grades) {
          const cm = cumulative.find((c) => c.courseCode === g.course_code);
          if (cm) cm.grade = g.grade;
        }
        data.cumulativeMarks = cumulative;
      }
      markStage(data, 'performance');
    } else if (cumulative) {
      data.cumulativeMarks = cumulative;
    }

    // exams
    if (wanted.has('exams')) {
      const ctx = this.ctx || (await this.ensureCourses(semesterId));
      const html = await this.post('examinations/doSearchExamScheduleForStudent', { semesterSubId: semesterId, authorizedID: this.s.authorizedID, _csrf: this.s.csrf });
      data.exams = P.parseExams(html, ctx);
      markStage(data, 'exams');
    }

    // staff + dues (other)
    if (wanted.has('staff') || wanted.has('other')) {
      const staffForm = { verifyMenu: 'true', winImage: this.s.winImage || '', authorizedID: this.s.authorizedID, _csrf: this.s.csrf, nocache: String(Date.now()) };
      const proctorHtml = await this.post('proctor/viewProctorDetails', staffForm);
      const staff = P.parseProctor(proctorHtml).map((r, i) => ({ id: i + 1, type: r.type, key: r.key, value: r.value }));
      const deanHtml = await this.post('hrms/viewHodDeanDetails', staffForm);
      for (const r of P.parseDeanHod(deanHtml)) staff.push({ id: staff.length + 1, type: r.type, key: r.key, value: r.value });
      data.staff = staff;
      markStage(data, 'staff');
      if (wanted.has('other')) {
        try {
          const duesHtml = await this.post('p2p/Payments', staffForm);
          data.duePayments = !P.lower(duesHtml).includes('no payment dues');
        } catch (_) { /* dues must not fail the sync */ }
      }
    }

    // grade history
    if (wanted.has('grade_history')) {
      data.gradeHistory = await this.scrapeGradeHistory(payload, { light: journeyOnly });
      markStage(data, 'grade_history');
    }

    // academic calendar (best-effort HTTP; app falls back to WebView)
    if (wanted.has('academic_calendar')) {
      data.academicCalendar = await this.scrapeCalendar(semesterName);
      markStage(data, 'academic_calendar');
    }

    return data;
  }

  async scrapeGradeHistory(payload, { light }) {
    const fetchDetails = async (courseId) => {
      const r = await this.post('examinations/examGradeView/getGradeViewDetails', {
        authorizedID: this.s.authorizedID, x: new Date().toUTCString(),
        semesterSubId: payload._ghSemesterId, courseId, _csrf: this.s.csrf,
      });
      return r;
    };
    if (payload.semesterId && payload.service === 'grade_history' && payload.singleSemester) {
      payload._ghSemesterId = payload.semesterId;
      const html = await this.post('examinations/examGradeView/doStudentGradeView', { authorizedID: this.s.authorizedID, semesterSubId: payload.semesterId, _csrf: this.s.csrf });
      const scan = await P.parseGradeHistorySemester(html, payload.semesterId, light ? null : fetchDetails);
      return { semesters: [], scans: { [payload.semesterId]: scan }, single: scan };
    }
    const listHtml = await this.post('examinations/examGradeView/StudentGradeView', this.baseForm({ verifyMenu: 'true' }));
    const list = P.parseGradeHistoryList(listHtml);
    if (payload.listOnly) return { semesters: list, scans: {} };
    const scans = {};
    for (const sem of list) {
      payload._ghSemesterId = sem.id;
      try {
        const html = await this.post('examinations/examGradeView/doStudentGradeView', { authorizedID: this.s.authorizedID, semesterSubId: sem.id, _csrf: this.s.csrf });
        const scan = await P.parseGradeHistorySemester(html, sem.id, light ? null : fetchDetails);
        scan.semesterSubId = sem.id; scan.semesterName = sem.name;
        scans[sem.id] = scan;
      } catch (e) {
        scans[sem.id] = { semesterSubId: sem.id, semesterName: sem.name, courses: [], gpa: null, error: String(e.message || e) };
      }
    }
    let listed = list;
    const withData = list.filter((s) => scans[s.id] && scans[s.id].courses && scans[s.id].courses.length);
    if (withData.length) listed = withData;
    return { semesters: listed, scans };
  }

  /** Best-effort: the WebView flow clicks through menus; HTTP equivalents are tried, bounded. */
  async scrapeCalendar(desiredSemesterName) {
    const form = this.baseForm({ verifyMenu: 'true' });
    let html = '';
    try { html = await this.post('academics/common/CalendarPreview', form); } catch (_) {}
    let page = P.parseCalendarPage(html);
    if (!page.hasSemesterSelect) {
      try { const r = await this.s.request('academics/common/CalendarPreview'); page = P.parseCalendarPage(r.text); html = r.text; } catch (_) {}
    }
    if (!page.hasSemesterSelect) return { supported: false, reason: 'CalendarPreview page not reachable over plain HTTP; use the app WebView fallback.' };
    // Candidate follow-up URLs mentioned in the page (class-group / month loaders).
    const candidates = [...new Set([
      ...page.formActions,
      ...(page.scriptUrls || []).map((s) => (s.match(/'([^']+)'/) || [])[1]).filter(Boolean),
    ])].filter((u) => /calendar|classgroup|classGroup|month/i.test(u)).slice(0, 4);
    const norm = (s) => String(s || '').toLowerCase().replace(/\([^)]*\)/g, ' ').replace(/-\s*chn\b/g, ' ').replace(/\s+/g, ' ').trim();
    const semesters = page.semesters;
    let chosen = semesters.find((x) => x.name === desiredSemesterName) ||
      semesters.find((x) => norm(x.name) === norm(desiredSemesterName)) || semesters[0];
    for (const url of candidates) {
      try {
        const r = await this.post(url, { ...form, semesterSubId: chosen ? chosen.id : '' });
        const p2 = P.parseCalendarPage(r.text);
        if (p2.months.length) return { supported: false, reason: 'Month list found but month payload endpoint could not be confirmed; use WebView fallback.', months: p2.months };
        if (p2.classGroups.length && !page.classGroups.length) page = { ...page, classGroups: p2.classGroups };
      } catch (_) {}
    }
    return { supported: false, reason: 'Calendar needs interactive menu navigation; use the app WebView fallback.', semesters: page.semesters, classGroups: page.classGroups };
  }
}

function markStage(data, s) { data.stages = [...(data.stages || []), s]; }
function normalizeServices(payload) {
  let list = [];
  if (Array.isArray(payload.services)) list = payload.services.slice();
  else if (payload.service) list = [payload.service];
  else if (payload.fastSyncItems) list = String(payload.fastSyncItems).split(',').map((x) => x.trim()).filter(Boolean);
  list = list.map((x) => String(x).trim()).filter(Boolean);
  if (!list.length) list = ['all'];
  for (const s of list) if (s !== 'all' && !ALL_SERVICES.includes(s)) throw new VtopError('bad_request', `Unknown service: ${s}. Known: all, ${ALL_SERVICES.join(', ')}`);
  return list;
}

async function runSync(payload) {
  if (!payload || !payload.username || !payload.password) {
    throw new VtopError('bad_request', 'username and password are required');
  }
  const session = new Session({ userAgent: payload.userAgent });
  const runner = new SyncRunner(session);
  return runner.run(payload);
}

module.exports = { runSync, expand, ALL_SERVICES };
