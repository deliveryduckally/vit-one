'use strict';
/** Standalone server for Render/Railway/Fly/a VPS/local dev: `npm start`. */
const http = require('http');
const fs = require('fs');
const path = require('path');
const { handler } = require('./app');

// Minimal .env loader (no dotenv dependency).
try {
  const envPath = path.join(__dirname, '..', '.env');
  if (fs.existsSync(envPath)) {
    for (const line of fs.readFileSync(envPath, 'utf8').split(/\r?\n/)) {
      const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)\s*$/);
      if (m && !line.trim().startsWith('#')) process.env[m[1]] = m[2].replace(/^['"]|['"]$/g, '');
    }
  }
} catch (_) {}

const port = parseInt(process.env.PORT || '8787', 10);
http.createServer(handler).listen(port, () => {
  console.log(`vtop-scraper backend listening on :${port}  (POST /sync)`);
});
