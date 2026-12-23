'use strict';
/**
 * JavaScript port of the Android image-captcha solver
 * (CaptchaSolverCore.java + ImageSolver.java). Same weights
 * (src/captcha_model.json, copied from app/src/main/res/raw/captcha_model.json),
 * same feature extraction, same softmax classifier — so it makes the same
 * prediction the app makes for a given captcha image.
 */
const fs = require('fs');
const path = require('path');
const { PNG } = require('pngjs');

const WIDTH = 200, HEIGHT = 40, NUM_CHARACTERS = 6;
const LABELS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const BLOCK_ROWS = 22, BLOCK_COLS = 24, BLOCK_SIZE = BLOCK_ROWS * BLOCK_COLS;
const NUM_LABELS = 32;

let model = null;
function loadModel() {
  if (model) return model;
  const raw = JSON.parse(fs.readFileSync(path.join(__dirname, 'captcha_model.json'), 'utf8'));
  model = { weights: raw.weights, biases: raw.biases };
  return model;
}

/** Nearest-neighbour resize (RGBA Buffer) to WIDTHxHEIGHT when sizes differ. */
function resizeRGBA(src, sw, sh) {
  if (sw === WIDTH && sh === HEIGHT) return src;
  const out = Buffer.alloc(WIDTH * HEIGHT * 4);
  for (let y = 0; y < HEIGHT; y++) {
    const sy = Math.min(sh - 1, Math.floor((y * sh) / HEIGHT));
    for (let x = 0; x < WIDTH; x++) {
      const sx = Math.min(sw - 1, Math.floor((x * sw) / WIDTH));
      const s = (sy * sw + sx) * 4, d = (y * WIDTH + x) * 4;
      out[d] = src[s]; out[d + 1] = src[s + 1]; out[d + 2] = src[s + 2]; out[d + 3] = src[s + 3];
    }
  }
  return out;
}

function extractFeatures(rgba) {
  const features = new Int32Array(WIDTH * HEIGHT);
  for (let p = 0; p < WIDTH * HEIGHT; p++) {
    const r = rgba[p * 4], g = rgba[p * 4 + 1], b = rgba[p * 4 + 2];
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const saturation = max === 0 ? 0 : Math.round(((max - min) * 255) / max);
    const invertedLum = 255 - Math.round(0.299 * r + 0.587 * g + 0.114 * b);
    features[p] = Math.min(saturation, invertedLum);
  }
  return features;
}

function extractBlock(features, index) {
  const x1 = (index + 1) * 25 + 2;
  const y1 = 7 + 5 * (index % 2) + 1;
  const x2 = (index + 2) * 25 + 1;
  const y2 = 35 - 5 * ((index + 1) % 2);
  const block = new Int32Array(BLOCK_SIZE);
  let p = 0;
  for (let row = y1; row < y2; row++)
    for (let col = x1; col < x2; col++) block[p++] = features[row * WIDTH + col];
  let sum = 0;
  for (const v of block) sum += v;
  const avg = sum / BLOCK_SIZE;
  for (let i = 0; i < BLOCK_SIZE; i++) block[i] = block[i] > avg ? 1 : 0;
  return block;
}

function classifyBlock(block) {
  const { weights, biases } = loadModel();
  const logits = new Array(NUM_LABELS).fill(0);
  for (let k = 0; k < BLOCK_SIZE; k++) {
    if (block[k] === 0) continue;
    const row = weights[k];
    for (let j = 0; j < NUM_LABELS; j++) logits[j] += row[j];
  }
  for (let j = 0; j < NUM_LABELS; j++) logits[j] += biases[j];
  let best = -1, bestVal = -Infinity;
  for (let j = 0; j < NUM_LABELS; j++) {
    const v = Math.exp(logits[j]); // argmax identical probability/sum for all j
    if (Number.isNaN(v)) continue;
    if (v > bestVal) { bestVal = v; best = j; }
  }
  return best < 0 ? '?' : LABELS[best];
}

/** Solve a captcha from PNG bytes. Returns e.g. "AB3XK9" ('?' = unsure char). */
function solveCaptchaPng(pngBytes) {
  const png = PNG.sync.read(Buffer.from(pngBytes));
  const rgba = resizeRGBA(png.data, png.width, png.height);
  const features = extractFeatures(rgba);
  let out = '';
  for (let i = 0; i < NUM_CHARACTERS; i++) out += classifyBlock(extractBlock(features, i));
  return out;
}

module.exports = { solveCaptchaPng, WIDTH, HEIGHT, NUM_CHARACTERS };
