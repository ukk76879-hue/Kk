// Executes app/src/main/assets/webview-migration.js against data written by the ORIGINAL app's own
// IndexedDB code (original-storage.js, verbatim from the reference bundle) on fake-indexeddb, and
// checks the result equals the original app's export (`Di`). Writes the dump as a fixture for the
// Kotlin import test. Usage: NODE_PATH=<node_modules> TZ=UTC node migration-test.js
require('fake-indexeddb/auto');
const assert = require('assert');
const fs = require('fs');
const path = require('path');
globalThis.crypto ??= require('crypto').webcrypto;
const store = new Map();
globalThis.localStorage = { getItem: k => (store.has(k) ? store.get(k) : null), setItem: (k, v) => store.set(k, String(v)) };
const S = require('./original-storage.js');

(async () => {
  // Empty origin first: no database must be created by the migration script.
  const empty = await run();
  assert.strictEqual(empty.status, 'ok'); assert.strictEqual(empty.export, null);
  assert.ok(!(await indexedDB.databases()).some(d => d.name === 'the-architect'), 'migration created the database');

  // Data written exactly as the original app writes it.
  const c1 = await S.fi({ name: 'Study', dailyTargetSeconds: 5400, durationDays: 5, startDate: '2026-12-09', trackingType: 'DURATION' });
  const c2 = await S.fi({ name: 'Walk', dailyTargetSeconds: 0, durationDays: 3, startDate: '2026-12-10', trackingType: 'COMPLETION' });
  const r = (await S.mi(c1.id))[1]; await S.gi({ ...r, elapsedSeconds: 1234.5, status: 'PARTIAL' });
  const w = (await S.mi(c2.id))[0]; await S.gi({ ...w, status: 'DONE', completedAt: 1765400000000 });
  await S.yi({ id: 'current', commitmentId: c1.id, dayDate: '2026-12-11', status: 'paused', baselineSeconds: 10, accumulatedSeconds: 20.25, runStartedAt: null });
  await S.Ei({ id: 'app', theme: 'dark', notificationsEnabled: true, hasOnboarded: true, reminderSound: false, reminderVibration: true, reminderFrequency: 'EVERY_3H', dailyResetHour: 4 });
  localStorage.setItem('grit_user_name', 'Tester'); localStorage.setItem('grit_theme_cache', 'dark');
  localStorage.setItem('grit_premium_appearance_v1', '{"glass":false,"motion":true,"haptics":false,"celebration":true,"intensity":"fluid"}');
  localStorage.setItem('grit_progress_display_v1', '{"layout":"detailed","period":14,"graph":false,"height":"large"}');

  const out = await run();
  const original = await S.Di(); delete original.exportedAt;
  assert.strictEqual(out.status, 'ok');
  const norm = e => ({ ...e, commitments: [...e.commitments].sort((a, b) => a.id.localeCompare(b.id)), dayRecords: [...e.dayRecords].sort((a, b) => a.id.localeCompare(b.id)) });
  assert.deepStrictEqual(norm(out.export), norm(original));
  assert.deepStrictEqual(Object.keys(out.localStorage).sort(), ['grit_premium_appearance_v1', 'grit_progress_display_v1', 'grit_theme_cache', 'grit_user_name']);
  const dest = path.join(__dirname, '..', 'app', 'src', 'test', 'resources', 'webview-dump.json');
  fs.writeFileSync(dest, JSON.stringify(out, null, 1));
  console.log(`migration-test: OK (${out.export.commitments.length} commitments, ${out.export.dayRecords.length} day records, timer + settings, ${Object.keys(out.localStorage).length} localStorage keys); wrote ${dest}`);
})().catch(e => { console.error('migration-test: FAIL', e); process.exit(1); });

function run() {
  return new Promise(resolve => {
    globalThis.AstraMigration = { done: json => resolve(JSON.parse(json)) };
    eval(fs.readFileSync(path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'webview-migration.js'), 'utf8'));
  });
}
