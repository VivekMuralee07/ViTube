// ViTube player: Shaka Player (DASH/HLS) + Shaka UI, extended with
// SponsorBlock, chapters, "most replayed" heatmap, resume, ambient mode,
// mini player, media session and YouTube-style keyboard shortcuts.
import { h, icon, img, fmtDuration, clear } from './util.js';
import { api } from './api.js';
import { settings, SB_CATEGORIES } from './settings.js';
import * as store from './store.js';

let shakaPromise;
function loadShaka() {
  if (shakaPromise) return shakaPromise;
  shakaPromise = new Promise((resolve, reject) => {
    document.head.append(h('link', { rel: 'stylesheet', href: '/vendor/shaka/controls.css' }));
    const s = h('script', { src: '/vendor/shaka/shaka-player.ui.js' });
    s.onload = () => {
      window.shaka.polyfill.installAll();
      registerButtons();
      resolve(window.shaka);
    };
    s.onerror = () => reject(new Error('Could not load the video player'));
    document.head.append(s);
  });
  return shakaPromise;
}

// Custom control-bar buttons
function makeButton(name, iconName, label, onClick) {
  window.shaka.ui.Controls.registerElement(name, {
    create(root) {
      const b = h('button', { class: `vt-btn vt-${name}`, 'aria-label': label, title: label, onclick: (e) => { e.stopPropagation(); onClick(b); } }, icon(iconName));
      root.append(b);
      return { release() { b.remove(); } };
    },
  });
}
function registerButtons() {
  makeButton('vt_prev', 'prev', 'Previous (Shift+P)', () => vtPlayer.onPrev?.());
  makeButton('vt_next', 'next', 'Next (Shift+N)', () => vtPlayer.onNext?.());
  makeButton('vt_theater', 'theater', 'Theater mode (t)', () => vtPlayer.onTheater?.());
  makeButton('vt_mini', 'mini', 'Mini player (i)', () => vtPlayer.onMini?.());
}

const CODEC_PREFS = {
  auto: [],
  av1: ['av01', 'vp09', 'avc1'],
  vp9: ['vp09', 'avc1', 'av01'],
  h264: ['avc1', 'vp09', 'av01'],
};

class VTPlayer {
  constructor() {
    this.video = h('video', { playsinline: true, 'webkit-playsinline': true, preload: 'auto', crossorigin: 'anonymous' });
    this.container = h('div', { class: 'vt-container', style: { width: '100%', height: '100%' } }, this.video);
    this.poster = h('div', { class: 'player-poster' });
    this.loading = h('div', { class: 'player-loading', hidden: true }, h('div', { class: 'spinner' }));
    this.host = h('div', { class: 'player-host' }, this.container, this.poster, this.loading);
    this.current = null;
    this.segments = [];
    this.chapters = [];
    this.heatmap = [];
    this.skipped = new Set();
    this.listeners = new Set();
    this.loadToken = 0;
    this.lastProgressSave = 0;
    this.bindVideo();
  }

  on(fn) {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }
  emit(type, data) {
    this.listeners.forEach((fn) => fn(type, data));
  }

  async init() {
    if (this.player) return;
    const shaka = await loadShaka();
    this.player = new shaka.Player();
    await this.player.attach(this.video);
    this.ui = new shaka.ui.Overlay(this.player, this.container, this.video);
    this.ui.configure({
      controlPanelElements: ['vt_prev', 'play_pause', 'vt_next', 'mute', 'volume', 'time_and_duration', 'spacer', 'chapter', 'captions', 'overflow_menu', 'vt_mini', 'vt_theater', 'picture_in_picture', 'fullscreen'],
      overflowMenuButtons: ['quality', 'language', 'captions', 'playback_rate', 'loop', 'statistics', 'save_video_frame'],
      playbackRates: [0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2, 2.5, 3],
      seekBarColors: { base: 'rgba(255,255,255,.25)', buffered: 'rgba(255,255,255,.45)', played: getComputedStyle(document.documentElement).getPropertyValue('--accent').trim() || '#8b5cf6' },
      addBigPlayButton: false,
      doubleClickForFullscreen: true,
      singleClickForPlayAndPause: true,
      enableKeyboardPlaybackControls: false, // we provide YouTube-style shortcuts
      enableTooltips: true,
      setupMediaSession: false,
      fadeDelay: 0.6,
      customContextMenu: false,
    });
    this.player.addEventListener('error', (e) => this.handleError(e.detail));
    this.player.addEventListener('buffering', (e) => (this.loading.hidden = !e.buffering));
    this.player.addEventListener('trackschanged', () => this.applyQuality());
    this.configurePlayer();
  }

