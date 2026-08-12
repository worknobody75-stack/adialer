// Smoke test for adialer.html embedded JS — runs in Node with a minimal DOM mock.
const fs = require('fs');
const html = fs.readFileSync('app/src/main/assets/adialer.html', 'utf8');
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];

function makeEl(id) {
  const cls = new Set();
  return {
    id: id || '', _children: [], style: {}, value: '', textContent: '', className: '',
    classList: {
      add: c => cls.add(c),
      remove: c => cls.delete(c),
      toggle: (c, f) => { const on = f === undefined ? !cls.has(c) : f; on ? cls.add(c) : cls.delete(c); return on; },
      contains: c => cls.has(c)
    },
    appendChild: function (ch) { this._children.push(ch); return ch; },
    removeChild: function (ch) { const i = this._children.indexOf(ch); if (i >= 0) this._children.splice(i, 1); },
    addEventListener: function () {}, setAttribute: function () {}, getAttribute: function () { return null; },
    select: function () {}, remove: function () {},
    querySelectorAll: function () { return []; }, firstChild: null, onclick: null
  };
}
const els = {};
const doc = {
  documentElement: makeEl('html'),
  createElement: t => { const e = makeEl(); e.tagName = t; return e; },
  createTextNode: t => ({ text: t }),
  getElementById: id => { if (!els[id]) els[id] = makeEl(id); return els[id]; },
  querySelectorAll: sel => Object.values(els),
  addEventListener: () => {}, body: makeEl('body')
};
const ctx = {
  document: doc,
  window: {
    onAndroidReady: null,
    matchMedia: () => ({ matches: false, addEventListener: () => {} }),
    prompt: () => null,
    requestAnimationFrame: fn => fn(),
    addEventListener: () => {}
  },
  localStorage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
  navigator: {}, requestAnimationFrame: fn => fn(),
  setTimeout: setTimeout, clearTimeout: clearTimeout,
  console: console, JSON: JSON, Date: Date, Math: Math
};

const tests = [
  ['switchTab dialer', () => switchTab('dialer')],
  ['loadCallHistory (demo)', () => loadCallHistory()],
  ['renderVisibleCalls (demo)', () => renderVisibleCalls()],
  ['loadContacts (demo)', () => loadContacts()],
  ['loadFavourites', () => loadFavourites()],
  ['loadStats (demo)', () => loadStats()],
  ['renderStats via getDemoStats', () => renderStats(getDemoStats())],
  ['openProfile', () => openProfile('Rahul Mehta', '9876500007')],
  ['filterCalls missed', () => filterCalls('missed')],
  ['filterCalls spam', () => filterCalls('spam')],
  ['filterCalls all', () => filterCalls('all')],
  ['dialPress 8,5,9', () => { dialPress('8'); dialPress('5'); dialPress('9'); }],
  ['dialDelete', () => dialDelete()],
  ['toggleFav on+off', () => { toggleFav('Rahul Mehta', '9876500007'); toggleFav('Rahul Mehta', '9876500007'); }],
  ['showCallMenu', () => showCallMenu({ name: 'A', number: '123', type: 'incoming', date: 't', duration: '1s' })],
  ['copyText', () => copyText('12345')],
  ['setTheme dark', () => setTheme('dark')],
  ['setTheme system', () => setTheme('system')],
  ['changeMonth -1/0', () => { changeMonth(-1); changeMonth(1); }],
  ['renderStatsPermissionNeeded', () => renderStatsPermissionNeeded()],
  ['toggleShowDurations', () => toggleShowDurations()],
  ['dialClearAll', () => dialClearAll()],
  ['switchTab contacts', () => switchTab('contacts')],
  ['switchTab stats', () => switchTab('stats')],
  ['openSettings', () => openSettings()],
  ['toggleAutoReply (no bridge)', () => toggleAutoReply()],
  ['window.androidPermissionResult(false)', () => window.androidPermissionResult(false)]
];

const runner = `
;(function run(){
  const cases = ${JSON.stringify(tests.map(t => t[0]))};
  const fns = [${tests.map((t, i) => `fn${i}`).join(', ')}];
  const results = [];
  fns.forEach((fn, i) => {
    try { fn(); results.push('PASS ' + cases[i]); }
    catch (e) { results.push('FAIL ' + cases[i] + ': ' + e.message); }
  });
  console.log(results.join('\\n'));
  const fails = results.filter(r => r.startsWith('FAIL'));
  if (fails.length) { console.error(fails.length + ' FAILED'); process.exit(1); }
  console.log('ALL FUNCTIONAL TESTS PASSED');
})();
`;

const fnBody = `
${script}
${tests.map((t, i) => `function fn${i}(){ ${runner ? '' : ''} }`).join('\n')}
`;

// Build: script + per-test wrappers that call through `with`-free local scope.
const decls = tests.map((t, i) => `function fn${i}() { (${t[1].toString()})(); }`).join('\n');
const code = script + '\n' + decls + '\n' + runner;
const fn = new Function(...Object.keys(ctx), code);
try {
  fn(...Object.values(ctx));
} catch (e) {
  console.error('HARNESS ERROR:', e.message);
  process.exit(1);
}
