import { h, icon, clear, img, thumbFor, fmtDuration, download } from '../util.js';
import { api } from '../api.js';
import * as store from '../store.js';
import { navigate } from '../router.js';
import { errorState, emptyState, spinner, showMenu, toast, confirmDialog, promptDialog, videoMenu, infinite } from '../components.js';

export default async function playlist({ view, route, isStale, setTitle }) {
  const id = route.query.get('list');
  if (!id) {
    clear(view).append(emptyState({ icon: 'playlist', title: 'No playlist specified' }));
    return;
  }
  clear(view).append(spinner());
  const isLocal = id === 'WL' || id === 'LL' || id.startsWith('local-');
  if (isLocal) return renderLocal({ view, id, isStale, setTitle });

  let data;
  try {
    data = await api.playlist(id);
  } catch (e) {
    if (!isStale()) clear(view).append(errorState(e));
    return;
  }
  if (isStale()) return;
  const info = data.info;
  setTitle(info.title);
  let items = data.items.filter((v) => v.type === 'video');
  const list = h('div');
  const first = items[0];
  const saveBtn = h('button', { class: 'btn' });
  const renderSave = () => {
    clear(saveBtn).append(icon(store.isPlaylistSaved(id) ? 'check' : 'playlistAdd', 's'), store.isPlaylistSaved(id) ? 'Saved' : 'Save');
  };
  renderSave();
  saveBtn.onclick = () => {
    const saved = store.toggleSavedPlaylist({ id, title: info.title, thumbnail: info.thumbnail || (first ? thumbFor(first.id) : ''), count: info.count, channel: info.channel });
    toast(saved ? 'Playlist saved to your library' : 'Removed from library');
    renderSave();
  };
  const copyBtn = h('button', { class: 'btn icon-only', title: 'Copy to a local playlist (editable)', 'aria-label': 'Copy to local playlist', onclick: async () => {
    const pl = store.createPlaylist(info.title, info.description, items);
    toast(`Copied ${items.length} videos into “${pl.title}”`, { action: 'Open', onAction: () => navigate(`/playlist?list=${pl.id}`) });
  } }, icon('plus'));

  view.replaceChildren(h('div', { class: 'playlist-layout' },
    hero({
      title: info.title,
      thumb: info.thumbnail ? img(info.thumbnail) : first ? thumbFor(first.id, 'hqdefault') : '',
      lines: [info.channel?.name ? h('a', { href: info.channel.id ? `/channel/${info.channel.id}` : undefined, style: { fontWeight: 700 } }, info.channel.name) : null, [info.count, info.views, info.updated].filter(Boolean).join(' · ')],
      description: info.description,
      buttons: [
        first ? h('a', { class: 'btn primary', href: `/watch?v=${first.id}&list=${id}` }, icon('play', 's'), 'Play all') : null,
        first ? h('a', { class: 'btn', href: `/watch?v=${first.id}&list=${id}&shuffle=1` }, icon('shuffle', 's'), 'Shuffle') : null,
        saveBtn, copyBtn,
      ],
    }),
    list));
  const add = (arr, offset) => arr.forEach((v, i) => list.append(plItem(v, offset + i, `/watch?v=${v.id}&list=${id}`)));
  add(items, 0);
  let cont = data.cont;
  return infinite(list, async () => {
    if (!cont) return false;
    const more = await api.playlist(id, cont);
    const vids = more.items.filter((v) => v.type === 'video');
    add(vids, items.length);
    items = items.concat(vids);
    cont = more.cont;
    return !!cont;
  });
}

function hero({ title, thumb, lines, description, buttons, local }) {
  return h('aside', { class: 'playlist-hero' },
    h('div', { class: `bg${local && !thumb ? ' local' : ''}`, style: thumb ? { backgroundImage: `url("${thumb}")` } : undefined }),
    h('div', { class: 'cover' }, thumb ? h('img', { src: thumb, alt: '' }) : h('div', { style: { width: '100%', height: '100%', display: 'grid', placeItems: 'center' } }, icon('playlist', 'l'))),
    h('h1', title),
    h('div', { class: 'info' }, lines.filter(Boolean).map((l) => h('div', l))),
    h('div', { class: 'toolbar' }, buttons),
    description ? h('div', { class: 'desc' }, description) : null);
}

