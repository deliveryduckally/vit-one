'use strict';
/** Stateless VTOP HTTP session: fresh cookie jar per request, no browser. */
const fs = require('fs');
const path = require('path');
const tls = require('tls');
const cheerio = require('cheerio');
const { solveCaptchaPng } = require('./captcha');

// VTOP's TLS chain omits the Sectigo intermediate, so Node's bundled roots
// reject it (browsers/phones chain-build via AIA/OS stores). Ship the
// intermediate (src/vtop-ca.pem, same cert as app's res/raw/trusted_ca.pem)
// as an extra trust anchor alongside the defaults.
let undiciFetch = null;
let dispatcher = null;
try {
  const undici = require('undici');
  const intermediate = fs.readFileSync(path.join(__dirname, 'vtop-ca.pem'), 'utf8');
  const roots = tls.rootCertificates && tls.rootCertificates.length ? tls.rootCertificates : [];
  dispatcher = new undici.Agent({ connect: { ca: [...roots, intermediate] } });
  undici.setGlobalDispatcher(dispatcher);
  // Node's built-in fetch may ignore an external undici dispatcher, so call
  // undici's fetch (with the dispatcher explicitly) for VTOP requests.
  undiciFetch = (url, opts = {}) => undici.fetch(url, { ...opts, dispatcher });
} catch (e) {
  console.warn('[vtop-backend] could not install CA dispatcher:', e.message);
}
const doFetch = undiciFetch || ((url, opts) => fetch(url, opts));

const DEFAULT_UA =
  'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36';

class VtopError extends Error {
  constructor(code, message) { super(message); this.code = code; }
}

