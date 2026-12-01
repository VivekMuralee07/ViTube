// Subscription feed: YouTube publishes a public Atom feed per channel.
// It is cheap and needs no InnerTube session; InnerTube is the fallback.

const decode = (s = '') =>
  s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n))).replace(/&amp;/g, '&');

const tag = (xml, name) => {
  const m = xml.match(new RegExp(`<${name}(?:\\s[^>]*)?>([\\s\\S]*?)</${name}>`));
  return m ? decode(m[1].trim()) : '';
};
const attr = (xml, name, attribute) => {
  const m = xml.match(new RegExp(`<${name}\\s[^>]*?${attribute}="([^"]*)"`));
  return m ? decode(m[1]) : '';
};

export function parseChannelFeed(xml) {
  const channelId = tag(xml.split('<entry>')[0], 'yt:channelId');
  const channelName = tag(xml.split('<entry>')[0], 'title');
  const entries = xml.split('<entry>').slice(1).map((e) => e.split('</entry>')[0]);
  const items = entries.map((e) => {
    const id = tag(e, 'yt:videoId');
    const link = attr(e, 'link', 'href');
    const views = Number(attr(e, 'media:statistics', 'views') || 0);
    return {
      type: 'video',
      id,
      title: tag(e, 'title'),
      channel: { id: tag(e, 'yt:channelId') || channelId, name: tag(e.match(/<author>([\s\S]*?)<\/author>/)?.[1] || '', 'name') || channelName },
      thumbnail: `https://i.ytimg.com/vi/${id}/hqdefault.jpg`,
      publishedAt: tag(e, 'published'),
      updatedAt: tag(e, 'updated'),
      viewCount: views,
      description: tag(e, 'media:description'),
      short: /\/shorts\//.test(link),
      duration: 0,
    };
  });
  return { channelId, channelName, items };
}

export async function fetchChannelFeed(channelId, { signal } = {}) {
  const url = `https://www.youtube.com/feeds/videos.xml?channel_id=${encodeURIComponent(channelId)}`;
  const res = await fetch(url, { signal, headers: { 'accept-language': 'en' } });
  if (!res.ok) throw new Error(`RSS ${res.status}`);
  return parseChannelFeed(await res.text());
}

/** Run `fn` over `items` with at most `n` in flight. */
export async function pool(items, n, fn) {
  const results = new Array(items.length);
  let i = 0;
  const workers = Array.from({ length: Math.min(n, items.length) }, async () => {
    while (i < items.length) {
      const idx = i++;
      try {
        results[idx] = await fn(items[idx], idx);
      } catch (err) {
        results[idx] = { error: err.message };
      }
    }
  });
  await Promise.all(workers);
  return results;
}
