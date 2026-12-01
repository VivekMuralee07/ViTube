import { h, icon, clear, avatar, debounce, download } from '../util.js';
import * as store from '../store.js';
import { emptyState, confirmDialog, toast, showMenu } from '../components.js';
import { toOPML, toNewPipe, toTakeoutCSV } from './import.js';

export default function channels({ view, setTitle, isStale }) {
  setTitle('Subscriptions');
  let query = '';
  let sort = 'name';
  const list = h('div');
  const input = h('input', { class: 'input', type: 'search', placeholder: 'Filter channels', style: { flex: '1 1 240px' }, 'aria-label': 'Filter channels' });
  input.addEventListener('input', debounce(() => {
    query = input.value.trim().toLowerCase();
    renderList();
  }, 100));
  const sortSel = h('select', { class: 'input', 'aria-label': 'Sort', onchange: (e) => { sort = e.target.value; renderList(); } },
    h('option', { value: 'name' }, 'A → Z'), h('option', { value: 'recent' }, 'Recently added'), h('option', { value: 'oldest' }, 'Oldest first'));

  const renderList = () => {
    if (isStale()) return;
    const subs = [...store.library().subscriptions];
    if (sort === 'name') subs.sort((a, b) => (a.name || a.id).localeCompare(b.name || b.id));
    if (sort === 'recent') subs.sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0));
    if (sort === 'oldest') subs.sort((a, b) => (a.addedAt || 0) - (b.addedAt || 0));
    const filtered = query ? subs.filter((s) => (s.name || '').toLowerCase().includes(query) || (s.handle || '').toLowerCase().includes(query)) : subs;
    clear(list);
    if (!subs.length) {
      list.append(emptyState({ icon: 'subs', title: 'No subscriptions', actions: [h('a', { class: 'btn gradient', href: '/import' }, icon('upload', 's'), 'Import subscriptions')] }));
      return;
    }
    for (const s of filtered) {
      list.append(h('div', { class: 'sub-row' },
        h('a', { href: `/channel/${s.id}` }, avatar(s.avatar, s.name || '?', 52)),
        h('div', { class: 'info' },
          h('a', { class: 'name', href: `/channel/${s.id}` }, s.name || h('span', { class: 'muted' }, 'Loading name…')),
          h('div', { class: 'muted' }, [s.handle, s.addedAt ? `added ${new Date(s.addedAt).toLocaleDateString()}` : ''].filter(Boolean).join(' · '))),
        h('button', { class: 'btn small subscribed', onclick: async () => {
          if (await confirmDialog(`Unsubscribe from ${s.name || 'this channel'}?`, '', { confirm: 'Unsubscribe' })) {
            store.unsubscribe(s.id);
            toast('Unsubscribed', { action: 'Undo', onAction: () => store.subscribe(s) });
          }
        } }, icon('check', 's'), 'Subscribed')));
    }
  };

  clear(view).append(
    h('div', { class: 'page-head' },
      h('div', h('h1', icon('users', 'l'), 'Manage subscriptions'), h('div', { class: 'sub' }, `${store.library().subscriptions.length} channels`)),
      h('div', { class: 'toolbar' },
        h('a', { class: 'btn gradient', href: '/import' }, icon('upload', 's'), 'Import'),
        h('button', { class: 'btn', onclick: (e) => showMenu(e.currentTarget, [
          { label: 'Export as OPML', icon: 'download', onClick: () => download('vitube-subscriptions.opml', toOPML(store.library().subscriptions), 'text/x-opml') },
          { label: 'Export as NewPipe JSON', icon: 'download', onClick: () => download('vitube-newpipe-subscriptions.json', toNewPipe(store.library().subscriptions)) },
          { label: 'Export as YouTube CSV', icon: 'download', onClick: () => download('subscriptions.csv', toTakeoutCSV(store.library().subscriptions), 'text/csv') },
        ]) }, icon('download', 's'), 'Export'))),
    h('div', { class: 'toolbar', style: { marginBottom: '14px' } }, input, sortSel),
    list);
  renderList();
  return store.onStore((k) => ['subscriptions', 'subscriptions-meta', '*'].includes(k) && renderList());
}