class Session {
  constructor({ baseUrl, userAgent } = {}) {
    this.base = (baseUrl || process.env.VTOP_BASE_URL || 'https://vtopcc.vit.ac.in/vtop').replace(/\/$/, '');
    this.ua = userAgent || process.env.VTOP_USER_AGENT || DEFAULT_UA;
    this.cookies = new Map(); // name -> value
  }
  cookieHeader() {
    return [...this.cookies.entries()].map(([k, v]) => `${k}=${v}`).join('; ');
  }
  storeCookies(res) {
    let list = [];
    try { list = res.headers.getSetCookie ? res.headers.getSetCookie() : []; } catch (_) {}
    if (!list.length && res.headers.get('set-cookie')) list = [res.headers.get('set-cookie')];
    for (const c of list) {
      const pair = c.split(';')[0];
      const eq = pair.indexOf('=');
      if (eq > 0) this.cookies.set(pair.slice(0, eq).trim(), pair.slice(eq + 1).trim());
    }
  }
  url(path) {
    if (/^https?:\/\//i.test(path)) return path;
    return this.base + (path.startsWith('/') ? path : '/' + path);
  }
  async request(path, { method = 'GET', form } = {}) {
    const headers = {
      'User-Agent': this.ua,
      'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.1,*/*;q=0.8',
      'Accept-Language': 'en-IN,en;q=0.9',
    };
    const ck = this.cookieHeader();
    if (ck) headers.Cookie = ck;
    let body;
    if (form) {
      body = new URLSearchParams(
        Object.fromEntries(Object.entries(form).map(([k, v]) => [k, v == null ? '' : String(v)]))
      ).toString();
      headers['Content-Type'] = 'application/x-www-form-urlencoded; charset=UTF-8';
      headers['X-Requested-With'] = 'XMLHttpRequest';
    }
    let res;
    try {
      res = await doFetch(this.url(path), { method, headers, body, redirect: 'follow' });
    } catch (e) {
      const cause = e.cause ? `${e.cause.code || ''} ${e.cause.message || ''}`.trim() : '';
      throw new VtopError('vtop_unreachable', `Could not reach VTOP: ${e.message}${cause ? ` (${cause})` : ''}`);
    }
    this.storeCookies(res);
    const text = await res.text();
    if (res.status === 401 || res.status === 403) {
      // VTOP often serves a block page with 403 for blocked agents.
      if (/unauthori[sz]ed|blocked/i.test(text)) throw new VtopError('unauthorized_user_agent', 'Unauthorised user agent');
    }
    return { status: res.status, text, finalUrl: res.url };
  }
  post(path, form) { return this.request(path, { method: 'POST', form }); }

  /** Serialise a named form's fields (inputs/selects/textareas), like jQuery .serialize(). */
  static formFields(html, formSelector) {
    const $ = cheerio.load(html);
    const fields = {};
    const form = $(formSelector).first();
    if (!form.length) return fields;
    form.find('input,select,textarea').each((_, el) => {
      const name = $(el).attr('name');
      if (!name) return;
      const type = lower($(el).attr('type') || '');
      if (['submit', 'button', 'image', 'file'].includes(type)) return;
      if (type === 'checkbox' || type === 'radio') { if ($(el).attr('checked') == null) return; }
      fields[name] = $(el).val() || '';
    });
    return fields;
  }

  async prelogin() {
    // Landing page carries #stdForm; POSTing it to /vtop/prelogin/setup arms the login page.
    const landing = await this.request('/login');
    const fields = Session.formFields(landing.text, '#stdForm');
    try { await this.post('/prelogin/setup', fields); } catch (_) { /* best effort, mirrors openSignInRequest */ }
  }

  /**
   * Log in. Returns { authorizedID, csrf, winImage }.
   * Throws VtopError with codes: grecaptcha | invalid_credentials | account_locked | captcha_failed | vtop_unreachable
   */
  async login(username, password, { captchaText } = {}) {
    await this.prelogin();
    const maxAttempts = captchaText ? 1 : 3;
    let lastErr = null;
    for (let attempt = 0; attempt < maxAttempts; attempt++) {
      const page = await this.request('/login');
      const html = page.text;
      const $ = cheerio.load(html);
      if ($('input[id="gResponse"]').length === 1) {
        throw new VtopError('grecaptcha', 'VTOP served Google reCaptcha; the app must fall back to the WebView flow for this sync.');
      }
      const form = Session.formFields(html, '#vtopLoginForm');
      let captcha = captchaText;
      if (!captcha) {
        const src = $('#captchaBlock img').first().attr('src');
        try {
          const bytes = await this.fetchCaptchaPng(src);
          captcha = solveCaptchaPng(bytes).trim();
        } catch (e) {
          lastErr = e;
          continue;
        }
        if (!captcha || captcha.length !== 6 || captcha.includes('?')) { lastErr = new Error('unsure'); continue; }
      }
      form.username = username;
      form.password = password;
      form.captchaStr = captcha;
      if ('gResponse' in form) form.gResponse = '';
      const res = await this.post('/login', form);
      const body = res.text || '';
      if (body.includes('___INTERNAL___RESPONSE___')) { lastErr = new Error('internal'); continue; }
      if (body.includes('authorizedIDX')) {
        return this.loadContent();
      }
      const lc = body.toLowerCase();
      const check = (re) => re.test(lc);
      if (check(/invalid\s*captcha/)) { lastErr = new VtopError('captcha_failed', 'Invalid Captcha'); continue; }
      if (check(/invalid\s*(user\s*name|login\s*id|user\s*id)\s*\/\s*password/)) {
        throw new VtopError('invalid_credentials', 'Invalid Username / Password');
      }
      if (check(/account\s*is\s*locked/)) throw new VtopError('account_locked', 'Your Account is Locked');
      if (check(/maximum\s*fail\s*attempts\s*reached/)) {
        throw new VtopError('account_locked', 'Maximum login attempts reached, open VTOP in your browser to reset your password');
      }
      lastErr = new VtopError('login_failed', 'Unknown login error');
    }
    throw lastErr instanceof VtopError ? lastErr : new VtopError('captcha_failed', 'Could not solve the image captcha after 3 attempts.');
  }

  async fetchCaptchaPng(src) {
    if (!src) throw new VtopError('captcha_failed', 'Captcha image not found on login page.');
    if (src.startsWith('data:')) return Buffer.from(src.split(',')[1] || '', 'base64');
    const headers = { 'User-Agent': this.ua, Cookie: this.cookieHeader() };
    const res = await doFetch(this.url(src), { headers });
    this.storeCookies(res);
    return Buffer.from(await res.arrayBuffer());
  }

  async loadContent() {
    const page = await this.request('/content');
    const $ = cheerio.load(page.text);
    const authorizedID = $('#authorizedIDX').first().val() || $('input[name="authorizedID"]').first().val() || '';
    const csrf = $('input[name="_csrf"]').first().val() || '';
    const winImage = $('#winImage').first().val() || $('#winImage').first().attr('value') || '';
    let csrfFromScript = csrf;
    if (!csrfFromScript) {
      const m = page.text.match(/csrfValue\s*=\s*"([^"]+)"/) || page.text.match(/name="_csrf"\s+value="([^"]+)"/);
      if (m) csrfFromScript = m[1];
    }
    if (!authorizedID) throw new VtopError('login_failed', 'Login appeared to succeed but no authorisedID was issued.');
    this.authorizedID = authorizedID;
    this.csrf = csrfFromScript;
    this.winImage = winImage;
    return { authorizedID, csrf: csrfFromScript, winImage };
  }
}
function lower(s) { return String(s || '').toLowerCase(); }

module.exports = { Session, VtopError, DEFAULT_UA };