function plItem(v, i, href, { extraMenu = [], draggable = false } = {}) {
  const el = h('div', { class: 'pl-item', dataset: { vid: v.id, index: i }, draggable: draggable ? 'true' : undefined },
    draggable ? h('span', { class: 'drag', title: 'Drag to reorder' }, '⋮⋮') : h('span', { class: 'idx' }, i + 1),
    h('a', { class: 'thumb', href }, h('img', { src: v.thumbnail && String(v.thumbnail).startsWith('/') ? v.thumbnail : thumbFor(v.id, 'mqdefault'), alt: '', loading: 'lazy', class: 'loaded' }),
      v.duration || v.durationText ? h('span', { class: 'badge-time' }, v.duration ? fmtDuration(v.duration) : v.durationText) : null),
    h('div', { class: 'meta-text' },
      h('a', { href }, h('div', { class: 'title' }, v.title || h('span', { class: 'muted' }, `Video ${v.id}`))),
      h('div', { class: 'byline' }, v.channel?.id ? h('a', { href: `/channel/${v.channel.id}` }, v.channel.name) : v.channel?.name || '')),
    h('button', { class: 'icon-btn', 'aria-label': 'More', onclick: (e) => showMenu(e.currentTarget, videoMenu(v, extraMenu)) }, icon('more')));
  return el;
}

/** Watch later, Liked videos and local playlists (editable, reorderable). */
function renderLocal({ view, id, isStale, setTitle }) {
  const render = () => {
    if (isStale()) return;
    const lib = store.library();
    let pl;
    if (id === 'WL') pl = { title: 'Watch later', videos: lib.watchLater, kind: 'watchLater' };
    else if (id === 'LL') pl = { title: 'Liked videos', videos: lib.liked, kind: 'liked' };
    else {
      const p = store.getPlaylist(id);
      if (!p) {
        clear(view).append(emptyState({ icon: 'playlist', title: 'Playlist not found', text: 'It may have been deleted.' }));
        return;
      }
      pl = { ...p, kind: 'local' };
    }
    setTitle(pl.title);
    const videos = pl.videos;
    const first = videos[0];
    const remove = (v) => {
      if (pl.kind === 'local') store.togglePlaylistVideo(id, v);
      else store.removeFromList(pl.kind, v.id);
      toast('Removed');
    };
    const list = h('div');
    videos.forEach((v, i) => list.append(plItem(v, i, `/watch?v=${v.id}&list=${id}`, {
      draggable: pl.kind === 'local',
      extraMenu: [{ label: `Remove from ${pl.title}`, icon: 'trash', onClick: () => remove(v) }, 'sep'],
    })));
    if (pl.kind === 'local') enableDrag(list, id);
    hydrateTitles(pl, id);

    const buttons = [
      first ? h('a', { class: 'btn primary', href: `/watch?v=${first.id}&list=${id}` }, icon('play', 's'), 'Play all') : null,
      first ? h('a', { class: 'btn', href: `/watch?v=${first.id}&list=${id}&shuffle=1` }, icon('shuffle', 's'), 'Shuffle') : null,
      h('button', { class: 'btn icon-only', 'aria-label': 'More', onclick: (e) => showMenu(e.currentTarget, [
        pl.kind === 'local' ? { label: 'Rename', icon: 'edit', onClick: async () => { const t = await promptDialog('Rename playlist', { value: pl.title }); if (t) store.updatePlaylist(id, { title: t }); } } : null,
        pl.kind === 'local' ? { label: 'Edit description', icon: 'edit', onClick: async () => { const d = await promptDialog('Description', { value: pl.description || '', multiline: true }); if (d !== null) store.updatePlaylist(id, { description: d }); } } : null,
        { label: 'Export as text (video links)', icon: 'download', onClick: () => download(`${pl.title}.txt`, videos.map((v) => `https://www.youtube.com/watch?v=${v.id}`).join('\n'), 'text/plain') },
        pl.kind !== 'local' && videos.length ? { label: 'Copy to new playlist', icon: 'plus', onClick: () => { const n = store.createPlaylist(`${pl.title} (copy)`, '', videos); navigate(`/playlist?list=${n.id}`); } } : null,
        'sep',
        pl.kind === 'local'
          ? { label: 'Delete playlist', icon: 'trash', danger: true, onClick: async () => { if (await confirmDialog('Delete playlist?', `“${pl.title}” will be removed. This cannot be undone.`, { confirm: 'Delete' })) { store.deletePlaylist(id); navigate('/feed/library'); } } }
          : { label: `Clear ${pl.title}`, icon: 'trash', danger: true, onClick: async () => { if (await confirmDialog(`Clear ${pl.title}?`, 'All videos will be removed from this list.', { confirm: 'Clear' })) videos.forEach((v) => store.removeFromList(pl.kind, v.id)); } },
      ].filter(Boolean)) }, icon('more')),
    ];
    view.replaceChildren(h('div', { class: 'playlist-layout' },
      hero({
        title: pl.title,
        thumb: first ? (first.thumbnail && String(first.thumbnail).startsWith('/') ? first.thumbnail : thumbFor(first.id, 'hqdefault')) : '',
        lines: [h('span', { style: { display: 'inline-flex', gap: '6px', alignItems: 'center' } }, icon('shield', 's'), 'Private · stored on this device'), `${videos.length} videos${pl.updatedAt ? ` · updated ${new Date(pl.updatedAt).toLocaleDateString()}` : ''}`],
        description: pl.description,
        buttons,
        local: true,
      }),
      videos.length ? list : emptyState({ icon: 'playlist', title: 'No videos yet', text: 'Use “Save” on any video to add it here.' })));
  };
  render();
  return store.onStore((k) => ['playlists', 'watchLater', 'liked', '*'].includes(k) && render());
}

