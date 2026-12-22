// Lists the empty, fillable fields of one frame and tags each with data-ja-id.
prefix => {
  const text = e => (e ? e.innerText || e.textContent || '' : '').replace(/\s+/g, ' ').trim().slice(0, 400);
  const shown = e => {
    if (!e) return false;
    const r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 1 && r.height > 1 && s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  };
  const own = e => {
    const by = (e.getAttribute('aria-labelledby') || '').split(/\s+/).filter(Boolean)
      .map(i => text(document.getElementById(i))).join(' ').trim();
    return text(e.labels && e.labels[0]) || by || e.getAttribute('aria-label') || '';
  };
  const group = e => {
    const g = e.closest('fieldset,[role=group],[role=radiogroup]');
    if (g) {
      const by = g.getAttribute('aria-labelledby');
      const t = text(g.querySelector('legend')) || text(by && document.getElementById(by)) || g.getAttribute('aria-label');
      if (t) return t;
    }
    return '';
  };
  const near = e => { // text of the closest ancestor that has any
    for (let p = e.parentElement, i = 0; p && i < 5; p = p.parentElement, i++) if (text(p)) return text(p);
    return e.getAttribute('placeholder') || e.name || '';
  };
  const req = (e, label) => e.required || e.getAttribute('aria-required') === 'true' || /[*\u2731]\s*$/.test(label);
  let n = window.__jaNext || 0;
  const out = [], groups = new Set();
  const add = (e, type, label, options, required) => {
    if (!e.dataset.jaId) e.dataset.jaId = prefix + '-' + n++;
    out.push({ id: e.dataset.jaId, type, label, required, options });
  };
  for (const e of document.querySelectorAll('input,textarea,select')) {
    const type = e.tagName === 'INPUT' ? e.type : e.tagName.toLowerCase();
    if (e.disabled || e.readOnly && e.getAttribute('role') !== 'combobox') continue;
    if (['hidden', 'submit', 'button', 'image', 'reset', 'password', 'search'].includes(type)) continue;
    if (type === 'file') {
      if (e.files.length || /^image\//.test(e.accept)) continue;
      // The input itself is often hidden behind a styled button, but its surroundings must be on screen.
      if (!(e.parentElement.checkVisibility() || shown(e.labels && e.labels[0]))) continue;
      const label = [own(e), group(e), near(e), e.name, e.id].filter(Boolean).join(' | ');
      add(e, 'file', label, [], req(e, own(e) || group(e)));
    } else if (type === 'radio') {
      const all = [...document.getElementsByName(e.name)].filter(r => r.type === 'radio' && r.form === e.form);
      if (groups.has(e.name) || all.some(r => r.checked) || !all.some(r => shown(r) || shown(r.labels && r.labels[0]))) continue;
      groups.add(e.name);
      const options = all.map(r => own(r) || r.value);
      const label = group(e) || near(e.parentElement || e);
      add(e, 'radio', label, options, all.some(r => req(r, label)));
      all.forEach(r => { r.dataset.jaGroup = e.dataset.jaId; });
    } else if (type === 'checkbox') {
      if (e.checked || !(shown(e) || shown(e.labels && e.labels[0]))) continue;
      const mine = own(e) || near(e), g = group(e);
      add(e, 'checkbox', g ? g + ' -> ' + mine : mine, [], req(e, mine));
    } else {
      if (!shown(e)) continue;
      const label = own(e) || group(e) || near(e);
      if (type === 'select') {
        if (e.selectedIndex > 0 || e.dataset.jaDone) continue;
        add(e, 'select', label, [...e.options].map(o => text(o)).filter(Boolean).slice(0, 300), req(e, label));
      } else if (e.getAttribute('role') === 'combobox' && !e.value) {
        if (e.dataset.jaDone) continue;
        add(e, 'combobox', label, [], req(e, label));
      } else if (!e.value) {
        add(e, type === 'textarea' ? 'textarea' : type, label, [], req(e, label));
      }
    }
  }
  window.__jaNext = n;
  return out;
}
