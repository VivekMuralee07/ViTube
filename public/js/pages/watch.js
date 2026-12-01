import { h, icon, clear, avatar, img, fmtDuration, fmtCount, parseTime, onVisible, thumbFor, shuffle as shuffleArr, timeAgo } from '../util.js';
import { api } from '../api.js';
import * as store from '../store.js';
import { settings } from '../settings.js';
import { vtPlayer } from '../player.js';
import { navigate } from '../router.js';
import { hideMiniPlayer } from '../app.js';
import {
  videoCard, subscribeButton, richText, showMenu, toast, shareDialog, downloadDialog, saveToPlaylistDialog,
  errorState, filterItems, spinner, infinite, emptyState,
} from '../components.js';

export default async function watch({ view, route, isStale, setTitle }) {
  const id = route.query.get('v');
  if (!id || !/^[\w-]{11}$/.test(id)) {
    clear(view).append(emptyState({ icon: 'warning', title: 'Invalid video link' }));
    return;
  }
  const listId = route.query.get('list');
  const start = parseTime(route.query.get('t') || route.query.get('start'));
  const disposers = [];
  let theater = settings.theater;

  // ── skeleton layout (player first so playback starts ASAP) ──
  const slot = h('div', { class: 'player-slot' });
  const ambient = h('canvas', { class: 'ambient', width: 32, height: 18, hidden: !settings.ambient });
  const playerWrap = h('div', { class: 'player-slot-wrap' }, ambient, slot);
  const primary = h('div', { class: 'primary' }, spinner());
  const secondary = h('div', { class: 'secondary' });
  const layout = h('div', { class: `watch${theater ? ' theater' : ''}` }, playerWrap, primary, secondary);
  clear(view).append(layout);

  hideMiniPlayer(false);
  vtPlayer.mount(slot);
  const resumeSame = vtPlayer.current?.id === id;

  vtPlayer.onTheater = () => {
    theater = !theater;
    settings.theater = theater;
    layout.classList.toggle('theater', theater);
    requestAnimationFrame(() => vtPlayer.renderSeekOverlay());
  };

  // ── data ──
  let video;
  try {
    if (!resumeSame) vtPlayer.load({ id, thumbnail: thumbFor(id, 'hqdefault'), title: '' }, { start }).catch(() => {});
    video = await api.video(id);
  } catch (e) {
    if (!isStale()) clear(primary).append(errorState(e, () => navigate(location.pathname + location.search, { replace: true })));
    return () => disposers.forEach((d) => d());
  }
  if (isStale()) return;
  setTitle(video.title);
  const meta = { id, title: video.title, channel: video.channel, thumbnail: video.thumbnail, duration: video.duration, chapters: video.chapters, heatmap: video.heatmap, list: listId };
  if (resumeSame) {
    Object.assign(vtPlayer.current, meta);
    if (start) vtPlayer.seek(start);
  } else if (vtPlayer.current?.id === id) {
    // metadata arrived after the stream started loading
    Object.assign(vtPlayer.current, meta);
    vtPlayer.chapters = video.chapters || [];
    vtPlayer.heatmap = video.heatmap || [];
    vtPlayer.renderSeekOverlay();
    vtPlayer.setupMediaSession();
    vtPlayer.addChapters().catch(() => {});
  } else {
    vtPlayer.load(meta, { start });
  }

  // history entry once playback actually starts
  let recorded = false;
  const record = () => {
    if (recorded) return;
    recorded = true;
    store.addHistory({ id, title: video.title, channel: video.channel, duration: video.duration, thumbnail: video.thumbnail });
  };
  if (resumeSame || vtPlayer.playing) record();

  // ── queue / playlist ──
  const queue = await buildQueue(listId, video, route);
  if (isStale()) return;

  const nextVideo = () => {
    if (queue) {
      const idx = queue.items.findIndex((v) => v.id === id);
      const next = queue.items[idx + 1] || (queue.loop ? queue.items[0] : null);
      if (next) return { ...next, href: `/watch?v=${next.id}&list=${queue.id}${route.query.get('shuffle') ? '&shuffle=1' : ''}` };
    }
    const recent = new Set(store.library().history.slice(0, 50).map((v) => v.id));
    const candidates = filterItems(video.related.filter((v) => v.type === 'video' && !v.short && !v.live));
    const next = candidates.find((v) => !recent.has(v.id)) || candidates[0];
    return next ? { ...next, href: `/watch?v=${next.id}` } : null;
  };
  const prevVideo = () => {
    if (queue) {
      const idx = queue.items.findIndex((v) => v.id === id);
      if (idx > 0) return { href: `/watch?v=${queue.items[idx - 1].id}&list=${queue.id}` };
    }
    return history.length > 1 ? { back: true } : null;
  };
  vtPlayer.onNext = () => {
    const n = nextVideo();
    if (n) navigate(n.href);
  };
  vtPlayer.onPrev = () => {
    if (vtPlayer.time > 5) return vtPlayer.seek(0);
    const p = prevVideo();
    if (p?.back) history.back();
    else if (p) navigate(p.href);
  };
  vtPlayer.setupMediaSession();

  disposers.push(vtPlayer.on((type) => {
    if (type === 'playing') record();
    if (type === 'ended' && !vtPlayer.video.loop) {
      const n = nextVideo();
      if (n && settings.autoplay) {
        vtPlayer.showEndscreen(n, { delay: queue ? 3 : settings.autoplayDelay, onPlay: () => navigate(n.href) });
      }
    }
  }));

  // ── ambient mode ──
  if (settings.ambient) disposers.push(startAmbient(ambient));

  // ── primary column ──
  clear(primary).append(
    h('h1', { class: 'watch-title' }, video.title),
    ownerRow(video),
    descriptionBox(video),
    video.status !== 'OK' && video.reason ? h('div', { class: 'error-box', style: { marginTop: '12px' } }, video.reason) : null);
  if (settings.showComments) {
    const comments = h('section', { class: 'comments' }, h('div', { class: 'muted' }, 'Comments load when you scroll here…'));
    primary.append(comments);
    let loaded = false;
    disposers.push(onVisible(comments, () => {
      if (!loaded) {
        loaded = true;
        renderComments(comments, id);
      }
    }, '300px'));
  }

  // ── secondary column ──
  if (queue) secondary.append(queuePanel(queue, id, route));
  if (settings.showRelated && !settings.calmMode) {
    const autoplay = h('label', { class: 'autoplay-toggle' }, 'Autoplay', h('span', { class: 'switch' },
      h('input', { type: 'checkbox', checked: settings.autoplay, onchange: (e) => (settings.autoplay = e.target.checked) }), h('span')));
    const list = h('div', { style: { display: 'flex', flexDirection: 'column', gap: '10px' } });
    for (const it of filterItems(video.related)) {
      if (it.type === 'video') list.append(videoCard(it, { variant: 'compact' }));
      else if (it.type === 'playlist') list.append(videoCard({ ...it, id: it.firstVideoId || it.id, durationText: it.count, views: 'Playlist', channel: it.channel }, { variant: 'compact', href: `/playlist?list=${it.id}` }));
    }
    secondary.append(h('div', { class: 'related-head' }, h('strong', 'Up next'), autoplay), list);
    let cont = video.relatedCont;
    if (cont) {
      disposers.push(infinite(list, async () => {
        if (!cont) return false;
        const more = await api.related(cont);
        filterItems(more.items).filter((v) => v.type === 'video').forEach((v) => list.append(videoCard(v, { variant: 'compact' })));
        cont = more.cont;
        return !!cont;
      }));
    }
  } else if (!queue) {
    secondary.append(h('div', { class: 'panel', style: { padding: '18px' } }, h('div', { class: 'muted' }, icon('calm'), ' Calm mode is on — recommendations are hidden.')));
  }

  // chapter highlight
  disposers.push(vtPlayer.on((type) => {
    if (type !== 'time') return;
    const cur = vtPlayer.currentChapter();
    primary.querySelectorAll('.chapter').forEach((el) => el.classList.toggle('active', cur && Number(el.dataset.start) === cur.start));
  }));

  return () => {
    disposers.forEach((d) => d());
    vtPlayer.onTheater = null;
  };
}

