import { h, icon, clear, dayLabel, debounce } from '../util.js';
import * as store from '../store.js';
import { settings } from '../settings.js';
import { videoCard, emptyState, confirmDialog, toast } from '../components.js';

export default function historyPage({ view, setTitle, isStale }) {
  setTitle('History');
  let query = '';
  let shown = 60;
  const list = h('div');
  const search = h('input', { class: 'input', type: 'search', placeholder: 'Search watch history', 'aria-label': 'Search watch history' });
  search.addEventListener('input', debounce(() => {
    query = search.value.trim().toLowerCase();
    shown = 60;
    renderList();
  }, 150));

  const pauseToggle = h('label', { class: 'check-row' }, h('span', { class: 'switch' }, h('input', {
    type: 'checkbox', checked: settings.pauseHistory,
    onchange: (e) => {
      settings.pauseHistory = e.target.checked;
      toast(e.target.checked ? 'Watch history paused' : 'Watch history resumed');
    },
  }), h('span')), 'Pause watch history');

  const renderList = () => {
    if (isStale()) return;
    const lib = store.library();
    let items = lib.history;
    if (query) items = items.filter((v) => (v.title || '').toLowerCase().includes(query) || (v.channel?.name || '').toLowerCase().includes(query));
    clear(list);
    if (!items.length) {
      list.append(emptyState({ icon: 'history', title: query ? 'No matches' : 'No watch history', text: query ? 'Try another search.' : 'Videos you watch will be listed here. History never leaves your device (unless you enable server sync).' }));
      return;
    }
    let lastDay = '';
    let grid;
    for (const v of items.slice(0, shown)) {
      const day = dayLabel(v.watchedAt);
      if (day !== lastDay) {
        lastDay = day;
        list.append(h('h2', { class: 'day-head' }, day));
        grid = h('div', { class: 'grid list' });
        list.append(grid);
      }
      grid.append(videoCard(v, {
        variant: 'row',
        extraMenu: [{ label: 'Remove from history', icon: 'trash', onClick: () => { store.removeHistory(v.id); toast('Removed from history'); } }, 'sep'],
      }));
    }
    if (items.length > shown) {
      list.append(h('div', { style: { textAlign: 'center', margin: '20px' } }, h('button', { class: 'btn', onclick: () => { shown += 120; renderList(); } }, `Show more (${items.length - shown} remaining)`)));
    }
  };

  clear(view).append(
    h('div', { class: 'page-head' }, h('h1', icon('history', 'l'), 'Watch history')),
    h('div', { class: 'history-layout' }, list,
      h('aside', { class: 'history-side' },
        search,
        pauseToggle,
        h('button', { class: 'btn ghost danger', style: { justifyContent: 'flex-start' }, onclick: async () => {
          if (await confirmDialog('Clear all watch history?', 'This also clears resume positions. It cannot be undone.', { confirm: 'Clear history' })) {
            store.clearHistory();
            toast('Watch history cleared');
          }
        } }, icon('trash', 's'), 'Clear all watch history'),
        h('a', { class: 'btn ghost', style: { justifyContent: 'flex-start' }, href: '/import' }, icon('upload', 's'), 'Import YouTube history'))));
  renderList();
  return store.onStore((k) => (k === 'history' || k === '*') && renderList());
}
