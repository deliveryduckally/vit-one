(function() {
    window.__acalDone = false;
    window.__acalError = null;
    window.__acal = null;

    var desiredSemester = __SEMESTER_NAME__;

    function finish(err, result) {
        window.__acalError = err ? String(err && err.message ? err.message : err) : null;
        window.__acal = result || null;
        window.__acalDone = true;
        try {
            if (window.Android && Android.onAcademicCalendarDone) {
                Android.onAcademicCalendarDone(JSON.stringify({
                    error: window.__acalError,
                    result: window.__acal
                }));
            }
        } catch (e) {}
    }

    function waitFor(cond, timeoutMs, cb) {
        var t0 = Date.now();
        (function poll() {
            var ok = false;
            try { ok = cond(); } catch (e) { ok = false; }
            if (ok) return cb(null);
            if (Date.now() - t0 > timeoutMs) {
                var extra = '';
                try { extra = diag(); } catch (e) {}
                return cb(new Error('timeout waiting for calendar page; ' + extra));
            }
            setTimeout(poll, 300);
        })();
    }

    function fireChange(el) {
        try { el.dispatchEvent(new Event('change', { bubbles: true })); } catch (e) {}
        try { if (window.jQuery) jQuery(el).trigger('change'); } catch (e) {}
    }

    // CSP-safe click (see vit-timetable-export-plugin): dispatching a custom
    // 'reset' event whose inline handler calls this.click() avoids the
    // javascript:-URL CSP block that plain .click() from injected JS hits.
    function smartClick(el) {
        try {
            el.setAttribute('onreset',
                "$(document).ajaxStop(function(){ $(this).unbind('ajaxStop'); });" +
                "this.click(); this.removeAttribute('onreset');");
            el.dispatchEvent(new CustomEvent('reset'));
        } catch (e) {
            try { el.click(); } catch (e2) {}
        }
    }

    var link = document.querySelector('a[data-url="academics/common/CalendarPreview"]');
    if (link) {
        smartClick(link);
    }
    // The side menu renders asynchronously after login; keep retrying the
    // click until the calendar page (with its semester select) appears.
    var retryTimer = setInterval(function() {
        if (document.getElementById('semesterSubId')) {
            clearInterval(retryTimer);
            return;
        }
        var l = document.querySelector('a[data-url="academics/common/CalendarPreview"]');
        if (l) smartClick(l);
    }, 1500);

    function diag() {
        var selects = [];
        var allSelects = document.querySelectorAll('select');
        for (var i = 0; i < allSelects.length && i < 12; i++) selects.push(allSelects[i].id || allSelects[i].name || '?');
        var links = [];
        var anchors = document.querySelectorAll('a[data-url]');
        for (var j = 0; j < anchors.length; j++) {
            var du = anchors[j].getAttribute('data-url') || '';
            var tx = (anchors[j].innerText || '').toLowerCase();
            if (du.toLowerCase().indexOf('calendar') >= 0 || tx.indexOf('calendar') >= 0) {
                links.push(du + '|' + (anchors[j].innerText || '').trim());
            }
        }
        links.push('totalDataUrls=' + anchors.length);
        return 'link=' + !!link + ' title=' + document.title
            + ' url=' + location.href
            + ' selects=' + selects.join(',')
            + ' dataUrls=' + links.join(',');
    }

    waitFor(function() { return !!document.getElementById('semesterSubId'); }, 45000, function(err1) {
        clearInterval(retryTimer);
        if (err1) return finish(new Error('semester select timeout; ' + diag()));
        var sem = document.getElementById('semesterSubId');
        function normSem(s) {
            return (s || '').toLowerCase().replace(/\([^)]*\)/g, ' ').replace(/-\s*chn\b/g, ' ').replace(/\s+/g, ' ').trim();
        }
        var idx = -1;
        var bestScore = 0;
        var desiredNorm = normSem(desiredSemester);
        for (var i = 0; i < sem.options.length; i++) {
            var text = sem.options[i].text.trim();
            if (!sem.options[i].value) continue;
            var score = 0;
            if (desiredSemester && text === desiredSemester) score = 100;
            else if (desiredNorm && normSem(text) === desiredNorm) score = text.indexOf('(') >= 0 ? 60 : 80;
            else if (desiredNorm && normSem(text).indexOf(desiredNorm) === 0) score = 40;
            if (score > bestScore) { bestScore = score; idx = i; }
        }
        if (idx < 0) {
            for (var i = 0; i < sem.options.length; i++) {
                if (sem.options[i].value) { idx = i; break; }
            }
        }
        if (idx < 0) return finish(new Error('no semester options'));
        sem.selectedIndex = idx;
        fireChange(sem);

        waitFor(function() {
            var cg = document.getElementById('classGroupId');
            return cg && cg.options.length > 0;
        }, 20000, function(err2) {
            if (err2) return finish(err2);
            var cg = document.getElementById('classGroupId');
            var gi = -1;
            var bestCg = 0;
            for (var i = 0; i < cg.options.length; i++) {
                var ct = cg.options[i].text.toLowerCase();
                var cs = 0;
                if (ct.indexOf('general') >= 0) cs = 100;
                else if (ct.indexOf('all class group') >= 0) cs = 80;
                else if (ct.indexOf('combined') >= 0) cs = 60;
                if (cs > bestCg) { bestCg = cs; gi = i; }
            }
            if (gi < 0) gi = 0;
            cg.selectedIndex = gi;
            fireChange(cg);

            waitFor(function() {
                return document.querySelectorAll('#getListForSemester a').length > 0;
            }, 20000, function(err3) {
                if (err3) return finish(err3);
                var months = Array.prototype.slice.call(document.querySelectorAll('#getListForSemester a'));
                var result = {
                    semesterName: sem.options[sem.selectedIndex].text.trim(),
                    classGroup: cg.options[cg.selectedIndex].text.trim(),
                    months: {}
                };
                var mi = 0;
                function nextMonth() {
                    if (mi >= months.length) return finish(null, result);
                    var m = months[mi++];
                    var label = m.innerText.trim();
                    var t0 = Date.now();
                    var initial = document.querySelectorAll('#list-wrapper td');
                    var oldSig = initial.length + ':' + (initial[0] ? initial[0].innerText : '');
                    smartClick(m);
                    (function pollMonth() {
                        var cols = document.querySelectorAll('#list-wrapper td');
                        var sig = cols.length + ':' + (cols[0] ? cols[0].innerText : '');
                        var ready = cols.length > 20 && sig !== oldSig;
                        if (!ready && Date.now() - t0 < 10000) { setTimeout(pollMonth, 250); return; }
                        var cal = {};
                        for (var c = 0; c < cols.length; c++) {
                            var spans = cols[c].querySelectorAll('span');
                            if (!spans[0] || !spans[1]) continue;
                            var day = spans[0].innerText.trim();
                            if (!day) continue;
                            cal[day] = {
                                info: spans[1].innerText.trim(),
                                detail: spans[2] ? spans[2].innerText.trim() : ''
                            };
                        }
                        result.months[label] = cal;
                        nextMonth();
                    })();
                }
                nextMonth();
            });
        });
    });
    return 'started';
})()
