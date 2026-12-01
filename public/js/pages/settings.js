import { h, icon, clear } from '../util.js';
import { settings, setSetting, onSettings, SB_CATEGORIES, DEFAULTS, replaceSettings } from '../settings.js';
import { ACCENTS } from '../theme.js';
import * as store from '../store.js';
import { api } from '../api.js';
import { toast, keyboardHelp, confirmDialog } from '../components.js';

const SECTIONS = [
  ['appearance', 'Appearance', 'palette'],
  ['playback', 'Playback', 'play'],
  ['sponsorblock', 'SponsorBlock', 'zap'],
  ['content', 'Content & feed', 'filter'],
  ['region', 'Language & region', 'globe'],
  ['privacy', 'Privacy & sync', 'shieldCheck'],
  ['about', 'About', 'info'],
];

const REGIONS = { US: 'United States', GB: 'United Kingdom', IN: 'India', CA: 'Canada', AU: 'Australia', DE: 'Germany', FR: 'France', ES: 'Spain', IT: 'Italy', NL: 'Netherlands', SE: 'Sweden', BR: 'Brazil', MX: 'Mexico', JP: 'Japan', KR: 'South Korea', ID: 'Indonesia', PH: 'Philippines', TR: 'Turkey', RU: 'Russia', PL: 'Poland', AE: 'UAE', SA: 'Saudi Arabia', NG: 'Nigeria', ZA: 'South Africa', SG: 'Singapore', AR: 'Argentina' };
const LANGS = { en: 'English', hi: 'हिन्दी', ta: 'தமிழ்', te: 'తెలుగు', ml: 'മലയാളം', kn: 'ಕನ್ನಡ', bn: 'বাংলা', mr: 'मराठी', es: 'Español', fr: 'Français', de: 'Deutsch', it: 'Italiano', pt: 'Português', nl: 'Nederlands', ru: 'Русский', ja: '日本語', ko: '한국어', zh: '中文', ar: 'العربية', tr: 'Türkçe', pl: 'Polski', id: 'Bahasa Indonesia', sv: 'Svenska' };

export default function settingsPage({ view, route, setTitle, isStale }) {
  setTitle('Settings');
  const render = () => {
    if (isStale()) return;
    const y = window.scrollY;
    clear(view).append(
      h('div', { class: 'page-head' }, h('h1', icon('settings', 'l'), 'Settings')),
      h('div', { class: 'settings-layout' },
        h('nav', { class: 'settings-nav' }, SECTIONS.map(([id, name, ic]) => h('a', { class: 'nav-item', href: `#${id}`, onclick: (e) => { e.preventDefault(); document.getElementById(id)?.scrollIntoView({ behavior: 'smooth' }); } }, icon(ic), h('span', { class: 'label' }, name)))),
        h('div', appearance(), playback(), sponsorblock(), content(), region(), privacy(), about())));
    window.scrollTo(0, y);
  };
  render();
  const section = route.params[0];
  if (section) requestAnimationFrame(() => document.getElementById(section)?.scrollIntoView());
  const off = onSettings((k) => {
    if (['theme', 'accent', 'density', 'blockedChannels', 'blockedKeywords', '*', 'sbCategories', 'sponsorBlock', 'sync'].includes(k)) render();
  });
  return off;
}

// ───────── building blocks ─────────
function sectionEl(id, title, ic, desc, ...rows) {
  const rs = rows.flat().filter(Boolean);
  if (rs.length) rs[rs.length - 1].classList.add('last');
  return h('section', { class: 'settings-section', id }, h('h2', icon(ic), title), desc ? h('p', desc) : null, rs);
}
function row(label, help, control, { stack = false } = {}) {
  return h('div', { class: `setting${stack ? ' stack' : ''}` }, h('div', h('div', { class: 'label' }, label), help ? h('div', { class: 'help' }, help) : null), h('div', { class: 'control' }, control));
}
function toggle(key, onChange) {
  return h('span', { class: 'switch' }, h('input', { type: 'checkbox', checked: !!settings[key], 'aria-label': key, onchange: (e) => { setSetting(key, e.target.checked); onChange?.(e.target.checked); } }), h('span'));
}
function select(key, options, { number = false } = {}) {
  return h('select', { class: 'input', 'aria-label': key, onchange: (e) => setSetting(key, number ? Number(e.target.value) : e.target.value) },
    Object.entries(options).map(([v, label]) => h('option', { value: v, selected: String(settings[key]) === String(v) }, label)));
}
function segmented(key, options) {
  return h('div', { class: 'segmented', role: 'radiogroup' }, options.map(([v, label, ic]) => h('button', {
    class: settings[key] === v ? 'active' : '', role: 'radio', 'aria-checked': String(settings[key] === v),
    onclick: () => setSetting(key, v),
  }, ic ? icon(ic, 's') : null, label)));
}

