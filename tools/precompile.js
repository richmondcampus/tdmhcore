#!/usr/bin/env node
/*
 * Compiles the queuing page ahead of time.
 *
 * q.html ships its JSX raw and lets @babel/standalone compile it in the
 * browser on every load. That costs a 2.8 MB download and a few seconds of
 * CPU on a kiosk terminal, and — more important — it leaves modern syntax
 * (?. and ??) in the page, which an older Android WebView cannot even parse.
 *
 *   node precompile.js q.html q.compiled.html
 */
const fs = require('fs');
const babel = require('@babel/core');

const [, , inPath, outPath] = process.argv;
if (!inPath || !outPath) {
  console.error('usage: node precompile.js <in.html> <out.html>');
  process.exit(1);
}

const html = fs.readFileSync(inPath, 'utf8');

// the one script Babel is meant to handle
const open = html.search(/<script[^>]*type=["']text\/babel["'][^>]*>/i);
if (open === -1) {
  console.error('No <script type="text/babel"> found — is this the queuing page?');
  process.exit(1);
}
const bodyStart = html.indexOf('>', open) + 1;
const bodyEnd = html.indexOf('</script>', bodyStart);
if (bodyEnd === -1) { console.error('unterminated <script>'); process.exit(1); }

const source = html.slice(bodyStart, bodyEnd);

const out = babel.transformSync(source, {
  filename: 'app.jsx',
  babelrc: false,
  configFile: false,
  compact: false,
  presets: [
    // Chrome 61 covers the oldest Android WebView still worth supporting.
    // async/await survives untouched at that level, so no regenerator runtime.
    [require.resolve('@babel/preset-env'), { targets: { chrome: '61' }, modules: false }],
    [require.resolve('@babel/preset-react'), { runtime: 'classic' }],
  ],
});

if (!out || !out.code) { console.error('babel produced nothing'); process.exit(1); }

let result =
  html.slice(0, open) +
  '<script>\n' + out.code + '\n' +
  html.slice(bodyEnd);

// the in-browser compiler is now dead weight
const before = result.length;
result = result.replace(
  /\s*<script[^>]*src=["'][^"']*babel[^"']*["'][^>]*>\s*<\/script>/gi,
  ''
);
const babelTagRemoved = result.length !== before;

fs.writeFileSync(outPath, result);

const kb = n => (n / 1024).toFixed(0) + ' KB';
console.log('in   ' + kb(html.length) + '  (JSX compiled in the browser on every load)');
console.log('out  ' + kb(result.length) + '  (plain JS, nothing to compile)');
console.log('babel <script> tag removed: ' + (babelTagRemoved ? 'yes' : 'NO — check by hand'));
for (const [label, re] of [['?.', /\?\./g], ['??', /(?<![?])\?\?(?!\?)/g], ['catch {', /catch\s*\{/g]]) {
  const n = (out.code.match(re) || []).length;
  console.log('left in output, ' + label + ': ' + n + (n ? '  <-- still needs a newer WebView' : ''));
}
