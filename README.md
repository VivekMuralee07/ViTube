# ViTube

**A private, ad‑free YouTube client with your subscriptions.**
Self‑hosted, no Google account, no ads, no tracking scripts. Your subscriptions,
history and playlists live on *your* device (optionally synced to *your* server).

ViTube is inspired by projects like [TubeHaus](https://github.com/biolend83/tubehaus):
a small server talks to YouTube's InnerTube API directly and proxies every
stream and thumbnail, so your browser never loads anything from Google.

---

## Highlights

| | |
|---|---|
| 🚫 **Zero ads** | Streams come straight from YouTube's media servers through your ViTube server — there is no ad pipeline at all. |
| 📥 **Import your YouTube subscriptions** | Google Takeout (`subscriptions.csv` *or the whole .zip*), NewPipe, FreeTube, Invidious, Piped, LibreTube, OPML, plain lists of `@handles`/URLs. Also imports watch history, Watch later, Liked videos and playlists. |
| 🎨 **Appearance: System / Light / Dark** | Follows your OS automatically in *System* mode, switches instantly, no flash on load. 7 accent colours, comfortable/compact density, collapsible sidebar. |
| 📺 **Advanced player** | Adaptive DASH (up to 4K/8K, AV1/VP9/H.264 preference), HLS for live streams, captions + auto‑translation, chapters, storyboard seek previews, *Most‑replayed* heatmap, ambient mode, theater mode, mini player, picture‑in‑picture, sleep timer, loop, audio‑only mode, resume where you left off, media keys / lock‑screen controls. |
| ⏭ **SponsorBlock** | Auto‑skip / ask / off per category, coloured segments on the seek bar, “Jump to highlight”, undo. Privacy‑preserving hashed lookups via your server. |
| 👎 **Dislike counts** | Estimated dislikes (Return YouTube Dislike) with like/dislike ratio bar. |
| 🗂 **Your library** | Chronological subscription feed (with Today/Week/Unwatched/Live/Shorts filters), Continue watching, history with search & per‑day grouping, Watch later, Liked videos, unlimited private playlists with drag‑to‑reorder, saved YouTube playlists, shuffle. |
| ✨ **Private recommendations** | “Recommended for you” computed only from your own local history — no profile on anyone's server. |
| 🧘 **Calm mode & filters** | Hide Shorts, recommendations, watched videos; block channels and keywords. |
| ⬇️ **Downloads** | Full‑quality MP4/WebM (remuxed by ffmpeg on the server, no re‑encode) or audio only. |
| 🔁 **Export everything** | Full JSON backup, OPML, NewPipe/FreeTube JSON, YouTube CSV. |
| 📱 **PWA** | Installable, responsive mobile layout with bottom navigation, swipeable Shorts viewer, Android share‑target (share a YouTube link → opens in ViTube). |
| ⌨️ **Keyboard first** | YouTube‑style shortcuts (`k j l f m c t i < > 0‑9 / ?`). |
| 🔗 **Drop‑in URLs** | `/watch?v=…`, `/@handle`, `/channel/UC…`, `/playlist?list=…`, `/shorts/…`, `/results?search_query=…` — replace `youtube.com` with your ViTube address in any link. Pasting a YouTube URL into search opens it. |

---

## Android app

A native Android app (Kotlin + Jetpack Compose) lives in [`android/`](android). It does **not** need the server: it talks to YouTube directly from your phone using [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor).

**Install:** open the repository's **Releases** page on your phone, download `ViTube-x.y.z.apk` from the *ViTube for Android (latest build)* release, open it and allow "Install unknown apps" for your browser when asked. Every push to `main` that touches `android/` rebuilds it automatically (GitHub Actions → *Android APK*). Each workflow run also keeps the APK as a downloadable artifact.

Features: subscription feed (with Today / Week / Unwatched / Live / Shorts filters), import from Google Takeout (.zip or .csv), NewPipe, FreeTube, Invidious, Piped, LibreTube, OPML or pasted @handles; export to all of them; System / Light / Dark theme with Material You colours, accent colours and a pure-black mode; ExoPlayer with every quality (adaptive), audio-track and caption selection, background play with notification and lock-screen controls, picture-in-picture, fullscreen, resume, autoplay and queues, sleep timer, loop; SponsorBlock auto-skip; dislike counts; comments and replies; chapters with tappable timestamps; channels, playlists, private local playlists, Watch later, Liked videos, searchable history; downloads (video or audio) via Android's download manager; open/share YouTube links straight into ViTube. No ads, no Google account, no tracking — the library is stored only on the phone.

**ViMusic** (`android/vimusic`) is a companion music app built from the same code and published on the same release as `ViMusic-x.y.z.apk`. It has its own Home (quick picks, listen again, trending, genres), song search, a full player (seek bar, ±10 s, previous/next, shuffle, repeat one/all, speed, queue editing, radio, sleep timer, background and lock-screen controls), offline downloads, liked songs, history and any number of playlists (create, rename, reorder, import from a YouTube/YouTube Music link). In ViTube, choose ⋮ → *Play as music* or tap *Music* on a song's banner to hand it to ViMusic.

**Build it yourself:** `cd android && ./gradlew assembleDebug` (JDK 21, Android SDK). For a stable signing key across updates, add the repository secrets `VITUBE_KEYSTORE_BASE64`, `VITUBE_KEYSTORE_PASSWORD`, `VITUBE_KEY_ALIAS` and `VITUBE_KEY_PASSWORD`; without them CI signs with a throw-away debug key, so a new build may need the old one uninstalled first.

The Android app is licensed under **GPL-3.0** (required by NewPipe Extractor) — see [`android/LICENSE`](android/LICENSE).

---

## Quick start

### Docker (recommended)

```bash
git clone https://github.com/VivekMuralee07/ViTube.git
cd ViTube
cp .env.example .env        # optional: set VITUBE_PASSWORD
docker compose up -d --build
```

Open **http://localhost:8080**.

### Node.js

Requires Node 20+ (and `ffmpeg` on the PATH for HD downloads).

```bash
npm install
npm start            # http://localhost:8080
```

### Try the UI without contacting YouTube

```bash
npm run mock         # fake, deterministic data + a generated test video
```

---

## Importing your YouTube subscriptions

1. Go to **[Google Takeout for YouTube](https://takeout.google.com/takeout/custom/youtube)**.
2. Keep *subscriptions* selected (optionally *history* and *playlists*) and export.
3. In ViTube open **Import & export** (the ⬆ icon in the top bar) and drop the downloaded **.zip** — or just `subscriptions.csv`.

Files are parsed **in your browser**; nothing is sent to Google. Channel names and avatars fill in automatically.

Other sources:

| App | How to export |
|---|---|
| NewPipe | Subscriptions → ⋮ → Export to → JSON |
| FreeTube | Settings → Data → Export subscriptions (or upload the `profiles.db`) |
| Invidious | Settings → Import/Export → Export data as JSON / OPML |
| Piped, LibreTube | Export subscriptions as JSON |
| Anything else | Paste channel URLs, `@handles` or `UC…` IDs, one per line |

---

## Configuration

All settings are environment variables (see [`.env.example`](.env.example)):

| Variable | Default | Description |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `VITUBE_PASSWORD` | – | Protects the whole instance with HTTP basic auth (any username). **Set this if the server is reachable from the internet.** |
| `VITUBE_LANG` / `VITUBE_REGION` | `en` / `US` | Defaults; users can change them in Settings |
| `VITUBE_CLIENTS` | `ANDROID_VR,TV,IOS,WEB_EMBEDDED,MWEB,WEB` | InnerTube clients tried in order for stream URLs. Adjust when YouTube restricts one. |
| `VITUBE_DATA_DIR` | `./data` | Library sync file and InnerTube session cache |
| `VITUBE_FEED_CONCURRENCY` | `8` | Channel feeds fetched in parallel |
| `VITUBE_FFMPEG` | `ffmpeg` | ffmpeg binary used for HD downloads |
| `VITUBE_MOCK` | `0` | `1` serves fake data (development) |

Put ViTube behind a reverse proxy (Caddy, nginx, Traefik) for HTTPS — required for installing the PWA on phones.

---

## Architecture

```
Browser (no-build ES modules)                ViTube server (Node, 2 deps)
┌──────────────────────────────┐            ┌─────────────────────────────────────┐
│ app shell · router · pages   │  /api/*    │ services.js  → youtubei.js (InnerTube)│
│ Shaka Player (DASH/HLS) + UI │ ─────────▶ │ normalize.js → stable JSON           │
│ IndexedDB library            │  /vp /hls  │ proxy.js     → googlevideo / ytimg   │
│ importer (Takeout/NewPipe/…) │  /img      │ feed.js      → channel RSS (+fallback)│
└──────────────────────────────┘            │ download.js  → ffmpeg remux           │
                                            └─────────────────────────────────────┘
```

* **Data:** search, channels, playlists, comments, related videos and video metadata come from InnerTube via [youtubei.js](https://github.com/LuanRT/YouTube.js); a normaliser turns YouTube's ever‑changing renderers into a tiny stable vocabulary (`video`, `channel`, `playlist`, `shelf`).
* **Streams:** several InnerTube clients are tried until one returns playable formats; signatures are deciphered in an isolated V8 context; a DASH manifest is generated with every URL rewritten to the ViTube proxy (range requests supported).
* **Subscription feed:** each channel's public Atom feed (cheap, no session), falling back to InnerTube when unavailable; results are cached for 20 minutes.
* **Privacy:** images, video, captions, SponsorBlock and dislike lookups are fetched by the server. The browser only ever talks to ViTube. Your library is stored in IndexedDB; enabling *Sync* stores it in `data/library.json` on your server.
* **Frontend:** framework‑free ES modules, a ~1 KB hyperscript helper, CSS custom properties for theming. No build step.

```
server/   index.js (HTTP + routing) · services.js · normalize.js · proxy.js · feed.js · download.js · yt.js · mock.js
public/   index.html · css/app.css · js/{app,router,api,store,settings,theme,player,importer,components,util,icons,feed}.js · js/pages/*
test/     node:test suites for importers, normaliser, feed parser and HLS rewriting
```

### Tests

```bash
npm test
```

---

## Keyboard shortcuts

| Key | Action | Key | Action |
|---|---|---|---|
| `k` / `Space` | Play / pause | `f` | Fullscreen |
| `j` / `l` | −10 s / +10 s | `t` | Theater mode |
| `←` / `→` | −5 s / +5 s | `i` | Mini player |
| `↑` / `↓` | Volume | `c` | Captions |
| `m` | Mute | `<` / `>` | Speed |
| `0`–`9` | Jump to 0–90 % | `,` / `.` | Frame step (paused) |
| `Shift+N` / `Shift+P` | Next / previous | `/` | Search |
| `?` | Show shortcuts | | |

---

## Notes

* ViTube is not affiliated with YouTube or Google. It uses YouTube's unofficial API, which changes without notice — if playback breaks, update dependencies (`npm update youtubei.js`) or adjust `VITUBE_CLIENTS`.
* Downloads are intended for personal, offline use; respect creators' rights and your local laws.

