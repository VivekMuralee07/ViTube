// User preferences (localStorage, applied instantly).
const KEY = 'vitube.settings';

export const SB_CATEGORIES = {
  sponsor: { name: 'Sponsor', color: '#00d400', default: 'skip' },
  selfpromo: { name: 'Unpaid / self promotion', color: '#ffff00', default: 'skip' },
  interaction: { name: 'Interaction reminder (subscribe)', color: '#cc00ff', default: 'skip' },
  intro: { name: 'Intermission / intro animation', color: '#00ffff', default: 'show' },
  outro: { name: 'Endcards / credits', color: '#0202ed', default: 'show' },
  preview: { name: 'Preview / recap', color: '#008fd6', default: 'show' },
  music_offtopic: { name: 'Music: non-music section', color: '#ff9900', default: 'skip' },
  filler: { name: 'Filler tangent / jokes', color: '#7300ff', default: 'off' },
  poi_highlight: { name: 'Highlight', color: '#ff1684', default: 'show' },
};

export const DEFAULTS = {
  // appearance
  theme: 'system', // system | light | dark
  accent: 'violet',
  density: 'comfortable',
  sidebarRail: false,
  // playback
  autoplay: true,
  autoplayDelay: 8,
  quality: 'auto', // auto | 2160 | 1440 | 1080 | 720 | 480 | 360
  codec: 'auto', // auto | av1 | vp9 | h264
  speed: 1,
  volume: 1,
  muted: false,
  resume: true,
  captions: false,
  captionLang: (navigator.language || 'en').split('-')[0],
  ambient: true,
  theater: false,
  miniPlayer: true,
  audioOnly: false,
  // community
  sponsorBlock: true,
  sbCategories: Object.fromEntries(Object.entries(SB_CATEGORIES).map(([k, v]) => [k, v.default])),
  sbNotify: true,
  dislikes: true,
  // content
  hideShorts: false,
  calmMode: false,
  hideWatched: false,
  showComments: true,
  showRelated: true,
  homeRecommendations: true,
  blockedChannels: [],
  blockedKeywords: [],
  feedView: 'grid',
  // region / privacy
  region: 'US',
  language: 'en',
  pauseHistory: false,
  pauseSearchHistory: false,
  sync: false,
};

let current = load();
const listeners = new Set();

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) || '{}');
    return { ...DEFAULTS, ...saved, sbCategories: { ...DEFAULTS.sbCategories, ...(saved.sbCategories || {}) } };
  } catch {
    return { ...DEFAULTS };
  }
}

export const settings = new Proxy({}, {
  get: (_, k) => current[k],
  set: (_, k, v) => {
    setSetting(k, v);
    return true;
  },
});

export function setSetting(key, value) {
  if (current[key] === value) return;
  current = { ...current, [key]: value };
  localStorage.setItem(KEY, JSON.stringify(current));
  listeners.forEach((fn) => fn(key, value));
}

export function allSettings() {
  return { ...current };
}

export function replaceSettings(obj) {
  current = { ...DEFAULTS, ...obj };
  localStorage.setItem(KEY, JSON.stringify(current));
  listeners.forEach((fn) => fn('*', null));
}

export function onSettings(fn) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

window.addEventListener('storage', (e) => {
  if (e.key === KEY) {
    current = load();
    listeners.forEach((fn) => fn('*', null));
  }
});
