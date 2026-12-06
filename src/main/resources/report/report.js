(() => {
  const rows = [...document.querySelectorAll('#prs tbody tr')];
  const q = document.getElementById('q');
  const shown = document.getElementById('shown');
  const empty = document.getElementById('empty');
  const filters = [...document.querySelectorAll('button.chip.filter')];
  const state = new Map(); // tag -> 'require' | 'exclude'

  const controls = document.querySelector('.controls');
  const setOffset = () => document.documentElement.style.setProperty('--controls-h', controls.offsetHeight + 'px');
  setOffset(); window.addEventListener('resize', setOffset);

  function apply() {
    const text = q.value.trim().toLowerCase();
    let n = 0;
    for (const r of rows) {
      const tags = new Set(r.dataset.tags.split(' ').filter(Boolean));
      let ok = !text || r.dataset.search.includes(text);
      for (const [tag, mode] of state) {
        if (mode === 'require' && !tags.has(tag)) ok = false;
        if (mode === 'exclude' && tags.has(tag)) ok = false;
      }
      r.hidden = !ok;
      if (ok) n++;
    }
    shown.textContent = n + ' of ' + rows.length + ' shown';
    empty.hidden = n > 0;
  }

  for (const b of filters) {
    b.addEventListener('click', () => {
      const tag = b.dataset.tag;
      const next = { undefined: 'require', require: 'exclude', exclude: undefined }[state.get(tag)];
      b.classList.remove('require', 'exclude');
      if (next) { state.set(tag, next); b.classList.add(next); } else { state.delete(tag); }
      apply();
    });
  }
  q.addEventListener('input', apply);
  document.getElementById('reset').addEventListener('click', () => {
    q.value = ''; state.clear(); filters.forEach(b => b.classList.remove('require', 'exclude')); apply();
  });

  const tbody = document.querySelector('#prs tbody');
  document.querySelectorAll('#prs th').forEach((th, col) => {
    if (th.classList.contains('nosort')) return;
    th.addEventListener('click', () => {
      const asc = !th.classList.contains('asc');
      document.querySelectorAll('#prs th').forEach(h => h.classList.remove('asc', 'desc'));
      th.classList.add(asc ? 'asc' : 'desc');
      const num = th.dataset.type === 'num';
      const key = r => { const c = r.children[col]; const v = c.dataset.sort ?? c.textContent.trim().toLowerCase(); return num ? Number(v) : v; };
      rows.sort((a, b) => { const x = key(a), y = key(b); return (x < y ? -1 : x > y ? 1 : 0) * (asc ? 1 : -1); });
      rows.forEach(r => tbody.appendChild(r));
    });
  });
  apply();
})();