  configurePlayer() {
    if (!this.player) return;
    this.player.configure({
      preferredVideoCodecs: CODEC_PREFS[settings.codec] || [],
      preferredAudioLanguage: settings.language || 'en',
      streaming: { bufferingGoal: 60, rebufferingGoal: 1.5, bufferBehind: 30, retryParameters: { maxAttempts: 4, baseDelay: 500, backoffFactor: 2, timeout: 30000 } },
      manifest: { retryParameters: { maxAttempts: 3 } },
      abr: { enabled: true, restrictions: { maxHeight: settings.quality === 'auto' ? Infinity : Number(settings.quality) } },
    });
  }

  applyQuality() {
    if (!this.player || settings.quality === 'auto') return;
    this.player.configure({ abr: { restrictions: { maxHeight: Number(settings.quality) } } });
  }

  bindVideo() {
    const v = this.video;
    v.addEventListener('timeupdate', () => this.onTime());
    v.addEventListener('playing', () => {
      this.poster.classList.add('hide');
      this.loading.hidden = true;
      this.emit('playing');
      if ('mediaSession' in navigator) navigator.mediaSession.playbackState = 'playing';
    });
    v.addEventListener('pause', () => {
      this.saveProgress(true);
      this.emit('pause');
      if ('mediaSession' in navigator) navigator.mediaSession.playbackState = 'paused';
    });
    v.addEventListener('ended', () => {
      if (this.current) store.setProgress(this.current.id, v.duration, v.duration);
      this.emit('ended', this.current);
    });
    v.addEventListener('volumechange', () => {
      settings.volume = v.volume;
      settings.muted = v.muted;
    });
    v.addEventListener('ratechange', () => {
      if (!this.isShort) settings.speed = v.playbackRate;
    });
    v.addEventListener('waiting', () => (this.loading.hidden = false));
    v.addEventListener('canplay', () => (this.loading.hidden = true));
  }

  get time() {
    return this.video.currentTime || 0;
  }
  get playing() {
    return !this.video.paused && !this.video.ended;
  }

