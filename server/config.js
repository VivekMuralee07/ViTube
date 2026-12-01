import path from 'node:path';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const env = process.env;

export const config = {
  root,
  port: Number(env.PORT || env.VITUBE_PORT || 8080),
  host: env.HOST || '0.0.0.0',
  dataDir: path.resolve(env.VITUBE_DATA_DIR || path.join(root, 'data')),
  lang: env.VITUBE_LANG || 'en',
  region: env.VITUBE_REGION || 'US',
  // Order in which InnerTube clients are tried for stream URLs.
  clients: (env.VITUBE_CLIENTS || 'ANDROID_VR,TV,IOS,WEB_EMBEDDED,MWEB,WEB')
    .split(',')
    .map((c) => c.trim())
    .filter(Boolean),
  // Optional single password protecting the whole instance (HTTP basic auth).
  password: env.VITUBE_PASSWORD || '',
  // Serve fake data instead of contacting YouTube (UI development / demos).
  mock: env.VITUBE_MOCK === '1',
  feedConcurrency: Number(env.VITUBE_FEED_CONCURRENCY || 8),
  ffmpeg: env.VITUBE_FFMPEG || 'ffmpeg',
};

fs.mkdirSync(config.dataDir, { recursive: true });
