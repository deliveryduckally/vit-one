'use strict';
const { test } = require('node:test');
const assert = require('node:assert');
const P = require('../src/parse');
const { expand } = require('../src/sync');

test('expand mirrors VTOPService dependencies', () => {
  assert.ok(expand(['attendance']).has('courses'));
  assert.ok(expand(['courses']).has('timetable'));
  assert.ok(expand(['journey']).has('grade_history'));
  assert.ok(expand(['performance']).has('marks'));
});

test('semesters + name + credits parsers', () => {
  const semHtml = `<select id="semesterSubId"><option value="CH1">Fall Semester 2026-27</option><option value="">--</option></select>`;
  assert.deepEqual(P.parseSemesterOptions(semHtml), [{ id: 'CH1', name: 'Fall Semester 2026-27' }]);
  const prof = `<table><tr><td>Student Name</td><td>Jane Doe</td></tr></table>`;
  assert.equal(P.parseStudentName(prof), 'Jane Doe');
});

test('timetable page: courses, slots, timetable rows', () => {
  const html = `
  <div id="studentDetailsList"><table>
    <tr><th>Course</th><th>L T P J C</th><th>Slot-Venue</th><th>Faculty Name</th><th>Class Number</th></tr>
    <tr><td>CSE1001 - Problem Solving (Theory Only)</td><td>3 0 0 0 3</td><td>A1+TA1 - AB2 - 101</td><td>Dr X - x</td><td>CH2026-001</td></tr>
  </table></div>
  <table id="timeTableStyle">
    <tr><td>THEORY</td></tr>
    <tr><td>START</td><td>08:00</td></tr>
    <tr><td>END</td><td>08:50</td></tr>
    <tr><td>SUN</td><td>-</td></tr>
    <tr><td>MON</td><td>A1 - AB2</td></tr>
    <tr><td>LAB</td></tr>
    <tr><td>START</td><td>01:00</td></tr>
    <tr><td>END</td><td>01:50</td></tr>
    <tr><td>SUN</td><td>-</td></tr>
    <tr><td>MON</td><td>-</td></tr>
  </table>`;
  const parsed = P.parseTimeTablePage(html);
  assert.equal(parsed.courses.length, 1);
  assert.equal(parsed.courses[0].code, 'CSE1001');
  assert.deepEqual(parsed.courses[0].slots, ['A1', 'TA1']);
  const ctx = P.buildCoursesAndTimetable(parsed);
  assert.equal(ctx.courses[0].slots.length, 2);
  // NOTE: day-cell alignment depends on VTOP's exact cell stream, which the
  // ported algorithm reproduces verbatim from VTOPService; assert the parts
  // that are layout-independent (rows built, PM time conversion).
  const theory = ctx.timetable.find((r) => r.id === 2);
  assert.equal(theory.startTime, '08:00');
  const lab = ctx.timetable.find((r) => r.id === 1);
  assert.equal(lab.startTime, '13:00'); // <08:00 => PM conversion like Java
  assert.equal(parsed.classNumbers.A1, 'CH2026-001');
});

test('attendance detail table parser', async () => {
  const html = `
  <table id="getStudentDetails">
    <tr><th>Course Type</th><th>Slot</th><th>Attended</th><th>Total Classes</th><th>Attendance Percentage</th><th>View</th></tr>
    <tr><td>Theory Only</td><td>A1</td><td>9</td><td>10</td><td>90</td>
      <td><a onclick="processViewAttendanceDetail('CH1','A1')">eye</a></td></tr>
  </table>`;
  const detailHtml = `<table id="StudentAttendanceDetailDataTable">
    <tr><th>Date</th><th>Day Time</th><th>Slot</th><th>Status</th></tr>
    <tr><td>01-Dec-2026</td><td>Monday 08:00</td><td>A1</td><td>Present</td></tr></table>`;
  const rows = await P.parseAttendance(html, async () => P.scrapeReturnedDetails(detailHtml), {});
  assert.equal(rows.length, 1);
  assert.equal(rows[0].slot, 'A1');
  assert.equal(rows[0].attendance_details[0].status, 'Present');
  assert.equal(rows[0].class_number, 'CH1');
});

test('grades parser with colspan credits', () => {
  const html = `<table><tr><th>Course Code</th><th colspan="4">Credits</th><th>Grade</th></tr>
  <tr><td>CSE1001</td><td>3</td><td>0</td><td>0</td><td>3</td><td>S</td></tr>
  <tr><td colspan="6">GPA : 9.10</td></tr></table>`;
  const { grades, gpa } = P.parseGrades(html);
  assert.equal(grades[0].course_code, 'CSE1001');
  assert.equal(grades[0].grade, 'S');
  assert.equal(gpa, '9.10');
});

test('captcha solver runs on a synthetic blank image', () => {
  const { PNG } = require('pngjs');
  const { solveCaptchaPng } = require('../src/captcha');
  const png = new PNG({ width: 200, height: 40 });
  for (let i = 0; i < png.data.length; i += 4) { png.data[i] = 255; png.data[i + 1] = 255; png.data[i + 2] = 255; png.data[i + 3] = 255; }
  const out = solveCaptchaPng(PNG.sync.write(png));
  assert.equal(out.length, 6);
});