function enableDrag(list, id) {
  let from = null;
  list.addEventListener('dragstart', (e) => {
    const item = e.target.closest('.pl-item');
    if (!item) return;
    from = Number(item.dataset.index);
    item.classList.add('dragging');
    e.dataTransfer.effectAllowed = 'move';
  });
  list.addEventListener('dragover', (e) => {
    e.preventDefault();
    list.querySelectorAll('.drop-target').forEach((n) => n.classList.remove('drop-target'));
    e.target.closest('.pl-item')?.classList.add('drop-target');
  });
  list.addEventListener('drop', (e) => {
    e.preventDefault();
    const to = e.target.closest('.pl-item');
    if (to && from !== null) store.moveInPlaylist(id, from, Number(to.dataset.index));
    from = null;
  });
  list.addEventListener('dragend', () => list.querySelectorAll('.dragging, .drop-target').forEach((n) => n.classList.remove('dragging', 'drop-target')));
}

/** Imported playlists may contain bare video IDs: fetch titles lazily. */
const hydrating = new Set();
async function hydrateTitles(pl, id) {
  const missing = pl.videos.filter((v) => !v.title && !hydrating.has(v.id)).slice(0, 40);
  if (!missing.length) return;
  missing.forEach((v) => hydrating.add(v.id));
  let i = 0;
  const found = new Map();
  const worker = async () => {
    while (i < missing.length) {
      const v = missing[i++];
      try {
        const d = await api.video(v.id);
        found.set(v.id, { title: d.title, channel: { id: d.channel.id, name: d.channel.name }, duration: d.duration });
      } catch {
        found.set(v.id, { title: '[unavailable video]' });
      }
    }
  };
  await Promise.all([worker(), worker(), worker()]);
  const patch = (arr) => arr.map((v) => (found.has(v.id) ? { ...v, ...found.get(v.id) } : v));
  if (pl.kind === 'local') store.updatePlaylist(id, { videos: patch(store.getPlaylist(id)?.videos || []) });
  else store.patchListVideos(pl.kind, found);
}
