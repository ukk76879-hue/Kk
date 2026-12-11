// Static check of the patched themed bundle: it must parse as an ES module and the
// injected notch-ring code must bind to the bundle's module-level Capacitor/React/JSX vars.
// Usage: node verify_js.mjs PATCHED_BUNDLE.js
import { readFileSync } from 'node:fs';
import * as acorn from 'acorn';
import * as eslintScope from 'eslint-scope';

const src = readFileSync(process.argv[2], 'utf8');
const ast = acorn.parse(src, { ecmaVersion: 'latest', sourceType: 'module', ranges: true });
const manager = eslintScope.analyze(ast, { ecmaVersion: 2022, sourceType: 'module' });
const mod = manager.scopes.find((s) => s.type === 'module');
const fail = (msg) => { console.error(`verify_js: ${msg}`); process.exit(1); };
const v = (name) => mod.set.get(name) || fail(`${name} is not a module-scope binding`);
const initText = (name) => {
  const def = v(name).defs.find((d) => d.node && d.node.init);
  return def ? src.slice(def.node.init.range[0], def.node.init.range[1]) : '';
};

for (const n of ['gritNotchRing', 'useGritNotchRing', 'GritNotchRingSettings', 'GritInlineBlockerSettings', 'xa', '_', 'F']) v(n);
if (initText('Qn') !== 'Zn.registerPlugin') fail(`Qn is "${initText('Qn')}", expected Zn.registerPlugin`);
if (!initText('Zn').includes('Capacitor')) fail('Zn is not the Capacitor global');
if (initText('gritNotchRing') !== "Qn('NotchRing')") fail('gritNotchRing init mismatch');

// Every identifier referenced inside the injected functions must resolve (no new globals).
const allowedGlobals = new Set(['document', 'window', 'Event', 'Boolean', 'Number']);
for (const scope of manager.scopes) {
  const block = scope.block;
  const owner = block.id?.name || '';
  let p = scope; let inInjected = false;
  while (p) { const n = p.block.id?.name; if (n === 'useGritNotchRing' || n === 'GritNotchRingSettings') inInjected = true; p = p.upper; }
  if (!inInjected) continue;
  for (const ref of scope.references) {
    if (!ref.resolved && !allowedGlobals.has(ref.identifier.name)) fail(`unresolved ${ref.identifier.name} in ${owner || 'injected code'}`);
  }
}
console.log('verify_js: bundle parses and notch-ring bindings resolve');
