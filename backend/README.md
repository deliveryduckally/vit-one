# VTOP scraper backend

Stateless HTTP API that does what the app's hidden WebView used to do —
without loading any pages in a browser. The app sends credentials + which
service to scrape; the backend logs in to VTOP over plain HTTP (auto-solving
the image captcha with the same ML model the app bundles), scrapes, and
returns JSON. Nothing is stored between requests.

```
POST /sync
Headers: x-api-key: <BACKEND_API_KEY>        (required if BACKEND_API_KEY is set)
Body: {
  "username": "...", "password": "...",
  "service": "attendance",                  // or "services": ["marks","exams"], or "all"
  "semesterName": "Fall Semester 2026-27",   // optional; defaults to first semester
  "semesterId": "CH2026271",                 // optional, wins over semesterName
  "captchaText": "AB12CD",                   // optional manual captcha (skips auto-solve)
  "userAgent": "Mozilla/5.0 ..."             // optional authorised UA from the app
}
→ 200 { "ok": true, "semesters": [...], "semesterId": "...", "stages": [...],
        "courses": [...], "slots": [...], "timetable": [...], "attendance": [...],
        "marks": [...], "cumulativeMarks": [...], "gpa": ..., "exams": [...],
        "staff": [...], "profile": {...}, "gradeHistory": {...}, ... }
→ 409 { "ok": false, "error": { "code": "grecaptcha", ... } }   // app falls back to WebView
→ 403 invalid_credentials / account_locked · 401 bad x-api-key · 502 VTOP unreachable
```

Services: `all`, `basic`, `courses`, `timetable`, `attendance`, `marks`,
`performance`, `exams`, `staff`, `other`, `basic_more`, `grade_history`,
`journey`, `academic_calendar`, `semesters`. Prerequisites are bundled
automatically exactly like Fast Sync in the app (e.g. `attendance` also
returns `courses`/`slots`/`timetable`/`exams`/`marks`).

Known limits: **Google reCaptcha cannot be solved headlessly** — the backend
returns `409 grecaptcha` and the app automatically falls back to its WebView
flow for that sync. The Academic Calendar needs interactive menu navigation;
the backend tries its HTTP endpoints and otherwise reports
`"supported": false`, and the app falls back to the WebView calendar scrape.

## Run locally

```bash
cd backend
npm install
cp .env.example .env        # set BACKEND_API_KEY
npm start                   # http://localhost:8787  (GET /health to check)
npm test                    # parser unit tests (fixture HTML, no network)
```

Smoke test:

```bash
curl localhost:8787/health
curl -X POST localhost:8787/sync \
  -H 'Content-Type: application/json' -H 'x-api-key: <key>' \
  -d '{"username":"24BCE0000","password":"...","service":"semesters"}'
```

## Host it

### Option A — long-lived Node server (recommended)

Any host that runs `npm start` works: **Render, Railway, Fly.io, a VPS**
(48–512 MB RAM is plenty; it makes ~20 plain HTTP requests per sync).

- **Render**: New → Web Service → connect repo, root directory `backend`,
  build `npm install`, start `npm start`, env `BACKEND_API_KEY=...`.
  (Free tier sleeps — first sync after idle is slow; use a paid/instance plan
  or a health-check ping.)
- **Railway/Fly**: deploy the `backend/` folder the same way (`npm start`,
  `$PORT` is honoured).
- **VPS**: `npm install`, set `.env`, run under `pm2`/`systemd`, put it
  behind HTTPS (Caddy/nginx reverse-proxy) — the app talks to it over HTTPS.

### Option B — Vercel (optional, included)

`api/index.js` + `vercel.json` (`maxDuration: 60`) are already wired:

```bash
cd backend && npx vercel deploy --prod   # set BACKEND_API_KEY in project env
```

Caveats: Hobby functions time out at **10s** (a full sync / grade-history
scan won't fit — split per-service calls or use Pro's 60s), and VTOP may
block some datacenter IPs/user-agents (`unauthorized_user_agent` errors).
If that happens, use Option A in a region VTOP allows, or set
`VTOP_USER_AGENT` to the app's saved authorised UA.

## Point the app at it

Put these in `~/.gradle/gradle.properties` (or `local.properties`), then
rebuild — they become `BuildConfig.BACKEND_BASE_URL` / `BACKEND_API_KEY`:

```properties
backendBaseUrl=https://your-backend.example.com
backendApiKey=<same secret as the server>
```

With them empty (default) the app behaves exactly as before (WebView).
Backend enabled ⇒ syncs go to the backend; **reCaptcha, backend errors, or
an unsupported calendar automatically fall back** to the WebView service.

## Security notes

- Always set `BACKEND_API_KEY`; without it the endpoint is open to anyone
  who finds the URL and can be used to log in to VTOP with arbitrary creds.
  The server logs a warning at startup when it's unset.
- Passwords exist only in memory for the login POST of that one request:
  never stored, never logged, TLS in transit (deploy behind HTTPS).
- Login failures (wrong password) return `403 invalid_credentials`; repeated
  failures can lock the VTOP account (`account_locked`) — same as the app.