  /**
   * Load a video. meta: {id, title, channel, thumbnail, duration, chapters, heatmap}
   */
  async load(meta, { start = 0, autoplay = true, short = false } = {}) {
    const token = ++this.loadToken;
    await this.init();
    if (token !== this.loadToken) return;
    this.saveProgress(true);
    this.current = meta;
    this.isShort = short;
    this.segments = [];
    this.skipped = new Set();
    this.chapters = meta.chapters || [];
    this.heatmap = meta.heatmap || [];
    this.clearOverlays();
    this.poster.style.backgroundImage = `url("${meta.thumbnail?.startsWith('/') ? meta.thumbnail : img(meta.thumbnail || `https://i.ytimg.com/vi/${meta.id}/hqdefault.jpg`)}")`;
    this.poster.classList.remove('hide');
    this.loading.hidden = false;
    this.host.querySelector('.player-error')?.remove();

    let streams;
    try {
      streams = await api.streams(meta.id);
    } catch (err) {
      if (token === this.loadToken) this.showError(err.message);
      return;
    }
    if (token !== this.loadToken) return;
    this.streams = streams;
    this.emit('streams', streams);

    if (settings.resume && !start && !short) {
      const p = store.getProgress(meta.id);
      if (p && p.t > 10 && p.t < p.d - 20) start = p.t;
    }

    const sources = [];
    if (settings.audioOnly && streams.audio && !streams.live) sources.push({ url: streams.audio.url, mime: streams.audio.mime?.split(';')[0], kind: 'audio' });
    if (streams.live && streams.hls) sources.push({ url: streams.hls, mime: 'application/x-mpegurl', kind: 'hls' });
    if (streams.dash) sources.push({ url: streams.dash, mime: 'application/dash+xml', kind: 'dash' });
    if (streams.hls && !streams.live) sources.push({ url: streams.hls, mime: 'application/x-mpegurl', kind: 'hls' });
    for (const p of [...(streams.progressive || [])].reverse()) sources.push({ url: p.url, mime: 'video/mp4', kind: 'progressive' });
    if (!sources.length) {
      this.showError('No playable streams were found for this video.');
      return;
    }

    let loaded = false;
    let lastErr;
    for (const src of sources) {
      try {
        await this.player.load(src.url, start || null, src.mime);
        this.source = src;
        loaded = true;
        break;
      } catch (err) {
        lastErr = err;
        if (token !== this.loadToken) return;
      }
    }
    if (token !== this.loadToken) return;
    if (!loaded) {
      this.showError(`Playback failed (${lastErr?.code || lastErr?.message || 'unknown error'}).`);
      return;
    }

    const v = this.video;
    v.volume = settings.volume ?? 1;
    v.muted = !!settings.muted;
    v.playbackRate = short ? 1 : settings.speed || 1;
    v.loop = short;
    this.applyQuality();
    this.addCaptions(streams).catch(() => {});
    this.addChapters().catch(() => {});
    this.setupMediaSession();
    this.renderSeekOverlay();
    if (!short) this.loadSponsorBlock(meta.id, token);
    if (autoplay) {
      try {
        await v.play();
      } catch {
        // autoplay with sound blocked → retry muted
        v.muted = true;
        v.play().catch(() => {});
      }
    }
    this.emit('loaded', meta);
  }

  async addCaptions(streams) {
    const tracks = streams.captions || [];
    for (const c of tracks) {
      await this.player.addTextTrackAsync(c.url, c.lang, 'subtitles', 'text/vtt', undefined, `${c.name}${c.auto ? ' (auto)' : ''}`).catch(() => {});
    }
    // auto-translated track in the user's language when none exists
    const want = settings.captionLang;
    const native = tracks.find((c) => c.lang.split('-')[0] === want);
    const translatable = tracks.find((c) => !c.auto) || tracks[0];
    if (!native && translatable && streams.translations?.some((t) => t.lang === want)) {
      const url = `${translatable.url}&tlang=${encodeURIComponent(want)}`;
      await this.player.addTextTrackAsync(url, want, 'subtitles', 'text/vtt', undefined, `${want.toUpperCase()} (auto-translated)`).catch(() => {});
    }
    if (settings.captions && tracks.length) {
      this.player.selectTextLanguage(want);
      this.player.setTextTrackVisibility(true);
    } else {
      this.player.setTextTrackVisibility(false);
    }
  }

  async addChapters() {
    if (!this.chapters.length || !this.video.duration) return;
    const dur = this.video.duration || this.current?.duration || 0;
    const ts = (s) => {
      const d = new Date(Math.max(0, s) * 1000).toISOString();
      return d.substring(11, 23);
    };
    const cues = this.chapters.map((c, i) => `${i + 1}\n${ts(c.start)} --> ${ts(this.chapters[i + 1]?.start ?? dur)}\n${c.title}\n`);
    const url = URL.createObjectURL(new Blob([`WEBVTT\n\n${cues.join('\n')}`], { type: 'text/vtt' }));
    await this.player.addChaptersTrack(url, 'en', 'text/vtt');
  }