// ───────── sections ─────────
function appearance() {
  const themes = [['system', 'System', 'monitor'], ['light', 'Light', 'sun'], ['dark', 'Dark', 'moon']];
  return sectionEl('appearance', 'Appearance', 'palette', 'System follows your device’s light/dark preference automatically.',
    row('Theme', null, h('div', { class: 'theme-cards', style: { width: '100%' } }, themes.map(([v, label, ic]) => h('button', {
      class: `theme-card${settings.theme === v ? ' active' : ''}`, 'aria-pressed': String(settings.theme === v), onclick: () => setSetting('theme', v),
    }, h('div', { class: `preview ${v}` }, h('i'), h('div', h('i', { style: { height: '24%' } }), h('i', { style: { height: '18%', width: '60%' } }))), h('div', { class: 'name' }, icon(ic, 's'), label)))), { stack: true }),
    row('Accent colour', null, h('div', { class: 'accents' }, Object.entries(ACCENTS).map(([k, c]) => h('button', {
      class: `accent-dot${settings.accent === k ? ' active' : ''}`, title: k, 'aria-label': `${k} accent`, style: { background: c }, onclick: () => setSetting('accent', k),
    })))),
    row('Density', 'Compact shows more videos per row.', segmented('density', [['comfortable', 'Comfortable'], ['compact', 'Compact']])),
    row('Collapsed sidebar', 'Show only icons in the side navigation.', toggle('sidebarRail', (v) => document.body.classList.toggle('rail', v))));
}

function playback() {
  return sectionEl('playback', 'Playback', 'play', null,
    row('Autoplay next video', 'Plays the next video from the playlist or Up next.', toggle('autoplay')),
    row('Autoplay countdown', null, select('autoplayDelay', { 3: '3 seconds', 5: '5 seconds', 8: '8 seconds', 15: '15 seconds' }, { number: true })),
    row('Maximum quality', 'Adaptive streaming never goes above this.', select('quality', { auto: 'Auto (best for connection)', 2160: '2160p (4K)', 1440: '1440p', 1080: '1080p', 720: '720p', 480: '480p', 360: '360p' })),
    row('Preferred codec', 'AV1 saves bandwidth; H.264 is easiest on older devices and batteries.', select('codec', { auto: 'Auto', av1: 'AV1', vp9: 'VP9', h264: 'H.264 (AVC)' })),
    row('Default speed', null, select('speed', { 0.5: '0.5×', 0.75: '0.75×', 1: 'Normal', 1.25: '1.25×', 1.5: '1.5×', 1.75: '1.75×', 2: '2×' }, { number: true })),
    row('Resume where you left off', null, toggle('resume')),
    row('Captions on by default', null, toggle('captions')),
    row('Caption language', 'Auto-translated when the video has no captions in this language.', select('captionLang', LANGS)),
    row('Ambient mode', 'Soft glow around the player using colours from the video.', toggle('ambient')),
    row('Theater mode by default', null, toggle('theater')),
    row('Mini player', 'Keep watching in a small player while you browse.', toggle('miniPlayer')),
    row('Audio-only mode', 'Only download the audio stream — great for music and podcasts.', toggle('audioOnly')));
}

function sponsorblock() {
  return sectionEl('sponsorblock', 'SponsorBlock', 'zap', 'Crowd-sourced skipping of sponsor reads and other segments. Lookups use a hashed prefix of the video ID, through your ViTube server.',
    row('Enable SponsorBlock', null, toggle('sponsorBlock')),
    settings.sponsorBlock ? Object.entries(SB_CATEGORIES).map(([k, c]) => row(h('span', { style: { display: 'inline-flex', alignItems: 'center', gap: '10px' } }, h('span', { style: { width: '12px', height: '12px', borderRadius: '3px', background: c.color } }), c.name), null,
      h('div', { class: 'segmented' }, [['skip', 'Auto skip'], ['show', 'Ask'], ['off', 'Off']].filter(([v]) => k !== 'poi_highlight' || v !== 'skip').map(([v, label]) => h('button', {
        class: settings.sbCategories[k] === v ? 'active' : '',
        onclick: () => setSetting('sbCategories', { ...settings.sbCategories, [k]: v }),
      }, label))))) : null,
    settings.sponsorBlock ? row('Notify when skipping', 'Shows a small “Skipped · Undo” message.', toggle('sbNotify')) : null,
    row('Show dislike counts', 'Estimated dislikes from the Return YouTube Dislike project.', toggle('dislikes')));
}