// ───────── owner + actions ─────────
function ownerRow(video) {
  const ch = video.channel;
  const likeBtn = h('button', { class: 'btn', 'aria-pressed': String(store.isLiked(video.id)) });
  const renderLike = () => {
    const liked = store.isLiked(video.id);
    clear(likeBtn).append(icon('like', 's'), video.likes ? fmtCount(video.likes + (liked ? 1 : 0)) : 'Like');
    likeBtn.style.color = liked ? 'var(--accent)' : '';
    likeBtn.setAttribute('aria-pressed', String(liked));
  };
  renderLike();
  likeBtn.addEventListener('click', () => {
    const liked = store.toggleLike({ id: video.id, title: video.title, channel: ch, duration: video.duration });
    renderLike();
    toast(liked ? 'Added to Liked videos' : 'Removed from Liked videos');
  });
  const dislike = h('button', { class: 'btn', title: 'Estimated dislikes (Return YouTube Dislike)', disabled: !settings.dislikes }, icon('dislike', 's'), settings.dislikes ? '…' : '');
  const ratio = h('div', { class: 'like-ratio', hidden: true }, h('span'));
  if (settings.dislikes) {
    api.dislikes(video.id).then((d) => {
      clear(dislike).append(icon('dislike', 's'), fmtCount(d.dislikes));
      const total = (video.likes || d.likes) + d.dislikes;
      if (total) {
        ratio.hidden = false;
        ratio.firstChild.style.width = `${((video.likes || d.likes) / total) * 100}%`;
      }
    }).catch(() => clear(dislike).append(icon('dislike', 's')));
  }

  const loopState = () => vtPlayer.video.loop;
  const more = h('button', { class: 'btn icon-only', 'aria-label': 'More actions', onclick: (e) => showMenu(e.currentTarget, [
    { label: loopState() ? 'Loop: on' : 'Loop: off', icon: 'repeat', onClick: () => { vtPlayer.video.loop = !loopState(); toast(vtPlayer.video.loop ? 'Loop on' : 'Loop off'); } },
    { label: 'Sleep timer', icon: 'moonTimer', onClick: () => sleepTimerMenu(e.target) },
    { label: settings.audioOnly ? 'Audio-only mode: on' : 'Audio-only mode: off', icon: 'headphones', onClick: () => { settings.audioOnly = !settings.audioOnly; toast(`Audio-only ${settings.audioOnly ? 'on' : 'off'} — reloading`); vtPlayer.load(vtPlayer.current, { start: vtPlayer.time }); } },
    { label: 'Copy link at current time', icon: 'link', onClick: async () => { await navigator.clipboard?.writeText(`${location.origin}/watch?v=${video.id}&t=${Math.floor(vtPlayer.time)}s`).catch(() => {}); toast('Link copied'); } },
    { label: 'Picture-in-picture', icon: 'pip', onClick: () => vtPlayer.video.requestPictureInPicture?.().catch(() => toast('Picture-in-picture is not available')) },
    'sep',
    { label: 'Open on YouTube', icon: 'external', onClick: () => window.open(`https://www.youtube.com/watch?v=${video.id}&t=${Math.floor(vtPlayer.time)}`, '_blank', 'noopener') },
  ]) }, icon('more'));

  return h('div', { class: 'watch-row' },
    h('div', { class: 'owner' },
      h('a', { href: `/channel/${ch.id}` }, avatar(ch.avatar, ch.name, 42)),
      h('div', { style: { minWidth: 0 } },
        h('a', { class: 'name', href: `/channel/${ch.id}` }, ch.name, ch.verified ? icon('verified', 'verified') : null),
        h('div', { class: 'subs' }, ch.subscribers)),
      ch.id ? subscribeButton(ch) : null),
    h('div', { class: 'actions-row' },
      h('div', { class: 'btn-group like-bar' }, likeBtn, h('div', { class: 'sep' }), dislike, ratio),
      h('button', { class: 'btn', onclick: () => shareDialog(video, { time: vtPlayer.time }) }, icon('share', 's'), 'Share'),
      h('button', { class: 'btn', onclick: () => saveToPlaylistDialog({ id: video.id, title: video.title, channel: ch, duration: video.duration }) }, icon('playlistAdd', 's'), 'Save'),
      h('button', { class: 'btn', onclick: () => downloadDialog(video, vtPlayer.streams?.heights || []) }, icon('download', 's'), 'Download'),
      more));
}

