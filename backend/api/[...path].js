'use strict';
/** Catch-all so /api/sync, /api/health, ... all reach the same handler
 *  (api/index.js alone would only match exactly "/api" on Vercel). */
const { handler } = require('../src/app');
module.exports = handler;
