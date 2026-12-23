'use strict';
/**
 * HTTP routing, shared by the standalone server (src/server.js) and the
 * optional Vercel function (api/index.js).
 *
 *   POST /sync   { username, password, service | services, semesterName?, semesterId?, captchaText?, userAgent? }
 *   GET  /health
 *
 * Auth: if BACKEND_API_KEY is set, requests must send it as `x-api-key`.
 * Passwords are used only for the VTOP login POST in memory — never stored
 * or logged.
 */
const { runSync, ALL_SERVICES } = require('./sync');

let warnedNoKey = false;
function checkAuth(req) {
  const key = process.env.BACKEND_API_KEY;
  if (!key) {
    if (!warnedNoKey) { warnedNoKey = true; console.warn('[vtop-backend] BACKEND_API_KEY not set — endpoint is OPEN. Set it before exposing this server.'); }
    return true;
  }
  return req.headers['x-api-key'] === key;
}

function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(body);
}
function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (c) => {
      size += c.length;
      if (size > 65536) { reject(Object.assign(new Error('Body too large'), { status: 413 })); req.destroy(); }
      chunks.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

async function handler(req, res) {
  const url = new URL(req.url || '/', 'http://localhost');
  const path = (url.pathname.replace(/^\/api(?=\/|$)/, '') || '/').replace(/\/$/, '') || '/';

  if (req.method === 'GET' && (path === '/health' || path === '/')) {
    return sendJson(res, 200, { ok: true, service: 'vtop-scraper', services: ['all', ...ALL_SERVICES] });
  }
  if (req.method !== 'POST' || (path !== '/sync' && path !== '/scrape')) {
    return sendJson(res, 404, { ok: false, error: { code: 'not_found', message: 'Use POST /sync or GET /health' } });
  }
  if (!checkAuth(req)) {
    return sendJson(res, 401, { ok: false, error: { code: 'unauthorized', message: 'Missing or wrong x-api-key' } });
  }
  let payload;
  try {
    payload = JSON.parse((await readBody(req)) || '{}');
  } catch (e) {
    return sendJson(res, e.status || 400, { ok: false, error: { code: 'bad_request', message: e.message } });
  }
  try {
    const data = await runSync(payload);
    return sendJson(res, 200, { ok: true, ...data });
  } catch (e) {
    const status = e.code === 'bad_request' ? 400
      : e.code === 'unauthorized' ? 401
      : e.code === 'invalid_credentials' || e.code === 'account_locked' ? 403
      : e.code === 'grecaptcha' ? 409
      : 502;
    return sendJson(res, status, { ok: false, error: { code: e.code || 'error', message: e.message } });
  }
}

module.exports = { handler };