  async loadSponsorBlock(id, token) {
    if (!settings.sponsorBlock) return;
    const cats = Object.entries(settings.sbCategories).filter(([, mode]) => mode !== 'off').map(([k]) => k);
    if (!cats.length) return;
    try {
      const segs = await api.sponsorblock(id, cats);
      if (token !== this.loadToken) return;
      this.segments = segs.filter((s) => settings.sbCategories[s.category] && settings.sbCategories[s.category] !== 'off');
      this.renderSeekOverlay();
      this.emit('segments', this.segments);
      const highlight = this.segments.find((s) => s.category === 'poi_highlight');
      if (highlight) this.showSkipPrompt(`Jump to highlight`, () => this.seek(highlight.start), 8000);
    } catch { /* SponsorBlock unavailable – ignore */ }
  }

  onTime() {
    const t = this.video.currentTime;
    this.saveProgress();
    this.emit('time', t);
    if (!this.segments.length) return;
    for (const s of this.segments) {
      if (s.category === 'poi_highlight' || s.action === 'full') continue;
      const inside = t >= s.start && t < s.end - 0.25;
      const mode = settings.sbCategories[s.category];
      if (!inside) continue;
      if (s.action === 'mute') {
        if (!this.video.muted) {
          this.video.muted = true;
          setTimeout(() => (this.video.muted = false), (s.end - t) * 1000);
        }
        continue;
      }
      if (mode === 'skip' && !this.skipped.has(s.uuid)) {
        this.skipped.add(s.uuid);
        const from = t;
        this.video.currentTime = s.end;
        if (settings.sbNotify) this.showSkipPrompt(`Skipped ${SB_CATEGORIES[s.category]?.name.split(' ')[0].toLowerCase() || 'segment'}`, () => (this.video.currentTime = from), 4000, 'Undo');
      } else if (mode === 'show' && !this.skipped.has(`p${s.uuid}`)) {
        this.skipped.add(`p${s.uuid}`);
        this.showSkipPrompt(`Skip ${SB_CATEGORIES[s.category]?.name.split(/[ /]/)[0].toLowerCase() || 'segment'}`, () => (this.video.currentTime = s.end), Math.min(8000, (s.end - t) * 1000));
      }
    }
  }

  showSkipPrompt(text, action, timeout = 5000, label = 'Go') {
    this.host.querySelector('.vt-skip-toast')?.remove();
    const el = h('div', { class: 'vt-skip-toast' }, text, h('button', { onclick: (e) => { e.stopPropagation(); action(); el.remove(); } }, label));
    this.host.append(el);
    setTimeout(() => el.remove(), timeout);
  }

  osd(text) {
    this.host.querySelector('.vt-osd')?.remove();
    const el = h('div', { class: 'vt-osd' }, text);
    this.host.append(el);
    setTimeout(() => el.remove(), 1600);
  }

  saveProgress(force = false) {
    if (!this.current || this.isShort) return;
    const now = Date.now();
    if (!force && now - this.lastProgressSave < 5000) return;
    this.lastProgressSave = now;
    const d = this.video.duration;
    if (d && Number.isFinite(d) && this.video.currentTime > 3) store.setProgress(this.current.id, this.video.currentTime, d);
  }

  clearOverlays() {
    this.host.querySelectorAll('.vt-skip-toast, .vt-endscreen, .vt-osd').forEach((n) => n.remove());
    this.container.querySelectorAll('.vt-seek-overlay, .vt-heatmap').forEach((n) => n.remove());
  }

