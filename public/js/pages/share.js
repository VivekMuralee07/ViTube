// PWA share target: sharing a YouTube link to ViTube opens it.
import { navigate } from '../router.js';
import { emptyState } from '../components.js';
import { clear } from '../util.js';

export default function share({ view, route }) {
  const text = [route.query.get('url'), route.query.get('text'), route.query.get('title')].filter(Boolean).join(' ');
  const v = text.match(/(?:v=|youtu\.be\/|shorts\/|live\/)([\w-]{11})/);
  if (v) return navigate(`/watch?v=${v[1]}`, { replace: true });
  const ch = text.match(/youtube\.com\/(channel\/UC[\w-]{22}|@[\w.-]+)/);
  if (ch) return navigate(`/${ch[1]}`, { replace: true });
  const pl = text.match(/[?&]list=([\w-]+)/);
  if (pl) return navigate(`/playlist?list=${pl[1]}`, { replace: true });
  if (text) return navigate(`/results?search_query=${encodeURIComponent(text)}`, { replace: true });
  clear(view).append(emptyState({ icon: 'share', title: 'Nothing to open' }));
}
