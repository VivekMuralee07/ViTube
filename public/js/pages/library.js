import { h, icon, clear } from '../util.js';
import * as store from '../store.js';
import { shelf, videoCard, playlistCard, emptyState, promptDialog, toast } from '../components.js';
import { navigate } from '../router.js';

export default function library({ view, setTitle, isStale }) {
  setTitle('Library');
  const render = () => {
    if (isStale()) return;
    const lib = store.library();
    const watchedSeconds = Object.values(lib.progress).reduce((a, p) => a + (p.t || 0), 0);
    clear(view).append(
      h('div', { class: 'page-head' }, h('h1', icon('library', 'l'), 'Library'),
        h('button', { class: 'btn gradient', onclick: async () => {
          const title = await promptDialog('New playlist', { placeholder: 'Playlist name', confirm: 'Create' });
          if (title) {
            const pl = store.createPlaylist(title);
            toast('Playlist created');
            navigate(`/playlist?list=${pl.id}`);
          }
        } }, icon('plus', 's'), 'New playlist')),
      h('div', { class: 'lib-head' },
        h('div', { class: 'lib-stats' },
          stat(lib.subscriptions.length, 'Subscriptions', '/feed/channels'),
          stat(lib.history.length, 'Videos watched', '/feed/history'),
          stat(`${Math.round(watchedSeconds / 3600)} h`, 'Watch time'),
          stat(lib.playlists.length + lib.savedPlaylists.length, 'Playlists'),
          stat(lib.liked.length, 'Liked', '/playlist?list=LL'),
          stat(lib.watchLater.length, 'Watch later', '/playlist?list=WL')),
        h('div', { class: 'spacer' }),
        h('div', { class: 'muted', style: { display: 'flex', gap: '8px', alignItems: 'center', maxWidth: '340px' } }, icon('shieldCheck'), 'Everything here is stored privately on this device.')));

    const section = (title, ic, href, items) => {
      if (!items.length) return null;
      return shelf(title, items.slice(0, 16).map((v) => videoCard(v)), { icon: ic, more: href });
    };
    view.append(
      section('History', 'history', '/feed/history', lib.history) || null,
      section('Watch later', 'clock', '/playlist?list=WL', lib.watchLater) || null,
      section('Liked videos', 'like', '/playlist?list=LL', lib.liked) || null);

    const playlists = [
      ...lib.playlists.map((p) => ({ id: p.id, title: p.title, videos: p.videos, thumbnail: p.videos[0]?.thumbnail })),
      ...lib.savedPlaylists,
    ];
    view.append(h('h2', { class: 'section-title' }, icon('playlist'), 'Playlists'));
    view.append(playlists.length ? h('div', { class: 'grid' }, playlists.map((p) => playlistCard(p))) : emptyState({ icon: 'playlist', title: 'No playlists yet', text: 'Create one, save a playlist from YouTube, or import playlists from Google Takeout.' }));
    if (!lib.history.length && !lib.watchLater.length && !lib.liked.length && !playlists.length) {
      view.append(emptyState({
        icon: 'library', title: 'Your library is empty',
        text: 'Import your data from YouTube (Takeout) — subscriptions, watch history and playlists — or start watching.',
        actions: [h('a', { class: 'btn gradient', href: '/import' }, icon('upload', 's'), 'Import from YouTube')],
      }));
    }
  };
  render();
  return store.onStore((k) => k !== 'progress' && k !== 'subscriptions-meta' && render());
}

function stat(value, label, href) {
  return h(href ? 'a' : 'div', { href }, h('b', String(value)), h('span', label));
}