  /** Coloured SponsorBlock segments, chapter ticks and the heatmap on the seek bar. */
  renderSeekOverlay() {
    const bar = this.container.querySelector('.shaka-seek-bar-container');
    if (!bar) return;
    bar.querySelectorAll('.vt-seek-overlay, .vt-heatmap').forEach((n) => n.remove());
    const dur = this.video.duration || this.current?.duration;
    if (!dur || !Number.isFinite(dur)) return;
    const overlay = h('div', { class: 'vt-seek-overlay' });
    for (const s of this.segments) {
      if (s.category === 'poi_highlight') {
        overlay.append(h('div', { class: 'seg', style: { left: `${(s.start / dur) * 100}%`, width: '4px', background: SB_CATEGORIES[s.category].color } }));
        continue;
      }
      overlay.append(h('div', { class: 'seg', title: SB_CATEGORIES[s.category]?.name, style: { left: `${(s.start / dur) * 100}%`, width: `${Math.max(0.3, ((s.end - s.start) / dur) * 100)}%`, background: SB_CATEGORIES[s.category]?.color || '#0f0' } }));
    }
    for (const c of this.chapters.slice(1)) overlay.append(h('div', { class: 'chap', style: { left: `${(c.start / dur) * 100}%` } }));
    bar.style.position = 'relative';
    bar.append(overlay);
    if (this.heatmap.length > 4) {
      const pts = this.heatmap.map((m) => [((m.start + m.duration / 2) / dur) * 1000, 100 - m.value * 100]);
      const d = `M0,100 L${pts.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(' L')} L1000,100 Z`;
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      svg.setAttribute('class', 'vt-heatmap');
      svg.setAttribute('viewBox', '0 0 1000 100');
      svg.setAttribute('preserveAspectRatio', 'none');
      svg.innerHTML = `<path d="${d}"/>`;
      bar.append(svg);
    }
  }

  setupMediaSession() {
    if (!('mediaSession' in navigator) || !this.current) return;
    const m = this.current;
    const art = m.thumbnail?.startsWith('/') ? m.thumbnail : img(m.thumbnail || `https://i.ytimg.com/vi/${m.id}/hqdefault.jpg`);
    navigator.mediaSession.metadata = new MediaMetadata({ title: m.title || '', artist: m.channel?.name || '', album: 'ViTube', artwork: [{ src: new URL(art, location.origin).href, sizes: '480x360', type: 'image/jpeg' }] });
    const set = (a, fn) => {
      try {
        navigator.mediaSession.setActionHandler(a, fn);
      } catch { /* unsupported */ }
    };
    set('play', () => this.video.play());
    set('pause', () => this.video.pause());
    set('seekbackward', (d) => this.seekBy(-(d.seekOffset || 10)));
    set('seekforward', (d) => this.seekBy(d.seekOffset || 10));
    set('seekto', (d) => this.seek(d.seekTime));
    set('nexttrack', this.onNext ? () => this.onNext() : null);
    set('previoustrack', this.onPrev ? () => this.onPrev() : null);
  }

  handleError(detail) {
    // Severity 2 = critical
    if (detail?.severity === 2 && this.current) {
      const code = detail.code;
      if (this.source?.kind !== 'progressive' && this.streams?.progressive?.length) {
        // fall back to the progressive stream
        const p = this.streams.progressive[this.streams.progressive.length - 1];
        this.source = { kind: 'progressive' };
        this.player.load(p.url, this.video.currentTime || null, 'video/mp4').then(() => this.video.play().catch(() => {})).catch(() => this.showError(`Playback error ${code}`));
        return;
      }
      this.showError(`Playback error ${code}. The stream may have expired.`);
    }
  }

  showError(message) {
    this.loading.hidden = true;
    this.host.querySelector('.player-error')?.remove();
    const meta = this.current;
    this.host.append(h('div', { class: 'player-error' }, h('div', {},
      icon('warning', 'l'),
      h('p', message),
      h('div', { class: 'toolbar', style: { justifyContent: 'center' } },
        meta ? h('button', { class: 'btn primary', onclick: () => this.load(meta, { start: this.video.currentTime || 0 }) }, 'Retry') : null,
        meta ? h('a', { class: 'btn', href: `https://www.youtube.com/watch?v=${meta.id}`, target: '_blank', rel: 'noopener noreferrer' }, icon('external', 's'), 'Open on YouTube') : null))));
  }

