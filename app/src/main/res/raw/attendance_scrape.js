(function() {
    var response = {
        attendance: [],
        attendanceDetails: []
    };
    var semesterSubId = __SEMESTER_ID__;

    function txt(value) {
        return value == null ? '' : String(value).replace(/\s+/g, ' ').trim();
    }

    function lower(value) {
        return txt(value).toLowerCase();
    }

    function cells(row) {
        var output = [];
        var rowCells = row ? (row.cells || row.querySelectorAll('th,td')) : [];
        for (var i = 0; i < rowCells.length; ++i) {
            output.push(txt(rowCells[i].innerText || rowCells[i].textContent));
        }
        return output;
    }

    function rowsOf(table) {
        return table ? Array.prototype.slice.call(table.getElementsByTagName('tr')) : [];
    }

    function pick(values, index) {
        return index >= 0 && index < values.length ? values[index] : '';
    }

    function headingIndex(headings, pattern) {
        for (var i = 0; i < headings.length; ++i) {
            if (pattern.test(lower(headings[i]))) {
                return i;
            }
        }
        return -1;
    }

    function firstMatch(headings, patterns) {
        for (var i = 0; i < patterns.length; ++i) {
            var index = headingIndex(headings, patterns[i]);
            if (index !== -1) {
                return index;
            }
        }
        return -1;
    }

    function findEye(row) {
        var clickables = Array.prototype.slice.call(row.querySelectorAll(
            'a,button,input,i,span,img,[onclick],[role="button"],[data-toggle]'
        ));

        var eye = clickables.find(function(element) {
            var haystack = lower([
                element.getAttribute('class'),
                element.getAttribute('title'),
                element.getAttribute('aria-label'),
                element.getAttribute('alt'),
                element.getAttribute('id'),
                element.getAttribute('name'),
                element.getAttribute('onclick'),
                element.getAttribute('src'),
                element.innerHTML
            ].join(' '));
            return haystack.includes('eye') || haystack.includes('fa-eye') ||
                haystack.includes('view') || haystack.includes('detail');
        });

        if (eye) {
            return eye;
        }

        return clickables.find(function(element) {
            var haystack = lower([
                element.getAttribute('onclick'),
                element.getAttribute('href'),
                element.getAttribute('title'),
                element.getAttribute('aria-label'),
                element.innerHTML
            ].join(' '));
            return haystack.includes('attendance') || haystack.includes('detail') || haystack.includes('view');
        }) || null;
    }

    function scrapeDetailTable(table) {
        var tableRows = rowsOf(table);
        if (!tableRows.length) {
            return [];
        }

        var headings = cells(tableRows[0]);
        var start = 1;
        var headingText = lower(headings.join(' '));
        var hasHeader = tableRows[0].querySelector('th') ||
            /(date|day|time|slot|type|attend|status|present|absent)/.test(headingText);

        if (!hasHeader) {
            headings = [];
            start = 0;
        }

        var classDateIndex = firstMatch(headings, [/class.*date/, /attendance.*date/, /^date/, /date/]);
        var dayTimeIndex = firstMatch(headings, [/day.*time/, /time/, /day/, /session/]);
        var slotIndex = headingIndex(headings, /slot/);
        var attendanceTypeIndex = firstMatch(headings, [
            /attendance.*type/,
            /type.*attendance/,
            /attend.*type/,
            /type.*attend/,
            /class.*type/,
            /type/
        ]);
        var statusIndex = firstMatch(headings, [/status/, /present/, /absent/, /attendance/, /attended/]);
        var details = [];

        if (statusIndex === attendanceTypeIndex) {
            statusIndex = -1;
        }

        for (var i = start; i < tableRows.length; ++i) {
            var rowCells = cells(tableRows[i]);
            if (!rowCells.length || rowCells.join('').trim() === '') {
                continue;
            }
            if (headings.length && rowCells.join(' ') === headings.join(' ')) {
                continue;
            }

            var classDate = pick(rowCells, classDateIndex) || (classDateIndex === -1 && !headings.length ? pick(rowCells, 0) : '');
            var attendanceType = pick(rowCells, attendanceTypeIndex);
            var status = pick(rowCells, statusIndex);

            // Some VTOP versions combine these columns as "Attendance Date / Type".
            if (attendanceTypeIndex !== -1 && classDateIndex === attendanceTypeIndex && attendanceType.indexOf('/') !== -1) {
                var dateAndType = attendanceType.split('/');
                classDate = dateAndType[0].trim();
                attendanceType = dateAndType.slice(1).join('/').trim();
            }
            if (!attendanceType) {
                for (var j = 0; j < rowCells.length; ++j) {
                    if (/^(present|absent|attended|not attended|on duty|od|regular|extra|extra class)$/i.test(rowCells[j])) {
                        attendanceType = rowCells[j];
                        break;
                    }
                }
            }

            details.push({
                class_date: classDate,
                day_time: pick(rowCells, dayTimeIndex),
                slot: pick(rowCells, slotIndex),
                attendance_type: attendanceType,
                status: status,
                details: rowCells.join(' | ')
            });
        }

        return details;
    }

    function looksLikeDetailTable(table) {
        if (!table || table.id === 'getStudentDetails') {
            return false;
        }

        var tableRows = rowsOf(table);
        if (!tableRows.length) {
            return false;
        }

        var firstCells = cells(tableRows[0]);
        var headingText = lower(firstCells.join(' '));
        if (headingText.includes('course code') && headingText.includes('course title')) {
            return false;
        }
        if (/(class.*date|attendance.*date|day.*time|attendance.*type|type.*attendance|class.*type|slot|status|present|absent)/.test(headingText)) {
            return true;
        }
        if (tableRows[0].querySelector('th') && headingText.includes('date')) {
            return true;
        }

        for (var i = 1; i < tableRows.length && i < 4; ++i) {
            var rowText = lower(cells(tableRows[i]).join(' '));
            if (/\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}/.test(rowText) || /present|absent|on duty/.test(rowText)) {
                return true;
            }
        }
        return false;
    }

    function scrapeMatchingTables(root) {
        var output = [];
        var tables = root ? Array.prototype.slice.call(root.getElementsByTagName('table')) : [];

        if (root && root.getElementById) {
            var preferredTable = root.getElementById('StudentAttendanceDetailDataTable');
            if (preferredTable) {
                var preferredDetails = scrapeDetailTable(preferredTable);
                if (preferredDetails.length) {
                    var summaryTable = root.getElementById('StudentCourseDetailDataTable');
                    var summaryDetails = summaryTable ? scrapeDetailTable(summaryTable) : [];
                    var summaryAttendanceType = summaryDetails.length ? txt(summaryDetails[0].attendance_type) : '';
                    if (summaryAttendanceType) {
                        for (var preferredIndex = 0; preferredIndex < preferredDetails.length; ++preferredIndex) {
                            var preferredType = txt(preferredDetails[preferredIndex].attendance_type);
                            if (!preferredType || preferredType === txt(preferredDetails[preferredIndex].status)) {
                                preferredDetails[preferredIndex].attendance_type = summaryAttendanceType;
                            }
                        }
                    }
                    return preferredDetails;
                }
            }
        }

        for (var i = 0; i < tables.length; ++i) {
            if (!looksLikeDetailTable(tables[i])) {
                continue;
            }
            var scraped = scrapeDetailTable(tables[i]);
            if (scraped.length) {
                output = output.concat(scraped);
            }
        }
        return output;
    }

    function scrapeReturnedDetails(result) {
        if (!result) {
            return [];
        }

        if (typeof result === 'string') {
            if (result.indexOf('<') !== -1) {
                var returnedDoc = new DOMParser().parseFromString(result, 'text/html');
                if (!returnedDoc.querySelector('table')) {
                    returnedDoc = new DOMParser().parseFromString('<table>' + result + '</table>', 'text/html');
                }
                var returnedDetails = scrapeMatchingTables(returnedDoc);
                if (returnedDetails.length) {
                    return returnedDetails;
                }

                // Last resort for VTOP variants that rename or omit the detail table id/headings.
                var allTables = Array.prototype.slice.call(returnedDoc.getElementsByTagName('table'));
                for (var tableIndex = 0; tableIndex < allTables.length; ++tableIndex) {
                    var tableDetails = scrapeDetailTable(allTables[tableIndex]);
                    if (tableDetails.length) {
                        return tableDetails;
                    }
                }
                return [];
            }

            try {
                result = JSON.parse(result);
            } catch (e) {
                return [];
            }
        }

        if (result instanceof Element) {
            var resultTable = result.tagName === 'TABLE' ? result : result.querySelector('table');
            return resultTable ? scrapeDetailTable(resultTable) : [];
        }

        if (result.rows || result.cells) {
            return scrapeDetailTable(result.tagName === 'TABLE' ? result : result.closest('table'));
        }

        if (result.data && typeof result.data === 'string') {
            return scrapeReturnedDetails(result.data);
        }

        if (result.html && typeof result.html === 'string') {
            return scrapeReturnedDetails(result.html);
        }

        return [];
    }

    function authorizedId() {
        return $('#authorizedIDX').val() || $('#authorizedID').val() || $('input[name="authorizedID"]').val() || '';
    }

    function onclickArguments(onclick, functionName, argumentCount) {
        var normalized = txt(onclick).replace(/&#39;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, '&');
        var pattern = functionName + '\\s*\\(\\s*';
        var valueIndexes = [];
        var groupNumber = 1;

        for (var i = 0; i < argumentCount; ++i) {
            if (i > 0) {
                pattern += '\\s*,\\s*';
            }
            pattern += '(["\\\'])(.*?)\\' + groupNumber + '\\s*';
            valueIndexes.push(groupNumber + 1);
            groupNumber += 2;
        }

        var match = normalized.match(new RegExp(pattern));
        if (!match) {
            return [];
        }
        return valueIndexes.map(function(index) {
            return match[index] || '';
        });
    }

    function requestAttendanceDetails(extraData) {
        var requestData = {
            _csrf: $('input[name="_csrf"]').val(),
            semesterSubId: semesterSubId,
            authorizedID: authorizedId(),
            x: new Date().toUTCString()
        };
        for (var key in extraData) {
            if (Object.prototype.hasOwnProperty.call(extraData, key)) {
                requestData[key] = extraData[key];
            }
        }

        var returned = '';
        $.ajax({
            type: 'POST',
            url: 'processViewAttendanceDetail',
            data: $.param(requestData),
            async: false,
            success: function(res) {
                returned = res;
            }
        });
        return scrapeReturnedDetails(returned);
    }

    var timetableClassNumbers = null;

    function slotKey(value) {
        var slotCell = txt(value);
        if (!slotCell) {
            return '';
        }

        // Slot-venue cells are rendered as "A1+TA1 - AB1 - 101"; use the first slot.
        var slotPart = slotCell.split('-')[0];
        return slotPart.split('+')[0].trim().toUpperCase();
    }

    function timetableClassNumberMap() {
        if (timetableClassNumbers) {
            return timetableClassNumbers;
        }

        var empty = Object.create(null);
        var returned = '';
        try {
            var data = '_csrf=' + $('input[name="_csrf"]').val() + '&semesterSubId=' + semesterSubId + '&authorizedID=' + authorizedId();
            $.ajax({
                type: 'POST',
                url: 'processViewTimeTable',
                data: data,
                async: false,
                success: function(res) {
                    returned = res;
                }
            });
        } catch (e) {
            return empty;
        }

        if (!returned) {
            return empty;
        }

        var doc = new DOMParser().parseFromString(String(returned), 'text/html');
        var studentDetails = doc.getElementById('studentDetailsList');
        if (!studentDetails) {
            return empty;
        }

        var tables = studentDetails.getElementsByTagName('table');
        if (!tables.length) {
            return empty;
        }

        var tableRows = rowsOf(tables[0]);
        var classNumberIndex = -1;
        var slotIndex = -1;
        var headerRowIndex = -1;

        for (var headerRow = 0; headerRow < tableRows.length && headerRow < 4; ++headerRow) {
            var headerCells = cells(tableRows[headerRow]);
            for (var i = 0; i < headerCells.length; ++i) {
                if (classNumberIndex === -1 && isClassNumberHeading(headerCells[i])) {
                    classNumberIndex = i;
                }
                if (slotIndex === -1 && /slot/.test(lower(headerCells[i]))) {
                    slotIndex = i;
                }
            }

            if (classNumberIndex !== -1 && slotIndex !== -1) {
                headerRowIndex = headerRow;
                break;
            }
        }

        if (classNumberIndex === -1 || slotIndex === -1 || headerRowIndex === -1) {
            return empty;
        }

        var output = Object.create(null);
        for (var rowIndex = headerRowIndex + 1; rowIndex < tableRows.length; ++rowIndex) {
            var rowCells = cells(tableRows[rowIndex]);
            if (rowCells.length <= Math.max(classNumberIndex, slotIndex)) {
                continue;
            }

            var classNumber = pick(rowCells, classNumberIndex);
            var key = slotKey(pick(rowCells, slotIndex));
            if (!classNumber || !key || isClassNumberHeading(classNumber)) {
                continue;
            }

            if (!output[key]) {
                output[key] = classNumber;
            }
        }

        var hasClassNumbers = false;
        for (var outputKey in output) {
            if (Object.prototype.hasOwnProperty.call(output, outputKey)) {
                hasClassNumbers = true;
                break;
            }
        }
        if (hasClassNumbers) {
            timetableClassNumbers = output;
            return timetableClassNumbers;
        }
        return empty;
    }

    function timetableClassNumberForSlot(slot) {
        var key = slotKey(slot);
        if (!key) {
            return '';
        }
        return timetableClassNumberMap()[key] || '';
    }

    function isClassNumberHeading(value) {
        var heading = lower(value);
        return /class.*number/.test(heading) ||
            /class.*no/.test(heading) ||
            /class.*id/.test(heading) ||
            /course.*id/.test(heading);
    }

    function findClassNumberInTable(table) {
        var tableRows = rowsOf(table);
        if (!tableRows.length) {
            return '';
        }

        var headings = cells(tableRows[0]);
        var classNumberIndex = -1;
        for (var i = 0; i < headings.length; ++i) {
            if (isClassNumberHeading(headings[i])) {
                classNumberIndex = i;
                break;
            }
        }

        if (classNumberIndex !== -1) {
            // Prefer an ordinary header + data-row table.
            for (var rowIndex = 1; rowIndex < tableRows.length; ++rowIndex) {
                var value = pick(cells(tableRows[rowIndex]), classNumberIndex);
                if (value) {
                    return value;
                }
            }

            // Also accept "Class Number | value" key/value rows and inline values.
            var headerCells = cells(tableRows[0]);
            var inlineValue = txt(headerCells[classNumberIndex])
                .replace(/class.*number/i, '')
                .replace(/class.*no/i, '')
                .replace(/class.*id/i, '')
                .replace(/course.*id/i, '')
                .replace(/^[\s:#\-]+/, '')
                .trim();
            if (inlineValue && !isClassNumberHeading(inlineValue)) {
                return inlineValue;
            }
            if (pick(headerCells, classNumberIndex + 1)) {
                return pick(headerCells, classNumberIndex + 1);
            }
            if (tableRows.length > 1) {
                var nextRow = cells(tableRows[1]);
                if (pick(nextRow, classNumberIndex)) {
                    return pick(nextRow, classNumberIndex);
                }
                if (pick(nextRow, 0)) {
                    return pick(nextRow, 0);
                }
            }
        }

        // Last-resort key/value scan for VTOP variants that omit <th>.
        for (var i = 0; i < tableRows.length; ++i) {
            var rowCells = cells(tableRows[i]);
            for (var j = 0; j < rowCells.length; ++j) {
                if (!isClassNumberHeading(rowCells[j])) {
                    continue;
                }
                var remainder = txt(rowCells[j])
                    .replace(/class.*number/i, '')
                    .replace(/class.*no/i, '')
                    .replace(/class.*id/i, '')
                    .replace(/course.*id/i, '')
                    .replace(/^[\s:#\-]+/, '')
                    .trim();
                if (remainder && !isClassNumberHeading(remainder)) {
                    return remainder;
                }
                if (pick(rowCells, j + 1)) {
                    return pick(rowCells, j + 1);
                }
                if (tableRows[i + 1]) {
                    var nextRow = cells(tableRows[i + 1]);
                    if (pick(nextRow, j)) {
                        return pick(nextRow, j);
                    }
                    if (pick(nextRow, 0)) {
                        return pick(nextRow, 0);
                    }
                }
            }
        }
        return '';
    }

    function findClassNumberInTables(root) {
        var tables = root ? Array.prototype.slice.call(root.getElementsByTagName('table')) : [];
        // Prefer the per-class attendance table.
        for (var i = 0; i < tables.length; ++i) {
            if (tables[i].id === 'StudentAttendanceDetailDataTable' || tables[i].id === 'StudentCourseDetailDataTable') {
                var preferred = findClassNumberInTable(tables[i]);
                if (preferred) {
                    return preferred;
                }
            }
        }
        for (var i = 0; i < tables.length; ++i) {
            var value = findClassNumberInTable(tables[i]);
            if (value) {
                return value;
            }
        }
        return '';
    }

    function classNumberFromRow(row, headings, rowCells, doc, slot) {
        var value = '';
        for (var i = 0; i < headings.length; ++i) {
            if (isClassNumberHeading(headings[i])) {
                value = pick(rowCells, i);
                break;
            }
        }

        var eye = findEye(row);
        var onclick = eye ? txt(eye.getAttribute('onclick')) : '';

        // The timetable's course table has the authoritative class number.
        var timetableNumber = timetableClassNumberForSlot(slot);
        if (timetableNumber) {
            return timetableNumber;
        }

        if (value) {
            return value;
        }

        var openedTableNumber = findClassNumberInTables(doc);
        if (openedTableNumber) {
            return openedTableNumber;
        }

        if (onclick) {
            var processViewArguments = onclickArguments(onclick, 'processViewAttendanceDetail', 2);
            if (processViewArguments.length === 2) {
                return processViewArguments[0];
            }
            var callStudentArguments = onclickArguments(onclick, 'callStudentAttendanceDetailDisplay', 4);
            if (callStudentArguments.length === 4) {
                return callStudentArguments[2];
            }
        }
        return '';
    }

    function scrapeRowDetails(doc, row, rowIndex) {
        var localTables = Array.prototype.slice.call(row.querySelectorAll('table'));
        for (var i = 0; i < localTables.length; ++i) {
            var localDetails = scrapeDetailTable(localTables[i]);
            if (localDetails.length) {
                return localDetails;
            }
        }

        var eye = findEye(row);
        if (!eye) {
            return [];
        }

        var onclick = txt(eye.getAttribute('onclick')).replace(/^javascript:/i, '');
        var href = txt(eye.getAttribute('href'));
        var evalResult = null;

        // VIT Chennai renders: processViewAttendanceDetail('<classId>', '<slotName>').
        var processViewArguments = onclickArguments(onclick, 'processViewAttendanceDetail', 2);
        if (processViewArguments.length === 2) {
            var processViewDetails = requestAttendanceDetails({
                classId: processViewArguments[0],
                slotName: processViewArguments[1],
                slot: processViewArguments[1]
            });
            if (processViewDetails.length) {
                return processViewDetails;
            }
        }

        // VIT VTOP variants render:
        // callStudentAttendanceDetailDisplay('<semester>', '<registerNumber>', '<courseId>', '<courseType>').
        var callStudentArguments = onclickArguments(onclick, 'callStudentAttendanceDetailDisplay', 4);
        if (callStudentArguments.length === 4) {
            var callStudentDetails = requestAttendanceDetails({
                semesterSubId: callStudentArguments[0] || semesterSubId,
                registerNumber: callStudentArguments[1],
                registrationNumber: callStudentArguments[1],
                courseId: callStudentArguments[2],
                courseType: callStudentArguments[3]
            });
            if (callStudentDetails.length) {
                return callStudentDetails;
            }
        }

        if (onclick && !/^void\s*\(\s*0\s*\)\s*;?$/i.test(onclick)) {
            try {
                evalResult = (function() {
                    return eval(onclick);
                }).call(eye);
            } catch (e) {
                try {
                    eye.click();
                } catch (ignored) {
                }
            }
        } else if (/^javascript:/i.test(href)) {
            try {
                evalResult = (function() {
                    return eval(href.replace(/^javascript:/i, ''));
                }).call(eye);
            } catch (e) {
                try {
                    eye.click();
                } catch (ignored) {
                }
            }
        } else if (href && href !== '#' && !/^\s*$/.test(href)) {
            try {
                var returned;
                $.ajax({
                    type: 'GET',
                    url: href,
                    async: false,
                    success: function(res) {
                        returned = res;
                    }
                });
                return scrapeReturnedDetails(returned);
            } catch (e) {
                return [];
            }
        } else {
            try {
                eye.click();
            } catch (e) {
                return [];
            }
        }

        var returnedDetails = scrapeReturnedDetails(evalResult);
        if (returnedDetails.length) {
            return returnedDetails;
        }

        var scannedDetails = scrapeMatchingTables(document).concat(scrapeMatchingTables(doc));
        return scannedDetails;
    }

    var data = '_csrf=' + $('input[name="_csrf"]').val() + '&semesterSubId=' + semesterSubId + '&authorizedID=' + $('#authorizedIDX').val();
    $.ajax({
        type: 'POST',
        url: 'processViewStudentAttendance',
        data: data,
        async: false,
        success: function(res) {
            var doc = new DOMParser().parseFromString(res, 'text/html');
            var table = doc.getElementById('getStudentDetails');
            var tableRows = table ? table.getElementsByTagName('tr') : [];
            if (tableRows.length < 2) {
                return;
            }

            var headings = cells(tableRows[0]);
            var courseTypeIndex = -1;
            var courseDetailIndex = -1;
            var slotIndex = -1;
            var classDetailIndex = -1;
            var attendedIndex = -1;
            var totalIndex = -1;
            var percentageIndex = -1;
            var attendanceTypeIndex = -1;

            for (var i = 0; i < headings.length; ++i) {
                var heading = lower(headings[i]);
                if (heading.includes('course') && heading.includes('type')) {
                    courseTypeIndex = i;
                } else if (heading.includes('course') && heading.includes('detail')) {
                    courseDetailIndex = i;
                } else if (heading.includes('slot')) {
                    slotIndex = i;
                } else if (heading.includes('class') && heading.includes('detail')) {
                    classDetailIndex = i;
                } else if (heading.includes('attended')) {
                    attendedIndex = i;
                } else if (heading.includes('total')) {
                    totalIndex = i;
                } else if (heading.includes('percentage')) {
                    percentageIndex = i;
                } else if ((heading.includes('attendance') || heading.includes('class')) && heading.includes('type')) {
                    attendanceTypeIndex = i;
                } else if (heading === 'type' || heading === 'attendance type') {
                    attendanceTypeIndex = i;
                }
            }

            if ((courseTypeIndex === -1 && courseDetailIndex === -1) ||
                (slotIndex === -1 && classDetailIndex === -1) || attendedIndex === -1 ||
                totalIndex === -1 || percentageIndex === -1) {
                return;
            }

            for (var rowIndex = 1; rowIndex < tableRows.length; ++rowIndex) {
                var row = tableRows[rowIndex];
                var rowCells = cells(row);
                var requiredIndex = Math.max(courseTypeIndex, courseDetailIndex, slotIndex, classDetailIndex, attendedIndex, totalIndex, percentageIndex);
                if (rowCells.length <= requiredIndex) {
                    continue;
                }

                var attendanceObject = {};
                attendanceObject.course_type = rowCells[courseTypeIndex === -1 ? courseDetailIndex : courseTypeIndex];
                if (slotIndex !== -1) {
                    attendanceObject.slot = rowCells[slotIndex].split('+')[0].trim();
                } else {
                    var classDetails = rowCells[classDetailIndex].trim().split(/\s+-\s+/);
                    if (classDetails.length < 2) {
                        continue;
                    }
                    attendanceObject.slot = classDetails[1].split('+')[0].trim();
                }
                attendanceObject.attended = parseInt(rowCells[attendedIndex], 10) || 0;
                attendanceObject.total = parseInt(rowCells[totalIndex], 10) || 0;
                attendanceObject.percentage = parseInt(rowCells[percentageIndex], 10) || 0;
                attendanceObject.attendance_type = pick(rowCells, attendanceTypeIndex);
                attendanceObject.attendance_details = scrapeRowDetails(doc, row, rowIndex);
                attendanceObject.class_number = classNumberFromRow(row, headings, rowCells, doc, attendanceObject.slot);
                response.attendance.push(attendanceObject);
            }
        }
    });

    return response;
})();