function content() {
  const kwInput = h('input', { class: 'input', placeholder: 'Add keyword…', style: { width: '200px' } });
  const addKw = () => {
    const v = kwInput.value.trim();
    if (v && !settings.blockedKeywords.includes(v)) setSetting('blockedKeywords', [...settings.blockedKeywords, v]);
    kwInput.value = '';
  };
  kwInput.addEventListener('keydown', (e) => e.key === 'Enter' && addKw());
  return sectionEl('content', 'Content & feed', 'filter', null,
    row('Calm mode', 'No recommendations, no Shorts on Home, no autoplay pressure — just your subscriptions.', toggle('calmMode')),
    row('Hide Shorts everywhere', null, toggle('hideShorts')),
    row('Hide watched videos in feeds', null, toggle('hideWatched')),
    row('Recommended for you on Home', 'Computed only from your local watch history.', toggle('homeRecommendations')),
    row('Show comments', null, toggle('showComments')),
    row('Show “Up next” recommendations', null, toggle('showRelated')),
    row('Blocked channels', settings.blockedChannels.length ? null : 'Use “Don’t recommend channel” in any video menu.', h('div', { class: 'tag-list' }, settings.blockedChannels.map((c) => h('span', { class: 'tag' }, c.name || c.id || c,
      h('button', { 'aria-label': 'Unblock', onclick: () => setSetting('blockedChannels', settings.blockedChannels.filter((x) => x !== c)) }, icon('close', 's')))))),
    row('Blocked keywords', 'Videos whose title contains these words are hidden.', h('div', { class: 'control' },
      h('div', { class: 'tag-list' }, settings.blockedKeywords.map((k) => h('span', { class: 'tag' }, k, h('button', { 'aria-label': 'Remove', onclick: () => setSetting('blockedKeywords', settings.blockedKeywords.filter((x) => x !== k)) }, icon('close', 's'))))),
      kwInput, h('button', { class: 'btn small', onclick: addKw }, 'Add'))));
}

function region() {
  return sectionEl('region', 'Language & region', 'globe', 'Affects search results, trending and metadata language.',
    row('Content region', null, select('region', REGIONS)),
    row('Content language', null, select('language', LANGS)));
}

function privacy() {
  const syncStatus = h('span', { class: 'muted', style: { fontSize: '13px' } });
  return sectionEl('privacy', 'Privacy & sync', 'shieldCheck', 'ViTube never sends your library to YouTube. Video, image and stream requests go through your ViTube server so Google never sees your browser.',
    row('Pause watch history', null, toggle('pauseHistory')),
    row('Pause search history', null, toggle('pauseSearchHistory')),
    row('Clear search history', null, h('button', { class: 'btn small', onclick: () => { store.library().searchHistory.slice().forEach(store.removeSearch); toast('Search history cleared'); } }, 'Clear')),
    row('Sync library with this server', 'Keep subscriptions, history and playlists in sync across your devices by storing them on your ViTube server. Protect the server with VITUBE_PASSWORD.',
      h('div', { class: 'control' }, syncStatus, settings.sync ? h('button', { class: 'btn small', onclick: async () => {
        syncStatus.textContent = 'Syncing…';
        try {
          const r = await store.pullFromServer();
          syncStatus.textContent = r === 'pulled' ? 'Downloaded newer library' : r === 'pushed' ? 'Uploaded your library' : 'Up to date';
        } catch (e) {
          syncStatus.textContent = e.message;
        }
      } }, icon('sync', 's'), 'Sync now') : null, toggle('sync', async (on) => { if (on) await store.pullFromServer().catch(() => toast('Server sync is not available')); }))),
    row('Backup, import & export', null, h('a', { class: 'btn small', href: '/import' }, 'Open')),
    row('Reset settings', 'Restore every setting to its default value.', h('button', { class: 'btn small outline', onclick: async () => {
      if (await confirmDialog('Reset all settings?', 'Your library is not affected.', { confirm: 'Reset' })) {
        replaceSettings(DEFAULTS);
        toast('Settings reset');
      }
    } }, 'Reset')));
}

function about() {
  const health = h('span', { class: 'muted' }, 'Checking…');
  api.health().then((r) => {
    health.textContent = `Server OK · v${r.version}${r.mock ? ' · mock data' : ''} · HD downloads ${r.ffmpeg ? 'available' : 'unavailable (install ffmpeg)'}`;
  }).catch(() => (health.textContent = 'Server unreachable'));
  return sectionEl('about', 'About ViTube', 'info', null,
    row('ViTube', 'A private, ad-free YouTube client. Self-hosted, open source, no Google account required.', h('span', { class: 'badge-time', style: { position: 'static', background: 'var(--accent)' } }, 'No ads')),
    row('Server status', null, health),
    row('Keyboard shortcuts', null, h('button', { class: 'btn small', onclick: keyboardHelp }, icon('keyboard', 's'), 'Show')));
}
