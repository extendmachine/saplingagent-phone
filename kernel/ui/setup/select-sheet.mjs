// Touch-friendly picker for native <select> elements, shared by the AI settings page
// (imported by main.tsx) and the runtime settings page (embedded as source text).
// On touch screens a tap opens a styled bottom sheet instead of the system list. The
// <select> stays the source of truth: choosing sets its value and dispatches input and
// change events, so page logic and React keep working. Self-contained on purpose: the
// runtime page embeds installSelectSheet.toString().
export function installSelectSheet(doc) {
  if (!doc || typeof doc.addEventListener !== 'function' || typeof window === 'undefined' || doc.__selectSheet) return;
  doc.__selectSheet = true;
  const touch = () => typeof window.matchMedia === 'function' && window.matchMedia('(pointer: coarse)').matches;
  const style = doc.createElement('style');
  style.textContent = [
    '.ss-backdrop{position:fixed;inset:0;z-index:2147483000;background:rgba(10,20,14,.38);display:flex;align-items:flex-end;justify-content:center;opacity:0;transition:opacity .18s ease}',
    '.ss-backdrop.ss-open{opacity:1}',
    '.ss-sheet{width:100%;max-width:560px;max-height:72vh;display:flex;flex-direction:column;background:var(--card,#fff);color:var(--ink,#1f2a23);border-radius:22px 22px 0 0;box-shadow:0 -10px 40px rgba(0,0,0,.18);transform:translateY(100%);transition:transform .24s cubic-bezier(.2,.8,.2,1);padding-bottom:env(safe-area-inset-bottom);font-family:inherit}',
    '.ss-open .ss-sheet{transform:none}',
    '.ss-grip{width:40px;height:5px;border-radius:3px;background:var(--line,#dfe5dc);margin:10px auto 4px;flex:none}',
    '.ss-title{font-size:13px;font-weight:600;color:var(--soft,#5d6c62);padding:6px 20px 10px;flex:none}',
    '.ss-list{overflow-y:auto;padding:0 10px 12px;-webkit-overflow-scrolling:touch}',
    '.ss-group{font-size:11px;letter-spacing:.08em;font-weight:700;color:var(--faint,#8a968d);padding:12px 12px 4px}',
    '.ss-option{display:flex;align-items:center;justify-content:space-between;gap:12px;width:100%;min-height:52px;padding:0 14px;margin:2px 0;border:0;border-radius:14px;background:transparent;color:inherit;font:inherit;font-size:16px;font-weight:500;text-align:left;cursor:pointer;transition:background .15s}',
    '.ss-option:active{background:var(--bg,#f3f5f1)}',
    '.ss-option[aria-selected=true]{background:var(--brand-soft,#e6f0e8);color:var(--brand,#22694a);font-weight:650}',
    '.ss-option[aria-selected=true]:after{content:"";flex:none;width:7px;height:13px;margin-right:4px;border:solid currentColor;border-width:0 2.4px 2.4px 0;transform:rotate(45deg) translate(-2px,-2px)}',
    '.ss-option:disabled{opacity:.4}',
    '.ss-option span{min-width:0;overflow-wrap:anywhere}',
    '@media(prefers-reduced-motion:reduce){.ss-backdrop,.ss-sheet{transition:none}}',
  ].join('\n');
  (doc.head || doc.documentElement).appendChild(style);

  function labelOf(select) {
    const named = select.getAttribute('aria-label');
    const label = select.closest('label');
    if (label) {
      const copy = label.cloneNode(true);
      for (const extra of copy.querySelectorAll('select')) extra.remove();
      const text = copy.textContent.replace(/\s+/g, ' ').trim();
      if (text) return text;
    }
    return named || '';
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
    backdrop.className = 'ss-backdrop';
    const sheet = doc.createElement('div');
    sheet.className = 'ss-sheet';
    sheet.setAttribute('role', 'listbox');
    const title = labelOf(select);
    sheet.setAttribute('aria-label', title || 'Options');
    sheet.appendChild(Object.assign(doc.createElement('div'), { className: 'ss-grip' }));
    if (title) sheet.appendChild(Object.assign(doc.createElement('div'), { className: 'ss-title', textContent: title }));
    const list = doc.createElement('div');
    list.className = 'ss-list';
    let selected = null;
    const add = option => {
      const item = doc.createElement('button');
      item.type = 'button';
      item.className = 'ss-option';
      item.setAttribute('role', 'option');
      item.setAttribute('aria-selected', String(option.selected));
      item.disabled = option.disabled;
      item.appendChild(Object.assign(doc.createElement('span'), { textContent: option.textContent }));
      item.addEventListener('click', () => { close(); choose(select, option.value); });
      if (option.selected) selected = item;
      list.appendChild(item);
    };
    for (const child of select.children) {
      if (child.tagName === 'OPTGROUP') {
        list.appendChild(Object.assign(doc.createElement('div'), { className: 'ss-group', textContent: child.label }));
        for (const option of child.children) if (!option.hidden) add(option);
      } else if (child.tagName === 'OPTION' && !child.hidden) add(child);
    }
    sheet.appendChild(list);
    backdrop.appendChild(sheet);
    let closed = false;
    function close() {
      if (closed) return;
      closed = true;
      doc.removeEventListener('keydown', onKey, true);
      backdrop.classList.remove('ss-open');
      setTimeout(() => backdrop.remove(), 260);
      try { select.focus({ preventScroll: true }); } catch { /* not focusable */ }
    }
    function onKey(event) { if (event.key === 'Escape') { event.preventDefault(); close(); } }
    backdrop.addEventListener('click', event => { if (event.target === backdrop) close(); });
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
