/* GRIT Fluid v1. No React state changes, network calls, or timer modifications. */
(() => {
  'use strict';
  if (window.__gritFluidInstalled) return;
  window.__gritFluidInstalled = true;
  const root = document.documentElement;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const timerSelector = '.timer-elapsed,.timer-readout-value';
  let nav = null, navObserver = null, route = null, routeObserver = null;
  let lastHaptic = -Infinity;
  const animations = new WeakMap();
  const values = new WeakMap();
  // Read the current timer text; animate only when that text actually changes.
  function updateDigits(node) {
    const value = node.textContent;
    const old = values.get(node);
    values.set(node, value);
    if (root.dataset.gritMotion === 'off' || old === undefined || old === value || reduced.matches || document.hidden || !node.animate) return;
    const previous = animations.get(node);
    if (previous) previous.cancel();
    animations.set(node, node.animate([{opacity:.76, transform:'translateY(2px)'},{opacity:1,transform:'translateY(0)'}], {duration:145*({minimal:.55,balanced:1,fluid:1.3}[root.dataset.gritIntensity]||1),easing:'cubic-bezier(.22,.68,.25,1)'}));
  }
  function updateNav() {
    if (!nav) return;
    const links = [...nav.querySelectorAll('.mobile-nav-link')];
    const index = links.findIndex(link => link.classList.contains('active'));
    if (!links.length || index < 0) { nav.classList.remove('grit-fluid-nav'); return; }
    const countValue = String(links.length), indexValue = String(index);
    if (nav.style.getPropertyValue('--fluid-nav-count') !== countValue) nav.style.setProperty('--fluid-nav-count', countValue);
    if (nav.style.getPropertyValue('--fluid-nav-index') !== indexValue) nav.style.setProperty('--fluid-nav-index', indexValue);
    if (!nav.classList.contains('grit-fluid-nav')) nav.classList.add('grit-fluid-nav');
  }
  function attach() {
    const nextNav = document.querySelector('.mobile-nav');
    if (nextNav !== nav) {
      navObserver?.disconnect(); nav = nextNav;
      if (nav) {
        updateNav();
        navObserver = new MutationObserver(records => {
          if (records.some(r => r.type === 'childList' || r.target.matches?.('.mobile-nav-link'))) updateNav();
        });
        navObserver.observe(nav,{subtree:true,attributes:true,attributeFilter:['class'],childList:true});
      }
    }
    const nextRoute = document.querySelector('.route-enter');
    if (nextRoute !== route) {
      routeObserver?.disconnect(); route = nextRoute;
      if (route) {
        route.querySelectorAll(timerSelector).forEach(updateDigits);
        routeObserver = new MutationObserver(records => {
          const changed = new Set();
          for (const r of records) {
            const el = r.target.nodeType === 1 ? r.target : r.target.parentElement;
            const timer = el?.closest(timerSelector);
            if (timer) changed.add(timer);
            if (r.type === 'childList') for (const n of r.addedNodes) if(n.nodeType===1) {
              if(n.matches(timerSelector)) changed.add(n);
              n.querySelectorAll(timerSelector).forEach(x=>changed.add(x));
            }
          }
          changed.forEach(updateDigits);
        });
        routeObserver.observe(route,{subtree:true,childList:true,characterData:true});
      }
    }
  }
  function vibrate() {
    const now = performance.now();
    if (root.dataset.gritHaptics === 'off' || now - lastHaptic < 85 || document.hidden || reduced.matches || typeof navigator.vibrate !== 'function') return;
    lastHaptic = now;
    try { navigator.vibrate(8); } catch (_) { /* unsupported or permission denied */ }
  }
  // Trusted click/change only: no haptics on scroll, timer ticks or synthetic events.
  document.addEventListener('click', e => {
    if (!e.isTrusted || !(e.target instanceof Element)) return;
    const control = e.target.closest('button,.mobile-nav-link,.sidebar-link,[role="button"]');
    if (control && !control.matches(':disabled,[aria-disabled="true"]') && !control.closest('.settings-switch')) vibrate();
  }, {capture:true,passive:true});
  document.addEventListener('change', e => {
    if (e.isTrusted && e.target instanceof Element && e.target.matches('.settings-switch input,[role="switch"]')) vibrate();
  }, {capture:true,passive:true});
  function start() {
    const app = document.getElementById('root');
    if (!app) return;
    attach();
    // Only react to structural changes that can replace the route or navigation.
    new MutationObserver(records => {
      if ((nav && !nav.isConnected) || (route && !route.isConnected) || records.some(r => [...r.addedNodes,...r.removedNodes].some(n => n.nodeType===1 && (n.matches('.mobile-nav,.route-enter') || n.querySelector('.mobile-nav,.route-enter'))))) attach();
    }).observe(app,{childList:true,subtree:true});
    requestAnimationFrame(()=>requestAnimationFrame(()=>root.classList.add('grit-fluid-ready')));
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded',start,{once:true}); else start();
})();

/* data-premium-controls */
