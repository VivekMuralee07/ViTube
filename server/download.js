// Full-quality downloads: YouTube serves >360p as separate video and audio
// streams, so we remux them with ffmpeg on the fly (no re-encoding).
import { spawn, spawnSync } from 'node:child_process';
import { Readable } from 'node:stream';
import { config } from './config.js';
import { directFormats } from './services.js';

let ffmpegAvailable;
export function hasFfmpeg() {
  if (ffmpegAvailable === undefined) {
    try {
      ffmpegAvailable = spawnSync(config.ffmpeg, ['-version'], { stdio: 'ignore' }).status === 0;
    } catch {
      ffmpegAvailable = false;
    }
  }
  return ffmpegAvailable;
}

const safeName = (s) => String(s).replace(/[\\/:*?"<>|\u0000-\u001f]+/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 150) || 'video';

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36';

async function pipeDirect(res, url, filename, mime) {
  const upstream = await fetch(url, { headers: { 'user-agent': UA } });
  if (!upstream.ok) {
    res.writeHead(502).end(`Upstream ${upstream.status}`);
    return;
  }
  const headers = {
    'content-type': mime,
    'content-disposition': `attachment; filename*=UTF-8''${encodeURIComponent(filename)}`,
  };
  const len = upstream.headers.get('content-length');
  if (len) headers['content-length'] = len;
  res.writeHead(200, headers);
  Readable.fromWeb(upstream.body).pipe(res);
}

export async function handleDownload(req, res, id, query, locale) {
  const height = Number(query.get('h')) || 1080;
  const audioOnly = query.get('audio') === '1';
  const container = query.get('c') === 'webm' ? 'webm' : 'mp4';
  const f = await directFormats(id, { height, audioOnly, container }, locale);
  const base = safeName(f.title);

  if (audioOnly) {
    if (!f.audio?.url) throw Object.assign(new Error('No audio stream'), { status: 404 });
    const ext = /webm/.test(f.audio.mime) ? 'weba' : 'm4a';
    return pipeDirect(res, f.audio.url, `${base}.${ext}`, f.audio.mime.split(';')[0]);
  }

  if (!hasFfmpeg() || !f.video?.url || !f.audio?.url) {
    const prog = f.progressive.find((p) => p.url);
    if (!prog) throw Object.assign(new Error('No downloadable stream (install ffmpeg for HD downloads)'), { status: 404 });
    return pipeDirect(res, prog.url, `${base} (${prog.quality || '360p'}).mp4`, 'video/mp4');
  }

  const ext = container === 'webm' ? 'webm' : 'mp4';
  const args = [
    '-hide_banner', '-loglevel', 'error',
    '-user_agent', UA, '-i', f.video.url,
    '-user_agent', UA, '-i', f.audio.url,
    '-map', '0:v:0', '-map', '1:a:0', '-c', 'copy',
    ...(ext === 'mp4' ? ['-movflags', 'frag_keyframe+empty_moov+default_base_moof', '-f', 'mp4'] : ['-f', 'webm']),
    'pipe:1',
  ];
  const ff = spawn(config.ffmpeg, args, { stdio: ['ignore', 'pipe', 'pipe'] });
  let stderr = '';
  ff.stderr.on('data', (d) => (stderr += d));
  res.writeHead(200, {
    'content-type': ext === 'mp4' ? 'video/mp4' : 'video/webm',
    'content-disposition': `attachment; filename*=UTF-8''${encodeURIComponent(`${base} (${f.video.height}p).${ext}`)}`,
  });
  ff.stdout.pipe(res);
  req.on('close', () => ff.kill('SIGKILL'));
  ff.on('close', (code) => {
    if (code && code !== 255) console.error(`[download] ffmpeg exited ${code}: ${stderr.slice(0, 500)}`);
  });
}
