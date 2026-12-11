// Runs the ORIGINAL app logic (original-logic.js, extracted verbatim from the reference bundle)
// on fixed scenarios and writes the results to app/src/test/resources/parity-fixtures.json.
// The Kotlin parity test feeds the same scenarios to the native port and compares.
// Usage: TZ=UTC node generate-fixtures.js
const fs = require('fs');
const path = require('path');
const NOW = Date.UTC(2026, 11, 11, 15, 30, 0); // 2026-12-11 15:30 UTC
const RealDate = Date;
globalThis.Date = class extends RealDate {
  constructor(...a) { super(...(a.length ? a : [NOW])); }
  static now() { return NOW; }
};
const L = require('./original-logic.js');
const H = 3600e3, D = 24 * H;

const out = { now: NOW };

// wr with reset hours
out.todayKey = [0, 5, 16, 23].map(h => ({ h, v: L.wr(h) }));

// Formatting
const secs = [0, 0.4, 59.9, 60, 61, 599, 3599, 3600, 3661, 5400, 7199.6, 36000, 90061];
out.clock = secs.map(s => ({ s, v: L.Mr(s) }));
out.duration = secs.map(s => ({ s, v: L.Nr(s) }));

// Validation (Rr)
const forms = [
  { name: '', trackingType: 'DURATION', hours: '1', minutes: '0', duration: '30', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '0', minutes: '0', duration: '30', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '', minutes: '', duration: '30', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '1', minutes: '75', duration: '30', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '1', minutes: '0', duration: '0', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '1', minutes: '0', duration: '2.5', startDate: '' },
  { name: 'Read', trackingType: 'COMPLETION', hours: '0', minutes: '0', duration: '7', startDate: '2026-12-11' },
  { name: 'Read', trackingType: 'DURATION', hours: '2', minutes: '15', duration: '14', startDate: '2026-12-11' },
];
out.validate = forms.map(f => ({ f, v: L.Rr(f) }));

// Build (Br)
const built = [
  L.Br({ name: '  Study  ', dailyTargetSeconds: 5400, durationDays: 10, startDate: '2026-12-05', trackingType: 'DURATION' }, () => 'c1', () => NOW - 10 * D),
  L.Br({ name: 'Walk', dailyTargetSeconds: 1800, durationDays: 3, startDate: '2026-12-10', trackingType: 'COMPLETION' }, () => 'c2', () => NOW - 2 * D),
  L.Br({ name: 'Edge', dailyTargetSeconds: 60, durationDays: 1, startDate: '2026-12-31', trackingType: 'DURATION' }, () => 'c3', () => NOW),
];
out.build = built;

// Timer sequence
const rec = { ...built[0].dayRecords.find(r => r.date === '2026-12-11'), elapsedSeconds: 1200, status: 'PARTIAL' };
const t0 = NOW - 40 * 60e3, t1 = NOW - 25 * 60e3, t2 = NOW - 10 * 60e3, t3 = NOW;
const start = L.Yr('c1', '2026-12-11', rec.elapsedSeconds, t0);
const paused = L.Xr(start, t1);
const afterPause = L.Qr(paused, rec, t1);
const resumed = L.Zr(paused, t2);
const stopped = L.$r(resumed, afterPause, t3);
const longRun = L.Yr('c1', '2026-12-11', 5000, NOW - 600e3);
out.timer = {
  rec, start, paused, afterPause, resumed, stopped,
  totalAtT3: L.Kr(resumed, t3), cappedAtT3: L.qr(resumed, rec.targetSeconds, t3),
  reached: L.ei(longRun, rec, NOW), completed: L.ti(longRun, rec, NOW), longRun,
};
out.guards = [
  [null, undefined], [start, rec], [null, { ...rec, status: 'DONE' }], [null, rec],
].map(([t, r]) => { try { L.Jr(t, r); return 'ok'; } catch (e) { return e.message; } });
out.toggle = [L.Ur({ ...rec, status: 'DONE', completedAt: 5 }, () => 9), L.Ur(rec, () => 9)];

// Summaries and statuses over a mixed record set
const mixed = built[0].dayRecords.map((r, i) => {
  const kinds = [
    { status: 'DONE', elapsedSeconds: 5400, completedAt: Date.UTC(2026, 11, 5, 12) },
    { status: 'PARTIAL', elapsedSeconds: 600 },
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
    { status: 'DONE', elapsedSeconds: 5400, completedAt: Date.UTC(2026, 11, 10, 9) }, // completed late (for 12-08)
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
    { status: 'PARTIAL', elapsedSeconds: 300 },
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
    { status: 'NOT_STARTED', elapsedSeconds: 0 },
  ];
  return { ...r, ...kinds[i] };
});
out.mixed = mixed;
out.summary = [0, 5, 16].map(h => ({ h, v: L.ni(mixed, h) }));
const running = L.Yr('c1', '2026-12-11', 300, NOW - 60e3);
out.status = mixed.map(r => ({ id: r.id, none: L.ri(r, null, 0), timed: L.ri(r, running, 0), reset16: L.ri(r, null, 16) }));
out.weeks = L.ai(mixed).map(w => w.map(r => (r ? r.date : null)));
out.todayItems = [null, running, L.Xr(running, NOW - 30e3)].map(t => {
  const c = built[0].habit; const r = mixed.find(x => x.date === '2026-12-11');
  const i = L.oi(c, r, '2026-12-11', t, NOW, 0);
  return { timer: t, status: i.status, liveElapsed: i.liveElapsed, remaining: i.remaining, percent: i.percent, isTimedHere: i.isTimedHere };
});
// Reminders (`ui`): non-deadline cases compare full text; deadline cases compare type/title/action.
const remCases = [
  [built[0].habit, mixed.find(x => x.date === '2026-12-11'), false],
  [built[0].habit, { ...mixed.find(x => x.date === '2026-12-11'), elapsedSeconds: 0, status: 'NOT_STARTED' }, false],
  [built[0].habit, mixed.find(x => x.date === '2026-12-11'), true],
  [built[1].habit, built[1].dayRecords.find(x => x.date === '2026-12-11'), false],
  [{ ...built[0].habit, endDate: '2026-12-12' }, mixed.find(x => x.date === '2026-12-11'), false],
];
out.reminders = remCases.map(([c, r, timed]) => ({ c, r, timed, v: L.ui(c, r, '2026-12-11', 0, timed) }));

const dest = path.join(__dirname, '..', 'app', 'src', 'test', 'resources', 'parity-fixtures.json');
fs.mkdirSync(path.dirname(dest), { recursive: true });
fs.writeFileSync(dest, JSON.stringify(out, null, 1));
console.log('wrote', dest);