let sleepTimer = null;
function sleepTimerMenu(anchor) {
  const set = (min) => {
    clearTimeout(sleepTimer);
    sleepTimer = null;
    vtPlayer.video.removeEventListener('ended', pauseAtEnd);
    if (min === 'end') {
      vtPlayer.video.addEventListener('ended', pauseAtEnd, { once: true });
      settings.autoplay = false;
      toast('Will stop at the end of this video');
    } else if (min) {
      sleepTimer = setTimeout(() => { vtPlayer.video.pause(); toast('Sleep timer: paused'); }, min * 60000);
      toast(`Sleep timer: ${min} minutes`);
    } else toast('Sleep timer off');
  };
  const pauseAtEnd = () => toast('Sleep timer: stopped');
  showMenu(document.querySelector('.actions-row .btn.icon-only') || anchor, [
    { label: 'Off', onClick: () => set(0) }, { label: '15 minutes', onClick: () => set(15) }, { label: '30 minutes', onClick: () => set(30) },
    { label: '45 minutes', onClick: () => set(45) }, { label: '60 minutes', onClick: () => set(60) }, { label: 'End of video', onClick: () => set('end') },
  ]);
}

// ───────── description ─────────
function descriptionBox(video) {
  const views = video.views !== null && video.views !== undefined ? `${Number(video.views).toLocaleString()} views` : video.viewsText;
  const date = video.publishDate ? new Date(video.publishDate) : null;
  const dateText = date && !Number.isNaN(+date) ? `${date.toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })} (${timeAgo(date)})` : video.published || video.relativeDate;
  const toggle = h('button', { class: 'toggle' }, 'Show more');
  const box = h('div', { class: 'desc-box', tabindex: '0' },
    h('div', { class: 'stats-line' }, h('span', views), h('span', dateText), video.category ? h('span', { class: 'muted' }, video.category) : null),
    richText(video.description, { videoId: video.id, onSeek: (t) => { vtPlayer.seek(t); window.scrollTo({ top: 0, behavior: 'smooth' }); } }),
    video.chapters?.length ? h('div', { class: 'chapter-list' }, video.chapters.map((c) => h('button', {
      class: 'chapter', dataset: { start: c.start }, onclick: (e) => { e.stopPropagation(); vtPlayer.seek(c.start); },
    }, c.thumbnail ? h('img', { src: img(c.thumbnail), alt: '', loading: 'lazy' }) : null, h('span', { class: 't' }, fmtDuration(c.start)), h('span', { class: 'n' }, c.title)))) : null,
    video.keywords?.length ? h('div', { class: 'tags' }, video.keywords.slice(0, 12).map((k) => h('a', { href: `/results?search_query=${encodeURIComponent(k)}` }, `#${k.replace(/\s+/g, '')}`))) : null,
    toggle);
  const open = (v) => {
    box.classList.toggle('open', v);
    toggle.textContent = v ? 'Show less' : 'Show more';
  };
  box.addEventListener('click', (e) => {
    if (e.target.closest('a, .chapter')) return;
    if (e.target === toggle) return open(!box.classList.contains('open'));
    if (!box.classList.contains('open')) open(true);
  });
  return box;
}

