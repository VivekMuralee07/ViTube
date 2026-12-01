// Appearance: System / Light / Dark themes, accent colour, density.
import { settings, onSettings } from './settings.js';

const media = matchMedia('(prefers-color-scheme: dark)');

export const ACCENTS = {
  violet: 'hsl(258 90% 62%)',
  crimson: 'hsl(352 85% 58%)',
  blue: 'hsl(214 92% 56%)',
  emerald: 'hsl(156 70% 42%)',
  amber: 'hsl(36 95% 52%)',
  pink: 'hsl(326 85% 60%)',
  teal: 'hsl(184 75% 42%)',
};

export function resolvedTheme() {
  const t = settings.theme;
  if (t === 'light' || t === 'dark') return t;
  return media.matches ? 'dark' : 'light';
}

export function applyTheme() {
  const root = document.documentElement;
  const theme = resolvedTheme();
  root.dataset.theme = theme;
  root.dataset.accent = settings.accent;
  root.dataset.density = settings.density;
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = theme === 'dark' ? '#0f0f12' : '#f7f7fa';
}

export function initTheme() {
  applyTheme();
  media.addEventListener('change', () => settings.theme === 'system' && applyTheme());
  onSettings((k) => {
    if (k === '*' || k === 'theme' || k === 'accent' || k === 'density') applyTheme();
  });
}

/** Cycle System → Light → Dark (used by the top-bar quick toggle). */
export function cycleTheme() {
  const order = ['system', 'light', 'dark'];
  settings.theme = order[(order.indexOf(settings.theme) + 1) % order.length];
  return settings.theme;
}
