// InnerTube access layer (YouTube's private API) built on youtubei.js.
// ViTube talks to YouTube directly from the server: the browser never loads
// Google scripts, cookies or ads.
import vm from 'node:vm';
import path from 'node:path';
import fs from 'node:fs';
import { Innertube, UniversalCache, Platform, Log } from 'youtubei.js';
import { config } from './config.js';

Log.setLevel(Log.Level.ERROR);

// youtubei.js needs a JavaScript evaluator to run the extracted player
// functions that decipher stream signatures and the `n` throttling parameter.
// We run that code in an isolated V8 context with a hard timeout.
Platform.shim.eval = async (data, env) => {
  const args = [env.n ?? '', env.sp ?? '', env.sig ?? ''].map((v) => JSON.stringify(String(v)));
  const code = `${data.output}\n;process(${args.join(',')});`;
  const sandbox = vm.createContext(Object.create(null));
  return vm.runInContext(code, sandbox, { timeout: 4000 });
};

const instances = new Map();
const cacheDir = path.join(config.dataDir, 'yt-cache');
fs.mkdirSync(cacheDir, { recursive: true });

/** One Innertube session per (language, region) pair. */
export async function yt(locale = {}) {
  const lang = locale.hl || config.lang;
  const location = locale.gl || config.region;
  const key = `${lang}_${location}`;
  let entry = instances.get(key);
  if (entry && Date.now() - entry.created > 6 * 3600_000) {
    instances.delete(key); // refresh session (visitor data, player) every few hours
    entry = undefined;
  }
  if (!entry) {
    const promise = Innertube.create({
      lang,
      location,
      retrieve_player: true,
      generate_session_locally: true,
      enable_session_cache: true,
      cache: new UniversalCache(true, cacheDir),
    }).catch((err) => {
      instances.delete(key);
      throw err;
    });
    entry = { promise, created: Date.now() };
    instances.set(key, entry);
  }
  return entry.promise;
}

/**
 * Fetch playable streaming data. Different InnerTube clients are tried in
 * order because YouTube regularly restricts one or another; the first one that
 * returns playable formats wins.
 */
export async function getPlayableInfo(videoId, locale) {
  const innertube = await yt(locale);
  const errors = [];
  for (const client of config.clients) {
    try {
      const info = await innertube.getBasicInfo(videoId, { client });
      const status = info.playability_status?.status;
      const sd = info.streaming_data;
      const hasFormats = sd && ((sd.adaptive_formats?.length ?? 0) + (sd.formats?.length ?? 0) > 0 || sd.hls_manifest_url);
      if (status === 'OK' && hasFormats) {
        return { info, client };
      }
      errors.push(`${client}: ${status || 'no formats'} ${info.playability_status?.reason || ''}`.trim());
      if (status === 'LOGIN_REQUIRED' && /private/i.test(info.playability_status?.reason || '')) break;
      if (status === 'ERROR') break; // video unavailable – other clients won't help
    } catch (err) {
      errors.push(`${client}: ${err.message}`);
    }
  }
  const e = new Error(`No playable streams. ${errors.join(' | ')}`);
  e.status = 502;
  throw e;
}