// ───────── comments ─────────
async function renderComments(root, id) {
  let sort = 'TOP_COMMENTS';
  const list = h('div');
  const countEl = h('h3', 'Comments');
  const sortBtn = h('button', { class: 'btn ghost small', onclick: (e) => showMenu(e.currentTarget, [
    { label: 'Top comments', onClick: () => { sort = 'TOP_COMMENTS'; load(); } },
    { label: 'Newest first', onClick: () => { sort = 'NEWEST_FIRST'; load(); } },
  ]) }, icon('sort', 's'), 'Sort by');
  clear(root).append(h('div', { class: 'comments-head' }, countEl, sortBtn), list);
  let dispose;
  const load = async () => {
    dispose?.();
    clear(list).append(spinner());
    try {
      const res = await api.comments(id, sort);
      clear(list);
      if (res.count) countEl.textContent = `${res.count} Comments`;
      if (!res.items.length) {
        list.append(h('p', { class: 'muted' }, 'Comments are turned off or there are none yet.'));
        return;
      }
      res.items.forEach((c) => list.append(comment(c, id)));
      let cont = res.cont;
      dispose = infinite(list, async () => {
        if (!cont) return false;
        const more = await api.comments(id, sort, cont);
        more.items.forEach((c) => list.append(comment(c, id)));
        cont = more.cont;
        return !!cont;
      });
    } catch (e) {
      clear(list).append(h('p', { class: 'muted' }, `Comments unavailable: ${e.message}`));
    }
  };
  load();
}

