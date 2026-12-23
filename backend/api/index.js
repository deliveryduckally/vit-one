'use strict';
/** Optional Vercel entrypoint: same handler, deployed as one function.
 *  NOTE: full syncs are slow — set maxDuration (see ../vercel.json) and
 *  prefer a long-lived host (Render/Railway/Fly/VPS) for grade_history. */
const { handler } = require('../src/app');
module.exports = handler;
