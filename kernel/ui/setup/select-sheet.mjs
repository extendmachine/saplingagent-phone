// Touch-friendly picker for native <select> elements. Kernel pages use it directly
// (main.tsx imports it; the runtime, maintenance and help pages embed its source), and
// the Android app injects the same source into every page it shows. On touch screens a
// tap opens a styled bottom sheet instead of the system list. The <select> stays the
// source of truth: choosing sets its value and dispatches input and change events, so
// page logic and React keep working. Self-contained on purpose: callers embed
// installSelectSheet.toString(). Installing twice is a no-op.
export function installSelectSheet(doc) {
  if (!doc || typeof doc.addEventListener !== 'function' || typeof window === 'undefined' || doc.__selectSheet) return;
  doc.__selectSheet = true;
  const touch = () => typeof window.matchMedia === 'function' && window.matchMedia('(pointer: coarse)').matches;
  const style = doc.createElement('style');
  style.textContent = [
    '.ss-backdrop{position:fixed;inset:0;z-index:2147483000;background:rgba(10,20,14,.38);display:flex;align-items:flex-end;justify-content:center;opacity:0;transition:opacity .18s ease;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif}',
    '.ss-backdrop.ss-open{opacity:1}',
    '.ss-sheet{--ss-card:var(--card,#fff);--ss-ink:var(--ink,#1f2a23);--ss-soft:var(--soft,#5d6c62);--ss-line:var(--line,#dfe5dc);--ss-press:var(--bg,#f1f4ef);--ss-pick:var(--brand-soft,#e6f0e8);--ss-brand:var(--brand,#22694a)}',
    '.ss-dark .ss-sheet{--ss-card:var(--card,#1a211d);--ss-ink:var(--ink,#e6ece7);--ss-soft:var(--soft,#a7b4ab);--ss-line:var(--line,#2f3933);--ss-press:var(--bg,#232b26);--ss-pick:var(--brand-soft,#21352a);--ss-brand:var(--brand,#6cc495)}',
    '.ss-backdrop.ss-dark{background:rgba(0,0,0,.55)}',
    '.ss-sheet{box-sizing:border-box;width:100%;max-width:560px;max-height:76vh;display:flex;flex-direction:column;background:var(--ss-card);color:var(--ss-ink);border-radius:22px 22px 0 0;box-shadow:0 -10px 40px rgba(0,0,0,.18);transform:translateY(100%);transition:transform .24s cubic-bezier(.2,.8,.2,1);padding-bottom:env(safe-area-inset-bottom)}',
    '.ss-open .ss-sheet{transform:none}',
    '.ss-grip{width:40px;height:5px;border-radius:3px;background:var(--ss-line);margin:10px auto 4px;flex:none}',
    '.ss-title{font-size:13px;font-weight:600;color:var(--ss-soft);padding:6px 20px 10px;flex:none;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.ss-search{box-sizing:border-box;display:block;margin:0 14px 8px;width:calc(100% - 28px);min-height:44px;padding:0 14px;border:1px solid var(--ss-line);border-radius:12px;background:var(--ss-press);color:var(--ss-ink);font:inherit;font-size:16px;flex:none;outline:0}',
    '.ss-search:focus{border-color:var(--ss-brand)}',
    '.ss-list{overflow-y:auto;overscroll-behavior:contain;padding:0 10px 12px;-webkit-overflow-scrolling:touch}',
    '.ss-group{font-size:11px;letter-spacing:.08em;font-weight:700;color:var(--ss-soft);padding:12px 12px 4px}',
    '.ss-option{box-sizing:border-box;display:flex;align-items:center;justify-content:space-between;gap:12px;width:100%;min-height:52px;padding:8px 14px;margin:2px 0;border:0;border-radius:14px;background:transparent;color:inherit;font:inherit;font-size:16px;font-weight:500;line-height:1.3;text-align:left;cursor:pointer;transition:background .15s;-webkit-tap-highlight-color:transparent}',
    '.ss-option:active{background:var(--ss-press)}',
    '.ss-option[aria-selected=true]{background:var(--ss-pick);color:var(--ss-brand);font-weight:650}',
    '.ss-option[aria-selected=true]:after{content:"";flex:none;width:7px;height:13px;margin-right:4px;border:solid currentColor;border-width:0 2.4px 2.4px 0;transform:rotate(45deg) translate(-2px,-2px)}',
    '.ss-option:disabled{opacity:.4}',
    '.ss-option[hidden],.ss-group[hidden],.ss-empty[hidden]{display:none}',
    '.ss-option span{min-width:0;overflow-wrap:anywhere}',
    '.ss-empty{padding:18px 14px;color:var(--ss-soft);font-size:14px}',
    '@media(prefers-reduced-motion:reduce){.ss-backdrop,.ss-sheet{transition:none}}',
  ].join('\n');
  (doc.head || doc.documentElement).appendChild(style);

  function labelOf(select) {
    const label = (select.labels && select.labels[0]) || select.closest('label');
    if (label) {
      const copy = label.cloneNode(true);
      for (const extra of copy.querySelectorAll('select')) extra.remove();
      const text = copy.textContent.replace(/\s+/g, ' ').trim();
      if (text) return text;
    }
    return select.getAttribute('aria-label') || select.title || '';
  }

  // A dark sheet on dark pages and a light one on light pages, whatever the system says.
  function darkPage() {
    for (const node of [doc.body, doc.documentElement]) {
      const match = node && getComputedStyle(node).backgroundColor.match(/rgba?\(([\d.]+),\s*([\d.]+),\s*([\d.]+)(?:,\s*([\d.]+))?/);
      if (!match || match[4] === '0') continue;
      return (0.299 * match[1] + 0.587 * match[2] + 0.114 * match[3]) < 128;
    }
    return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-color-scheme: dark)').matches;
  }

  function choose(select, value) {
    if (select.value === value) return;
    const setter = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set;
    setter.call(select, value);
    select.dispatchEvent(new Event('input', { bubbles: true }));
    select.dispatchEvent(new Event('change', { bubbles: true }));
  }

  function open(select) {
    const backdrop = doc.createElement('div');
    backdrop.className = darkPage() ? 'ss-backdrop ss-dark' : 'ss-backdrop';
    const sheet = doc.createElement('div');
    sheet.className = 'ss-sheet';
    sheet.setAttribute('role', 'dialog');
    sheet.setAttribute('aria-modal', 'true');
    const title = labelOf(select);
    sheet.setAttribute('aria-label', title || 'Options');
    sheet.appendChild(Object.assign(doc.createElement('div'), { className: 'ss-grip' }));
    if (title) sheet.appendChild(Object.assign(doc.createElement('div'), { className: 'ss-title', textContent: title }));
    const list = doc.createElement('div');
    list.className = 'ss-list';
    list.setAttribute('role', 'listbox');
    let selected = null;
    const rows = [];
    const add = (option, group) => {
      const item = doc.createElement('button');
      item.type = 'button';
      item.className = 'ss-option';
      item.setAttribute('role', 'option');
      item.setAttribute('aria-selected', String(option.selected));
      item.disabled = option.disabled;
      item.appendChild(Object.assign(doc.createElement('span'), { textContent: option.textContent.trim() || option.value }));
      item.addEventListener('click', () => { close(); choose(select, option.value); });
      if (option.selected) selected = item;
      rows.push({ item, group, text: (option.textContent + ' ' + option.value).toLowerCase() });
      list.appendChild(item);
    };
    for (const child of select.children) {
      if (child.tagName === 'OPTGROUP') {
        const head = Object.assign(doc.createElement('div'), { className: 'ss-group', textContent: child.label });
        list.appendChild(head);
        for (const option of child.children) if (!option.hidden) add(option, head);
      } else if (child.tagName === 'OPTION' && !child.hidden) add(child, null);
    }
    // Long lists (model catalogues) get a filter. It does not take focus, so the keyboard
    // appears only when the user taps it.
    if (rows.length > 10) {
      const search = doc.createElement('input');
      search.type = 'search';
      search.className = 'ss-search';
      search.placeholder = /^zh/i.test(doc.documentElement.lang || '') ? '搜索' : 'Search';
      search.setAttribute('aria-label', search.placeholder);
      search.autocomplete = 'off';
      const empty = Object.assign(doc.createElement('div'), { className: 'ss-empty', textContent: '—' });
      empty.hidden = true;
      list.appendChild(empty);
      search.addEventListener('input', () => {
        const query = search.value.trim().toLowerCase();
        const groups = new Set();
        let shown = 0;
        for (const row of rows) {
          const visible = !query || row.text.includes(query);
          row.item.hidden = !visible;
          if (visible) { shown++; if (row.group) groups.add(row.group); }
        }
        for (const head of list.querySelectorAll('.ss-group')) head.hidden = !!query && !groups.has(head);
        empty.hidden = shown > 0;
      });
      sheet.appendChild(search);
    }
    sheet.appendChild(list);
    backdrop.appendChild(sheet);

    let closed = false;
    let onPop = null;
    function dismiss() {
      closed = true;
      doc.removeEventListener('keydown', onKey, true);
      if (onPop) window.removeEventListener('popstate', onPop);
      backdrop.classList.remove('ss-open');
      setTimeout(() => backdrop.remove(), 260);
    }
    function close() {
      if (closed) return;
      dismiss();
      if (onPop && window.history.state && window.history.state.selectSheet) window.history.back();
      try { select.focus({ preventScroll: true }); } catch { /* not focusable */ }
    }
    function onKey(event) { if (event.key === 'Escape') { event.preventDefault(); close(); } }
    backdrop.addEventListener('click', event => { if (event.target === backdrop) close(); });
    // The Android back button closes the sheet instead of leaving the page.
    try {
      window.history.pushState({ ...(window.history.state || {}), selectSheet: true }, '');
      onPop = () => { if (!closed) dismiss(); };
      window.addEventListener('popstate', onPop);
    } catch { onPop = null; }
    doc.addEventListener('keydown', onKey, true);
    doc.body.appendChild(backdrop);
    requestAnimationFrame(() => {
      backdrop.classList.add('ss-open');
      if (selected) selected.scrollIntoView({ block: 'center' });
    });
  }

  const target = event => {
    const select = event.target && event.target.closest && event.target.closest('select');
    return select && !select.disabled && !select.multiple && select.size <= 1 && touch() ? select : null;
  };
  // The system list opens from the tap, so the tap is where it is replaced. A finger
  // that moved (a scroll that started on a select) leaves the page alone.
  let start = null;
  doc.addEventListener('touchstart', event => {
    const point = event.touches && event.touches[0];
    start = point ? { x: point.clientX, y: point.clientY } : null;
  }, { capture: true, passive: true });
  doc.addEventListener('touchend', event => {
    const select = target(event);
    const point = event.changedTouches && event.changedTouches[0];
    if (!select || !event.cancelable || !start || !point) return;
    if (Math.abs(point.clientX - start.x) > 10 || Math.abs(point.clientY - start.y) > 10) return;
    event.preventDefault();
    open(select);
  }, { capture: true, passive: false });
  doc.addEventListener('mousedown', event => {
    const select = target(event);
    if (!select) return;
    event.preventDefault();
    open(select);
  }, true);
  doc.addEventListener('keydown', event => {
    const select = target(event);
    if (!select || ![' ', 'Enter', 'ArrowDown', 'ArrowUp'].includes(event.key) || event.altKey) return;
    event.preventDefault();
    open(select);
  }, true);
}
