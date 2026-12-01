// DOM + formatting helpers shared by every page.
import { icon } from './icons.js';

/** Hyperscript: h('div', { class: 'x', onclick }, child, 'text', [more]) */
export function h(tag, props, ...children) {
  const el = typeof tag === 'string' ? document.createElement(tag) : tag;
  if (props && (typeof props !== 'object' || props instanceof Node || Array.isArray(props))) {
    children.unshift(props);
    props = null;
  }
  if (props) {
    for (const [k, v] of Object.entries(props)) {
      if (v === undefined || v === null || v === false) continue;
      if (k === 'class' || k === 'className') el.className = v;
      else if (k === 'style' && typeof v === 'object') Object.assign(el.style, v);
      else if (k === 'dataset') Object.assign(el.dataset, v);
      else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
      else if (k === 'html') el.innerHTML = v;
      else if (k in el && typeof v !== 'string' && k !== 'list') el[k] = v;
      else if (v === true) el.setAttribute(k, '');
      else el.setAttribute(k, v);
    }
  }
  append(el, children);
  return el;
}

function append(el, children) {
  for (const c of children) {
    if (c === null || c === undefined || c === false || c === '') continue;
    if (Array.isArray(c)) append(el, c);
    else el.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
}

// Let append()/replaceChildren() accept the same children as h(): conditional
// `cond ? node : null` values are skipped and arrays are flattened, instead of
// rendering the literal text "null"/"false".
const clean = (children) => children.flat(Infinity).filter((c) => c !== null && c !== undefined && c !== false && c !== '');
for (const proto of [Element.prototype, DocumentFragment.prototype]) {
  for (const name of ['append', 'prepend', 'replaceChildren', 'after', 'before']) {
    const native = proto[name];
    if (!native || native.__vtWrapped) continue;
    const wrapped = function (...children) {
      return native.apply(this, clean(children));
    };
    wrapped.__vtWrapped = true;
    proto[name] = wrapped;
  }
}

export const $ = (sel, root = document) => root.querySelector(sel);
export const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
export { icon };

export function clear(el) {
  while (el.firstChild) el.firstChild.remove();
  return el;
}

/** Route every external image through the ViTube image proxy (no Google requests from the browser). */
export function img(url) {
  if (!url) return '';
  if (url.startsWith('/') || url.startsWith('data:') || url.startsWith('blob:')) return url;
  if (url.startsWith('//')) url = `https:${url}`;
  return `/img?u=${encodeURIComponent(url)}`;
}

export function thumbFor(id, q = 'hqdefault') {
  return img(`https://i.ytimg.com/vi/${id}/${q}.jpg`);
}

export function lazyImg(src, alt = '', cls = '') {
  const el = h('img', { alt, class: cls, loading: 'lazy', decoding: 'async', referrerpolicy: 'no-referrer' });
  el.addEventListener('load', () => el.classList.add('loaded'), { once: true });
  el.addEventListener('error', () => {
    // fall back to the default YouTube thumbnail if a high-res variant is missing
    const m = /vi%2F([\w-]{11})%2F/.exec(el.src);
    if (m && !el.dataset.fallback) {
      el.dataset.fallback = '1';
      el.src = thumbFor(m[1], 'mqdefault');
    } else el.style.visibility = 'hidden';
  });
  el.src = src;
  return el;
}

export function avatar(src, name = '', size = 36) {
  if (src) {
    const el = lazyImg(img(src), '', 'avatar');
    el.width = el.height = size;
    return el;
  }
  return h('div', { class: 'avatar letter', style: { width: `${size}px`, height: `${size}px`, fontSize: `${Math.round(size / 2.4)}px` } }, (name || '?').replace(/^@/, '').charAt(0).toUpperCase());
}

// ───────── formatting ─────────
export function fmtDuration(s) {
  s = Math.max(0, Math.floor(Number(s) || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}` : `${m}:${String(sec).padStart(2, '0')}`;
}

const compact = new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1 });
export function fmtCount(n) {
  if (n === null || n === undefined || n === '') return '';
  const num = typeof n === 'number' ? n : Number(String(n).replace(/[^\d]/g, ''));
  if (!Number.isFinite(num)) return String(n);
  return compact.format(num);
}
export function fmtViews(v) {
  if (typeof v === 'number') return `${fmtCount(v)} views`;
  if (!v) return '';
  const m = String(v).match(/^([\d,.\s]+)\s*(views?|watching.*)$/i);
  if (m && !/[KMB]/i.test(m[1])) {
    const n = Number(m[1].replace(/[,.\s]/g, ''));
    if (Number.isFinite(n)) return `${fmtCount(n)} ${/watch/i.test(m[2]) ? 'watching' : 'views'}`;
  }
  return String(v);
}

const rtf = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' });
export function timeAgo(date) {
  if (!date) return '';
  const d = typeof date === 'number' ? date : Date.parse(date);
  if (!Number.isFinite(d)) return String(date);
  const s = (d - Date.now()) / 1000;
  const units = [['year', 31557600], ['month', 2629800], ['week', 604800], ['day', 86400], ['hour', 3600], ['minute', 60]];
  for (const [u, sec] of units) if (Math.abs(s) >= sec) return rtf.format(Math.round(s / sec), u);
  return 'just now';
}

export function dayLabel(ts) {
  const d = new Date(ts);
  const today = new Date();
  const y = new Date();
  y.setDate(today.getDate() - 1);
  if (d.toDateString() === today.toDateString()) return 'Today';
  if (d.toDateString() === y.toDateString()) return 'Yesterday';
  const diff = (today - d) / 86400000;
  return d.toLocaleDateString(undefined, diff < 7 ? { weekday: 'long' } : { month: 'long', day: 'numeric', year: d.getFullYear() === today.getFullYear() ? undefined : 'numeric' });
}

export function parseTime(t) {
  if (!t) return 0;
  if (/^\d+$/.test(t)) return Number(t);
  const m = String(t).match(/(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?/);
  return m ? (Number(m[1] || 0) * 3600 + Number(m[2] || 0) * 60 + Number(m[3] || 0)) : 0;
}

export function debounce(fn, ms = 200) {
  let t;
  return (...a) => {
    clearTimeout(t);
    t = setTimeout(() => fn(...a), ms);
  };
}

export function uid(prefix = '') {
  return prefix + Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
}

export function download(filename, text, type = 'application/json') {
  const a = h('a', { href: URL.createObjectURL(new Blob([text], { type })), download: filename });
  document.body.append(a);
  a.click();
  setTimeout(() => {
    URL.revokeObjectURL(a.href);
    a.remove();
  }, 1000);
}

export function shuffle(arr) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

export function isTyping(e) {
  const t = e.target;
  return t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName));
}

/** Calls `cb` when `sentinel` scrolls into view. Returns a disposer. */
export function onVisible(sentinel, cb, margin = '800px') {
  const io = new IntersectionObserver((entries) => {
    if (entries.some((e) => e.isIntersecting)) cb();
  }, { rootMargin: margin });
  io.observe(sentinel);
  return () => io.disconnect();
}