function comment(c, videoId, reply = false) {
  const text = richText(c.text, { videoId, onSeek: (t) => { vtPlayer.seek(t); window.scrollTo({ top: 0, behavior: 'smooth' }); } });
  const textEl = h('div', { class: 'comment-text clamp' }, text);
  const readMore = h('button', { class: 'replies-btn', hidden: true, style: { color: 'var(--text-2)' }, onclick: () => { textEl.classList.toggle('clamp'); readMore.textContent = textEl.classList.contains('clamp') ? 'Read more' : 'Show less'; } }, 'Read more');
  requestAnimationFrame(() => (readMore.hidden = textEl.scrollHeight <= textEl.clientHeight + 2));
  const repliesBox = h('div', { class: 'replies' });
  const body = h('div', { class: 'comment-body' },
    h('div', { class: 'comment-author' },
      c.pinned ? h('span', { class: 'pin' }, icon('pin', 's'), 'Pinned') : null,
      h('a', { href: c.author.id ? `/channel/${c.author.id}` : undefined, class: c.author.owner ? 'owner-tag' : '' }, c.author.name),
      c.author.verified ? icon('verified', 'verified') : null,
      h('time', c.published)),
    textEl, readMore,
    h('div', { class: 'comment-actions' },
      h('span', icon('like', 's'), ' ', c.likes || ''),
      c.hearted ? h('span', { class: 'heart', title: 'Loved by creator' }, icon('heartFill', 's')) : null),
    c.replyCount && c.repliesToken ? h('button', {
      class: 'replies-btn',
      onclick: async (e) => {
        const btn = e.currentTarget;
        if (repliesBox.childElementCount) {
          clear(repliesBox);
          clear(btn).append(icon('chevronDown', 's'), `${c.replyCount} replies`);
          return;
        }
        btn.disabled = true;
        try {
          const r = await api.replies(c.repliesToken);
          r.items.forEach((rc) => repliesBox.append(comment(rc, videoId, true)));
          clear(btn).append(icon('chevronUp', 's'), 'Hide replies');
        } catch (err) {
          toast(err.message);
        }
        btn.disabled = false;
      },
    }, icon('chevronDown', 's'), `${c.replyCount} ${c.replyCount === 1 ? 'reply' : 'replies'}`) : null,
    repliesBox);
  return h('div', { class: `comment${reply ? ' reply' : ''}` }, avatar(c.author.avatar, c.author.name, reply ? 28 : 40), body);
}

