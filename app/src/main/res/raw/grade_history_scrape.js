(function() {
    var response = {
        semesterSubId: __SEMESTER_ID__,
        semesterName: __SEMESTER_NAME__,
        semesters: [],
        courses: [],
        gpa: null,
        error: ''
    };

    var scrapeDetails = __SCRAPE_DETAILS__;

    function txt(value) {
        return value == null ? '' : String(value).replace(/\s+/g, ' ').trim();
    }

    function lower(value) {
        return txt(value).toLowerCase();
    }

    function num(value) {
        var n = parseFloat(txt(value));
        return isNaN(n) ? null : n;
    }

    function cells(row) {
        var output = [];
        if (!row) {
            return output;
        }

        var rowCells = row.cells || row.querySelectorAll('th,td');
        for (var i = 0; i < rowCells.length; ++i) {
            output.push(txt(rowCells[i].innerText || rowCells[i].textContent));
        }
        return output;
    }

    function rowsOf(table) {
        return table ? Array.prototype.slice.call(table.getElementsByTagName('tr')) : [];
    }

    function renderedCol(row, name) {
        if (!row) {
            return -1;
        }

        var wanted = name.toLowerCase();
        var rowCells = row.cells || [];
        var col = 0;

        for (var i = 0; i < rowCells.length; ++i) {
            var text = lower(rowCells[i].innerText || rowCells[i].textContent);
            if (text.includes(wanted)) {
                return col;
            }

            var span = parseInt(rowCells[i].getAttribute('colspan') || '1', 10);
            if (isNaN(span) || span < 1) {
                span = 1;
            }
            col += span;
        }

        return -1;
    }

    function findTable(doc, needle) {
        var tables = doc.getElementsByTagName('table');
        var wanted = needle.toLowerCase();

        for (var i = 0; i < tables.length; ++i) {
            var rows = rowsOf(tables[i]);
            for (var j = 0; j < rows.length && j < 3; ++j) {
                var rowCells = cells(rows[j]);
                for (var k = 0; k < rowCells.length; ++k) {
                    if (rowCells[k].toLowerCase().includes(wanted)) {
                        return tables[i];
                    }
                }
            }
        }

        return null;
    }

    function findCsrf() {
        var input = document.querySelector('input[name="_csrf"]');
        if (input && input.value) {
            return input.value;
        }

        var inline = document.querySelectorAll('script:not([src])');
        for (var i = 0; i < inline.length; ++i) {
            var match = (inline[i].textContent || '').match(/var\s+csrfValue\s*=\s*"([^"]+)"/);
            if (match) {
                return match[1];
            }
        }

        return '';
    }

    function authorizedID() {
        var el = document.getElementById('authorizedIDX');
        if (el && el.value) {
            return el.value;
        }

        el = document.getElementById('authorizedID');
        if (el && el.value) {
            return el.value;
        }

        var input = document.querySelector('input[name="authorizedID"]');
        return input ? input.value : '';
    }

    function encodeForm(data) {
        var parts = [];
        for (var key in data) {
            if (Object.prototype.hasOwnProperty.call(data, key)) {
                parts.push(encodeURIComponent(key) + '=' + encodeURIComponent(data[key] == null ? '' : String(data[key])));
            }
        }
        return parts.join('&');
    }

    function post(url, data) {
        var result = '';
        var errorMessage = '';

        try {
            var xhr = new XMLHttpRequest();
            xhr.open('POST', url, false);   // synchronous
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded; charset=UTF-8');
            xhr.send(encodeForm(data));
            result = xhr.responseText == null ? '' : String(xhr.responseText);
            if (xhr.status < 200 || xhr.status >= 300) {
                errorMessage = 'HTTP ' + xhr.status;
            }
        } catch (e) {
            errorMessage = String(e);
        }

        return { html: result, error: errorMessage };
    }

    var auth = authorizedID();
    var csrf = findCsrf();
    var semesterSubId = response.semesterSubId || '';

    // Fetch the grade view page to read available semesters. Only needed for
    // the listing call (no semesterSubId): per-semester scans already know
    // their semester, so skip this extra request for every semester scanned.
    if (!semesterSubId) {
        var renderResponse = post('examinations/examGradeView/StudentGradeView', {
            verifyMenu: 'true',
            authorizedID: auth,
            _csrf: csrf,
            nocache: '@(new Date().getTime())'
        });

        if (renderResponse.error) {
            response.error = renderResponse.error;
        }

        var renderDoc = new DOMParser().parseFromString(renderResponse.html || '', 'text/html');
        var select = renderDoc.getElementById('semesterSubId');

        if (select) {
            var options = select.getElementsByTagName('option');
            for (var i = 0; i < options.length; ++i) {
                var value = options[i].value || options[i].getAttribute('value') || '';
                if (!value) {
                    continue;
                }

                response.semesters.push({
                    id: value,
                    name: txt(options[i].innerText || options[i].textContent).replace(/\s+/g, ' ')
                });
            }
        }

        return response;
    }

    // Fetch grades for the requested semester.
    var gradeResponse = post('examinations/examGradeView/doStudentGradeView', {
        authorizedID: auth,
        semesterSubId: semesterSubId,
        _csrf: csrf
    });

    if (gradeResponse.error) {
        response.error = gradeResponse.error;
        return response;
    }

    var doc = new DOMParser().parseFromString(gradeResponse.html || '', 'text/html');
    var table = findTable(doc, 'Course Code');

    if (!table) {
        response.error = 'Could not find grade table.';
        return response;
    }

    var rows = rowsOf(table);
    var headerRow = null;
    var headerIndex = -1;

    for (var i = 0; i < rows.length; ++i) {
        if (renderedCol(rows[i], 'Course Code') >= 0) {
            headerRow = rows[i];
            headerIndex = i;
            break;
        }
    }

    if (!headerRow) {
        response.error = 'Could not find grade table headers.';
        return response;
    }

    var courseCodeCol = renderedCol(headerRow, 'Course Code');
    var courseTitleCol = renderedCol(headerRow, 'Course Title');
    var courseTypeCol = renderedCol(headerRow, 'Course Type');
    var creditsCol = renderedCol(headerRow, 'Credits');
    var gradingTypeCol = renderedCol(headerRow, 'Grading Type');
    var grandTotalCol = renderedCol(headerRow, 'Grand Total');
    var gradeCol = renderedCol(headerRow, 'Grade');

    var pick = function(values, index) {
        return index >= 0 && index < values.length ? values[index] : '';
    };

    var pickNum = function(values, index) {
        var value = num(pick(values, index));
        return value == null ? 0 : value;
    };

    var rawCourses = [];

    for (var i = headerIndex + 1; i < rows.length; ++i) {
        var row = rows[i];
        var button = row.querySelector('button');
        if (!button) {
            continue;
        }

        var onclick = button.getAttribute('onclick') || '';
        if (onclick.indexOf('getGradeViewDetails') < 0) {
            continue;
        }

        var courseIdMatch = onclick.match(/getGradeViewDetails\s*\(\s*'([^']+)'/) ||
            onclick.match(/getGradeViewDetails\s*\(\s*"([^"]+)"/);
        var courseId = courseIdMatch ? courseIdMatch[1] : '';

        var rowCells = cells(row);
        var style = (row.getAttribute('style') || '').toLowerCase();

        rawCourses.push({
            courseId: courseId,
            courseCode: pick(rowCells, courseCodeCol),
            courseTitle: pick(rowCells, courseTitleCol),
            courseType: pick(rowCells, courseTypeCol),
            creditL: pickNum(rowCells, creditsCol),
            creditP: pickNum(rowCells, creditsCol + 1),
            creditJ: pickNum(rowCells, creditsCol + 2),
            creditC: pickNum(rowCells, creditsCol + 3),
            gradingType: pick(rowCells, gradingTypeCol),
            grandTotal: pickNum(rowCells, grandTotalCol),
            grade: pick(rowCells, gradeCol),
            notCountedInGpa: style.includes('c0d8c0'),
            details: null
        });
    }

    // GPA for the semester.
    var allRows = doc.getElementsByTagName('tr');
    for (var i = 0; i < allRows.length; ++i) {
        var rowText = txt(allRows[i].innerText || allRows[i].textContent);
        if (rowText.toUpperCase().indexOf('GPA') < 0) {
            continue;
        }

        var gpaMatch = rowText.match(/GPA\s*:\s*([\d.]+)/i);
        if (gpaMatch) {
            response.gpa = parseFloat(gpaMatch[1]);
            break;
        }
    }

    function fetchDetails(course) {
        if (!course.courseId) {
            return;
        }

        var detailResponse = post('examinations/examGradeView/getGradeViewDetails', {
            authorizedID: auth,
            x: new Date().toUTCString(),
            semesterSubId: semesterSubId,
            courseId: course.courseId,
            _csrf: csrf
        });

        if (detailResponse.error) {
            return;
        }

        var detailDoc = new DOMParser().parseFromString(detailResponse.html || '', 'text/html');

        var details = {
            classStrength: null,
            gradingStrength: null,
            mean: null,          // class average
            sd: null,            // standard deviation
            ranges: [],          // grade wise ranges
            sGradePolicy: false,
            classNumber: '',
            courseType: '',
            assessments: [],     // assessment wise marks
            scoredTotal: null
        };

        // ---- Class statistics + grade ranges ----
        var statsTable = findTable(detailDoc, 'Class Strength');
        if (statsTable) {
            var statsRows = rowsOf(statsTable);
            var lettersRow = null;
            var statsDataRow = null;
            var statsDataIndex = -1;

            for (var i = 0; i < statsRows.length; ++i) {
                var rc = cells(statsRows[i]);
                var lowered = [];
                for (var k = 0; k < rc.length; ++k) lowered.push(rc[k].toLowerCase());

                if (lettersRow === null && lowered.indexOf('s') >= 0 && lowered.indexOf('a') >= 0 && lowered.indexOf('b') >= 0) {
                    lettersRow = statsRows[i];
                }

                if (num(rc[0]) !== null && num(rc[1]) !== null) {
                    statsDataRow = statsRows[i];
                    statsDataIndex = i;
                    break;
                }
            }

            if (statsDataRow) {
                var statsCells = cells(statsDataRow);
                details.classStrength = num(statsCells[0]);
                details.gradingStrength = num(statsCells[1]);
                details.mean = num(statsCells[2]);   // class average
                details.sd = num(statsCells[3]);     // standard deviation

                var letters = lettersRow ? cells(lettersRow).slice(0, 7) : ['S', 'A', 'B', 'C', 'D', 'E', 'F'];
                var rangeCells = statsCells.slice(4, 11);

                for (var k = 0; k < rangeCells.length; ++k) {
                    var rawRange = rangeCells[k] || '';
                    var cleanRange = rawRange.replace(/\s*#\s*$/, '').trim();

                    if (rawRange.indexOf('#') >= 0) {
                        details.sGradePolicy = true;
                    }

                    details.ranges.push({
                        grade: letters[k] || '',
                        range: cleanRange
                    });
                }
            }
        }

        // ---- Assessment wise marks ----
        var marksTable = findTable(detailDoc, 'Mark Title');
        if (marksTable) {
            var marksRows = rowsOf(marksTable);
            var headerRow = null;
            var headerIndex = -1;

            for (var i = 0; i < marksRows.length; ++i) {
                if (renderedCol(marksRows[i], 'Mark Title') >= 0) {
                    headerRow = marksRows[i];
                    headerIndex = i;
                    break;
                }
            }

            if (headerRow) {
                var slNoCol = renderedCol(headerRow, 'Sl.No');
                var titleCol = renderedCol(headerRow, 'Mark Title');
                var maxCol = renderedCol(headerRow, 'Max. Mark') >= 0 ? renderedCol(headerRow, 'Max. Mark') : renderedCol(headerRow, 'Max');
                var weightageCol = renderedCol(headerRow, 'Weightage %') >= 0 ? renderedCol(headerRow, 'Weightage %') : renderedCol(headerRow, 'Weightage');
                var statusCol = renderedCol(headerRow, 'Status');
                var scoredCol = renderedCol(headerRow, 'Scored Mark') >= 0 ? renderedCol(headerRow, 'Scored Mark') : renderedCol(headerRow, 'Scored');
                var weightageMarkCol = renderedCol(headerRow, 'Weightage Mark');

                // Meta row above header: class number + course type
                if (headerIndex > 0) {
                    var metaCells = cells(marksRows[headerIndex - 1]);
                    if (metaCells.length >= 1) {
                        details.classNumber = txt(metaCells[0]).replace(/^Class\s*Number\s*:\s*/i, '');
                    }
                    if (metaCells.length >= 2) {
                        details.courseType = txt(metaCells[1]).replace(/^Course\s*Type\s*:\s*/i, '');
                    }
                }

                for (var i = headerIndex + 1; i < marksRows.length; ++i) {
                    var assessmentCells = cells(marksRows[i]);
                    if (assessmentCells.length === 0) {
                        continue;
                    }

                    var firstCell = lower(assessmentCells[0]);
                    var secondCell = assessmentCells.length > 1 ? lower(assessmentCells[1]) : '';

                    if (firstCell === 'completed' || firstCell === 'total' || secondCell === 'total') {
                        var lastCell = assessmentCells[assessmentCells.length - 1];
                        details.scoredTotal = num(lastCell);
                        break;
                    }

                    var slNoCell = pick(assessmentCells, slNoCol);
                    if (num(slNoCell) === null) {
                        // total row or section row
                        if (firstCell === 'completed') {
                            details.scoredTotal = num(assessmentCells[assessmentCells.length - 1]);
                        }
                        continue;
                    }

                    details.assessments.push({
                        title: pick(assessmentCells, titleCol),
                        maxMark: num(pick(assessmentCells, maxCol)),
                        weightage: num(pick(assessmentCells, weightageCol)),
                        status: pick(assessmentCells, statusCol),
                        scoredMark: num(pick(assessmentCells, scoredCol)),
                        weightageMark: num(pick(assessmentCells, weightageMarkCol))
                    });
                }
            }
        }

        course.details = details;
    }

    if (scrapeDetails) {
        for (var i = 0; i < rawCourses.length; ++i) {
            fetchDetails(rawCourses[i]);
        }
    }

    response.courses = rawCourses;
    return response;
})();
