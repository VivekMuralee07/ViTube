import { h, icon, clear, avatar, download } from '../util.js';
import { api } from '../api.js';
import * as store from '../store.js';
import { allSettings, replaceSettings } from '../settings.js';
import { parseImport, mergeResults } from '../importer.js';
import { toast, confirmDialog } from '../components.js';
import { invalidateFeed } from '../feed.js';
import { navigate } from '../router.js';

// ───────── exporters ─────────
const esc = (s) => String(s || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
export function toOPML(subs) {
  return `<?xml version="1.0" encoding="UTF-8"?>\n<opml version="1.1">\n<head><title>ViTube subscriptions</title></head>\n<body>\n<outline text="YouTube Subscriptions" title="YouTube Subscriptions">\n${subs.map((s) => `<outline text="${esc(s.name)}" title="${esc(s.name)}" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=${s.id}"/>`).join('\n')}\n</outline>\n</body>\n</opml>\n`;
}
export function toNewPipe(subs) {
  return JSON.stringify({ app_version: '0.27.0', app_version_int: 999, subscriptions: subs.map((s) => ({ service_id: 0, url: `https://www.youtube.com/channel/${s.id}`, name: s.name || '' })) }, null, 2);
}
export function toTakeoutCSV(subs) {
  const q = (s) => `"${String(s || '').replace(/"/g, '""')}"`;
  return `Channel Id,Channel Url,Channel Title\n${subs.map((s) => `${s.id},${q(`http://www.youtube.com/channel/${s.id}`)},${q(s.name)}`).join('\n')}\n`;
}

const SOURCES = [
  ['YouTube', 'Google Takeout: upload subscriptions.csv, watch-history.json, playlist CSVs — or the whole .zip.', 'upload'],
  ['NewPipe', 'Subscriptions → ⋮ → Export to → JSON file.', 'file'],
  ['FreeTube', 'Settings → Data → Export subscriptions (or upload the profiles .db).', 'file'],
  ['Invidious', 'Settings → Import/Export → Export data as JSON or subscriptions as OPML.', 'file'],
  ['Piped / LibreTube', 'Export your subscriptions as JSON and upload it here.', 'file'],
  ['OPML / RSS', 'Any OPML file containing YouTube channel feeds.', 'file'],
];

export default function importPage({ view, setTitle }) {
  setTitle('Import & export');
  clear(view);
  const work = h('div');
  const fileInput = h('input', { type: 'file', multiple: true, accept: '.csv,.json,.zip,.opml,.xml,.db,.txt,.html', hidden: true, onchange: (e) => handleFiles([...e.target.files]) });
  const drop = h('div', { class: 'dropzone', tabindex: '0', role: 'button', 'aria-label': 'Choose files to import', onclick: () => fileInput.click(), onkeydown: (e) => (e.key === 'Enter' || e.key === ' ') && fileInput.click() },
    icon('upload'),
    h('strong', { style: { fontSize: '17px' } }, 'Drop files here or click to choose'),
    h('span', { class: 'muted' }, 'Takeout .zip / .csv / .json, NewPipe, FreeTube, Invidious, Piped, OPML or a ViTube backup'),
    fileInput);
  drop.addEventListener('dragover', (e) => { e.preventDefault(); drop.classList.add('over'); });
  drop.addEventListener('dragleave', () => drop.classList.remove('over'));
  drop.addEventListener('drop', (e) => {
    e.preventDefault();
    drop.classList.remove('over');
    handleFiles([...e.dataTransfer.files]);
  });

  const paste = h('textarea', { class: 'input', rows: 4, placeholder: 'Or paste channel links, @handles or channel IDs — one per line\nhttps://www.youtube.com/@veritasium\n@mkbhd\nUCsXVk37bltHxD1rDPwtNM8Q' });

  async function handleFiles(files) {
    if (!files.length) return;
    clear(work).append(h('div', { class: 'loader' }, h('div', { class: 'spinner' })));
    try {
      const parts = [];
      for (const f of files) {
        const buf = await f.arrayBuffer();
        parts.push(await parseImport(f.name, buf));
      }
      const result = parts.length === 1 ? parts[0] : mergeResults(parts, `${parts.length} files`);
      review(result);
    } catch (e) {
      clear(work).append(h('div', { class: 'error-box' }, `Could not read the file: ${e.message}`));
    }
  }

  function review(r) {
    clear(work);
    const total = r.subscriptions.length + r.unresolved.length;
    if (!total && !r.history.length && !r.playlists.length && !r.watchLater.length && !r.liked.length && !r.library) {
      work.append(h('div', { class: 'error-box' }, 'Nothing importable was found in that file. Make sure you exported subscriptions, history or playlists.'));
      return;
    }
    const have = new Set(store.library().subscriptions.map((s) => s.id));
    const selected = new Set(r.subscriptions.filter((s) => !have.has(s.id)).map((s) => s.id));
    const opts = { history: true, playlists: true, lists: true, settings: true };
    const checkbox = (key, label) => h('label', { class: 'check-row' }, h('input', { type: 'checkbox', checked: opts[key], onchange: (e) => (opts[key] = e.target.checked) }), label);
    const filter = h('input', { class: 'input', type: 'search', placeholder: 'Filter', style: { flex: 1 } });
    const listBox = h('div', { class: 'preview-list' });
    const countEl = h('span', { class: 'muted' });
    const renderList = () => {
      const q = filter.value.toLowerCase();
      clear(listBox).append(...r.subscriptions.filter((s) => !q || (s.name || '').toLowerCase().includes(q)).map((s) => h('label', {},
        h('input', { type: 'checkbox', checked: selected.has(s.id), disabled: have.has(s.id), onchange: (e) => { if (e.target.checked) selected.add(s.id); else selected.delete(s.id); countEl.textContent = `${selected.size} selected`; } }),
        avatar(s.avatar, s.name || '?', 32),
        h('span', { style: { flex: 1 } }, s.name || s.id),
        have.has(s.id) ? h('span', { class: 'muted', style: { fontSize: '12px' } }, 'already subscribed') : null)));
      countEl.textContent = `${selected.size} selected`;
    };
    filter.addEventListener('input', renderList);
    const status = h('div', { class: 'muted' });
    const importBtn = h('button', { class: 'btn gradient' }, icon('check', 's'), 'Import');

    work.append(h('div', { class: 'panel', style: { padding: '20px', display: 'flex', flexDirection: 'column', gap: '14px' } },
      h('h2', { style: { fontSize: '19px' } }, `Found in ${r.kind}`),
      h('div', { class: 'lib-stats' },
        stat(r.subscriptions.length, 'channels'),
        r.unresolved.length ? stat(r.unresolved.length, 'handles to look up') : null,
        r.history.length ? stat(r.history.length, 'history entries') : null,
        r.playlists.length ? stat(r.playlists.length, 'playlists') : null,
        r.watchLater.length ? stat(r.watchLater.length, 'watch later') : null,
        r.liked.length ? stat(r.liked.length, 'liked videos') : null),
      r.library ? h('div', { class: 'muted' }, 'This is a ViTube backup. Everything will be merged into your current library.') : null,
      r.subscriptions.length ? [
        h('div', { class: 'toolbar' }, filter,
          h('button', { class: 'btn small ghost', onclick: () => { r.subscriptions.forEach((s) => !have.has(s.id) && selected.add(s.id)); renderList(); } }, 'All'),
          h('button', { class: 'btn small ghost', onclick: () => { selected.clear(); renderList(); } }, 'None'), countEl),
        listBox] : null,
      r.history.length ? checkbox('history', `Import ${r.history.length} watch history entries`) : null,
      r.playlists.length ? checkbox('playlists', `Import ${r.playlists.length} playlists as private local playlists`) : null,
      r.watchLater.length || r.liked.length ? checkbox('lists', 'Import Watch later and Liked videos') : null,
      r.library?.settings ? checkbox('settings', 'Restore settings') : null,
      h('div', { class: 'toolbar' }, importBtn, h('button', { class: 'btn ghost', onclick: () => clear(work) }, 'Cancel'), status)));
    renderList();

    importBtn.addEventListener('click', async () => {
      importBtn.disabled = true;
      const subs = r.subscriptions.filter((s) => selected.has(s.id));
      // resolve @handles / custom URLs through the server
      let failed = 0;
      for (let i = 0; i < r.unresolved.length; i++) {
        status.textContent = `Looking up channels… ${i + 1}/${r.unresolved.length}`;
        try {
          const res = await api.resolve(r.unresolved[i], 'channel');
          if (res?.id) subs.push({ id: res.id, name: '' });
        } catch {
          failed++;
        }
      }
      if (r.library) {
        const { settings: s, ...lib } = r.library;
        store.replaceLibrary(lib, { merge: true });
        if (opts.settings && s) replaceSettings({ ...allSettings(), ...s });
      }
      const added = store.addSubscriptions(subs);
      let extra = [];
      if (opts.history && r.history.length) extra.push(`${store.addHistoryBulk(r.history)} history entries`);
      if (opts.playlists) {
        for (const p of r.playlists) store.createPlaylist(p.title, p.description || '', p.videos || p.videoIds.map((id) => ({ id })));
        if (r.playlists.length) extra.push(`${r.playlists.length} playlists`);
      }
      if (opts.lists) {
        const lib = store.library();
        r.watchLater.forEach((id) => !store.inWatchLater(id) && store.toggleWatchLater({ id }));
        r.liked.forEach((id) => !store.isLiked(id) && store.toggleLike({ id }));
        if (r.watchLater.length + r.liked.length) extra.push(`${lib.watchLater.length} watch later, ${lib.liked.length} liked`);
      }
      invalidateFeed();
      clear(work).append(h('div', { class: 'panel', style: { padding: '24px', textAlign: 'center' } },
        h('div', { class: 'empty', style: { padding: '10px' } },
          h('div', { class: 'art' }, icon('check')),
          h('h2', `Imported ${added} new subscription${added === 1 ? '' : 's'}`),
          h('p', [extra.join(' · '), failed ? `${failed} handles could not be found.` : ''].filter(Boolean).join(' — ') || 'Channel names and avatars will fill in automatically.'),
          h('div', { class: 'actions' }, h('a', { class: 'btn gradient', href: '/feed/subscriptions' }, 'Open my feed'), h('a', { class: 'btn', href: '/feed/channels' }, 'Manage subscriptions')))));
      toast('Import complete');
    });
  }

  view.append(
    h('div', { class: 'page-head' }, h('div', h('h1', icon('upload', 'l'), 'Import & export'), h('div', { class: 'sub' }, 'Bring your YouTube subscriptions, history and playlists. Files are read in your browser.'))),
    h('div', { class: 'settings-layout', style: { gridTemplateColumns: 'minmax(0, 1fr)' } }, h('div', { style: { maxWidth: '980px', display: 'flex', flexDirection: 'column', gap: '18px' } },
      h('section', { class: 'hero', style: { marginBottom: 0, padding: '28px' } },
        h('h2', { style: { fontSize: '22px', marginBottom: '10px' } }, 'Import your YouTube subscriptions in 3 steps'),
        h('ol', { class: 'steps' },
          h('li', 'Open ', h('a', { class: 'link', href: 'https://takeout.google.com/takeout/custom/youtube', target: '_blank', rel: 'noopener noreferrer' }, 'Google Takeout for YouTube'), ' and sign in.'),
          h('li', 'Under “All YouTube data included”, keep ', h('b', 'subscriptions'), ' (and optionally ', h('b', 'history'), ' and ', h('b', 'playlists'), '). Export once, download the .zip.'),
          h('li', 'Drop the .zip (or just ', h('code', 'subscriptions.csv'), ') below. That’s it — nothing is uploaded to Google or anyone else.'))),
      drop,
      paste,
      h('div', { class: 'toolbar' }, h('button', { class: 'btn primary', onclick: async () => {
        if (!paste.value.trim()) return;
        review(await parseImport('paste.txt', paste.value));
      } }, 'Import pasted channels')),
      work,
      h('h2', { class: 'section-title' }, 'Supported sources'),
      h('div', { class: 'import-grid' }, SOURCES.map(([name, text, ic]) => h('div', { class: 'import-card' }, h('h3', icon(ic, 's'), name), h('p', text)))),
      h('h2', { class: 'section-title' }, icon('download'), 'Export & backup'),
      h('p', { class: 'muted', style: { margin: 0 } }, 'Take your data anywhere. A ViTube backup contains subscriptions, history, playlists, watch later, likes and settings.'),
      h('div', { class: 'toolbar' },
        h('button', { class: 'btn gradient', onclick: () => download(`vitube-backup-${new Date().toISOString().slice(0, 10)}.json`, JSON.stringify({ ...store.exportLibrary(), settings: allSettings() }, null, 2)) }, icon('download', 's'), 'Full ViTube backup'),
        h('button', { class: 'btn', onclick: () => download('vitube-subscriptions.opml', toOPML(store.library().subscriptions), 'text/x-opml') }, 'Subscriptions (OPML)'),
        h('button', { class: 'btn', onclick: () => download('vitube-newpipe-subscriptions.json', toNewPipe(store.library().subscriptions)) }, 'NewPipe / FreeTube (JSON)'),
        h('button', { class: 'btn', onclick: () => download('subscriptions.csv', toTakeoutCSV(store.library().subscriptions), 'text/csv') }, 'YouTube (CSV)')),
      h('h2', { class: 'section-title', style: { color: '#e5484d' } }, icon('warning'), 'Danger zone'),
      h('div', { class: 'toolbar' }, h('button', { class: 'btn outline danger', onclick: async () => {
        if (await confirmDialog('Erase all ViTube data on this device?', 'Subscriptions, history, playlists and resume positions will be deleted. Export a backup first if you want to keep them.', { confirm: 'Erase everything' })) {
          store.resetLibrary();
          invalidateFeed();
          toast('All data erased');
          navigate('/');
        }
      } }, icon('trash', 's'), 'Erase all local data')))));
}

function stat(value, label) {
  return h('div', h('b', String(value)), h('span', label));
}