// ───────── queue (playlists) ─────────
async function buildQueue(listId, video, route) {
  if (!listId) return null;
  let q = null;
  const lib = store.library();
  if (listId === 'WL') q = { id: 'WL', title: 'Watch later', items: lib.watchLater, local: true };
  else if (listId === 'LL') q = { id: 'LL', title: 'Liked videos', items: lib.liked, local: true };
  else if (listId.startsWith('local-')) {
    const pl = store.getPlaylist(listId);
    if (pl) q = { id: pl.id, title: pl.title, items: pl.videos, local: true };
  } else if (video.playlist?.items?.length && video.playlist.id === listId) {
    q = { id: listId, title: video.playlist.title, items: video.playlist.items.filter((v) => v.type === 'video') };
  } else {
    try {
      const pl = await api.playlist(listId);
      q = { id: listId, title: pl.info.title, channel: pl.info.channel, items: pl.items.filter((v) => v.type === 'video') };
    } catch {
      return null;
    }
  }
  if (!q || !q.items.length) return null;
  if (route.query.get('shuffle')) {
    const key = `vitube.shuffle.${listId}`;
    let order = JSON.parse(sessionStorage.getItem(key) || 'null');
    if (!order || order.length !== q.items.length) {
      order = shuffleArr(q.items.map((v) => v.id));
      sessionStorage.setItem(key, JSON.stringify(order));
    }
    const byId = new Map(q.items.map((v) => [v.id, v]));
    q.items = order.map((oid) => byId.get(oid)).filter(Boolean);
    q.shuffled = true;
  }
  return q;
}

function queuePanel(q, currentId, route) {
  const idx = q.items.findIndex((v) => v.id === currentId);
  const body = h('div', { class: 'panel-body' }, q.items.map((v, i) => h('a', {
    class: `queue-item${v.id === currentId ? ' current' : ''}`,
    href: `/watch?v=${v.id}&list=${q.id}${q.shuffled ? '&shuffle=1' : ''}`,
  },
  h('span', { class: 'idx' }, v.id === currentId ? '▶' : i + 1),
  h('div', { class: 'thumb' }, h('img', { src: v.thumbnail && String(v.thumbnail).startsWith('/') ? v.thumbnail : thumbFor(v.id, 'mqdefault'), alt: '', loading: 'lazy', class: 'loaded' })),
  h('div', { class: 'meta-text' }, h('div', { class: 'title' }, v.title || v.id), h('div', { class: 'byline' }, v.channel?.name || '')))));
  const shuffleUrl = new URLSearchParams(route.query);
  if (q.shuffled) shuffleUrl.delete('shuffle');
  else shuffleUrl.set('shuffle', '1');
  const panel = h('div', { class: 'panel' },
    h('div', { class: 'panel-head' },
      h('div', { style: { minWidth: 0, flex: 1 } },
        h('h3', h('a', { href: `/playlist?list=${q.id}` }, q.title)),
        h('div', { class: 'sub' }, `${q.channel?.name ? `${q.channel.name} · ` : ''}${idx + 1} / ${q.items.length}`)),
      h('a', { class: `icon-btn${q.shuffled ? ' active' : ''}`, title: 'Shuffle', href: `/watch?${shuffleUrl}`, style: q.shuffled ? { color: 'var(--accent)' } : undefined }, icon('shuffle'))),
    body);
  requestAnimationFrame(() => body.querySelector('.current')?.scrollIntoView({ block: 'center' }));
  return panel;
}

// ───────── ambient mode ─────────
function startAmbient(canvas) {
  const ctx = canvas.getContext('2d', { willReadFrequently: false });
  let tainted = false;
  const draw = () => {
    if (tainted || !canvas.isConnected) return;
    const v = vtPlayer.video;
    if (v.readyState >= 2 && !v.paused) {
      try {
        ctx.drawImage(v, 0, 0, canvas.width, canvas.height);
      } catch {
        tainted = true;
      }
    }
  };
  const timer = setInterval(draw, 400);
  return () => clearInterval(timer);
}