  // ───────── controls ─────────
  togglePlay() {
    if (this.video.paused) this.video.play().catch(() => {});
    else this.video.pause();
  }
  seek(t) {
    this.video.currentTime = Math.max(0, Math.min(t, (this.video.duration || t + 1) - 0.1));
  }
  seekBy(d) {
    this.seek(this.video.currentTime + d);
    this.osd(`${d > 0 ? '+' : '−'}${Math.abs(d)} s`);
  }
  setSpeed(r) {
    this.video.playbackRate = Math.min(4, Math.max(0.25, Math.round(r * 100) / 100));
    this.osd(`${this.video.playbackRate}×`);
  }
  changeVolume(d) {
    this.video.muted = false;
    this.video.volume = Math.min(1, Math.max(0, this.video.volume + d));
    this.osd(`Volume ${Math.round(this.video.volume * 100)}%`);
  }
  toggleMute() {
    this.video.muted = !this.video.muted;
    this.osd(this.video.muted ? 'Muted' : 'Sound on');
  }
  toggleCaptions() {
    if (!this.player) return;
    const on = !this.player.isTextTrackVisible();
    if (on && !this.player.getTextTracks().length) return this.osd('No captions');
    if (on && !this.player.getTextTracks().some((t) => t.active)) this.player.selectTextLanguage(settings.captionLang);
    this.player.setTextTrackVisibility(on);
    settings.captions = on;
    this.osd(on ? 'Captions on' : 'Captions off');
  }
  toggleFullscreen() {
    if (document.fullscreenElement) document.exitFullscreen();
    else this.container.requestFullscreen?.().catch(() => {});
  }
  frameStep(dir) {
    if (!this.video.paused) return;
    this.video.currentTime += dir / 30;
  }
  currentChapter() {
    const t = this.video.currentTime;
    let cur = null;
    for (const c of this.chapters) if (c.start <= t) cur = c;
    return cur;
  }

  /** Move the player element into a slot (watch page, mini player, shorts). */
  mount(slot) {
    if (this.host.parentElement !== slot) slot.append(this.host);
    requestAnimationFrame(() => this.renderSeekOverlay());
  }

  showEndscreen(next, { delay = 8, onPlay, onCancel } = {}) {
    this.host.querySelector('.vt-endscreen')?.remove();
    if (!next) return;
    let left = delay;
    const ring = h('div', { class: 'ring' });
    const el = h('div', { class: 'vt-endscreen' }, h('div', { class: 'next' },
      h('div', { class: 'muted', style: { color: '#ddd' } }, 'Up next'),
      h('img', { src: next.thumbnail?.startsWith('/') ? next.thumbnail : img(next.thumbnail || `https://i.ytimg.com/vi/${next.id}/hqdefault.jpg`), alt: '' }),
      h('strong', next.title),
      h('div', { style: { opacity: 0.8 } }, next.channel?.name || ''),
      ring,
      h('div', { class: 'btns' },
        h('button', { class: 'btn', onclick: () => { clearInterval(timer); el.remove(); onCancel?.(); } }, 'Cancel'),
        h('button', { class: 'btn primary', onclick: () => { clearInterval(timer); el.remove(); onPlay?.(); } }, icon('play', 's'), 'Play now'))));
    const tick = () => {
      ring.textContent = `Playing in ${left}s`;
      if (left-- <= 0) {
        clearInterval(timer);
        el.remove();
        onPlay?.();
      }
    };
    const timer = setInterval(tick, 1000);
    tick();
    this.host.append(el);
  }

  stop() {
    this.saveProgress(true);
    this.loadToken++;
    this.current = null;
    this.video.pause();
    this.player?.unload().catch(() => {});
  }
}

export const vtPlayer = new VTPlayer();
export { fmtDuration, clear };
