// Astra 2.0 one-time migration: reads the previous Capacitor app's WebView storage (origin
// https://localhost — IndexedDB `the-architect` v1 and its localStorage keys) and hands it to
// native code as the app's own export format (`Di`: version 1). Read-only: nothing is deleted.
(async () => {
  const KEYS = ['grit_user_name', 'grit_theme_cache', 'grit_premium_appearance_v1', 'grit_progress_display_v1'];
  const out = { status: 'ok', localStorage: {}, export: null };
  try {
    for (const k of KEYS) { const v = localStorage.getItem(k); if (v !== null) out.localStorage[k] = v; }
    let exists = true;
    if (indexedDB.databases) exists = (await indexedDB.databases()).some(d => d.name === 'the-architect');
    if (exists) {
      const db = await new Promise((resolve, reject) => {
        const r = indexedDB.open('the-architect');
        r.onupgradeneeded = () => r.transaction.abort();   // database absent: never create it
        r.onsuccess = () => resolve(r.result);
        r.onerror = () => reject(r.error);
      }).catch(e => { if (e && e.name === 'AbortError') return null; throw e; });
      if (db) {
        const all = name => new Promise((resolve, reject) => {
          if (!db.objectStoreNames.contains(name)) return resolve([]);
          const q = db.transaction(name, 'readonly').objectStore(name).getAll();
          q.onsuccess = () => resolve(q.result); q.onerror = () => reject(q.error);
        });
        const [commitments, dayRecords, timer, settings] = await Promise.all(['commitments', 'dayRecords', 'timerState', 'settings'].map(all));
        out.export = { version: 1, commitments, dayRecords,
          timerState: timer.find(t => t.id === 'current') ?? null, settings: settings.find(s => s.id === 'app') ?? null };
        db.close();
      }
    }
  } catch (e) { out.status = 'error:' + (e && e.message ? e.message : String(e)); }
  AstraMigration.done(JSON.stringify(out));
})();
