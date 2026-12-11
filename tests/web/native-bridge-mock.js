// Simulates the Capacitor Android bridge (PluginHeaders + nativePromise) so the patched web
// bundle runs in a desktop browser as on a device. Stateful fakes for the GRIT native plugins;
// every call is recorded in window.__calls for assertions.
(() => {
  const calls = (window.__calls = []);
  const apps = [
    { packageName: 'com.example.alpha', name: 'Alpha' },
    { packageName: 'com.example.beta', name: 'Beta' },
    { packageName: 'com.example.gamma', name: 'Gamma' },
  ];
  const used = { 'com.example.alpha': 75, 'com.example.beta': 30 };
  const limits = (window.__limits = {});
  const perms = (window.__perms = { usage: true, accessibility: true });
  let resetHour = 0;
  const notch = { enabled: false, permission: true };
  const name = (p) => apps.find((a) => a.packageName === p)?.name || p;
  const fakes = {
    AppLimits: {
      getState: () => ({
        limits: Object.entries(limits).map(([p, l]) => ({ packageName: p, name: name(p), minutes: l.minutes, enabled: l.enabled, eligible: true, usedSeconds: perms.usage ? used[p] || 0 : null })),
        usageAccess: perms.usage, usageAvailable: perms.usage, accessibility: perms.accessibility, serviceConnected: perms.accessibility, resetHour,
      }),
      listApps: () => ({ apps }),
      save: ({ packageName, minutes, enabled }) => { if (!(minutes >= 1 && minutes <= 1440)) throw new Error('bad limit'); limits[packageName] = { minutes, enabled }; return {}; },
      remove: ({ packageName }) => { delete limits[packageName]; return {}; },
      setResetHour: ({ hour }) => { resetHour = hour; return {}; },
      openPermission: ({ kind }) => { perms[kind] = true; return {}; },
    },
    NotchRing: {
      getState: () => ({ ...notch }),
      setEnabled: ({ enabled }) => { notch.enabled = !!enabled; return { ...notch }; },
      sync: () => ({}),
    },
    LocalNotifications: {
      listChannels: () => ({ channels: [] }),
      checkPermissions: () => ({ display: 'granted' }),
      requestPermissions: () => ({ display: 'granted' }),
      getPending: () => ({ notifications: [] }),
    },
  };
  window.CapacitorCustomPlatform = { name: 'android' };
  window.Capacitor = {
    PluginHeaders: ['App', 'AppLimits', 'NotchRing', 'LocalNotifications', 'AccessibilityRedirect', 'SystemBars'].map((n) => ({
      name: n, methods: { find: () => ({ rtype: 'promise' }) },
    })),
    nativePromise: async (plugin, method, args) => {
      calls.push({ plugin, method, args });
      const fn = fakes[plugin]?.[method];
      return fn ? fn(args || {}) : {};
    },
    nativeCallback: () => String(Math.random()),
  };
})();
