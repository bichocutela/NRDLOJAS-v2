// Store coverage is the fallback: region-specific PDFs can have missing or shared store labels.
const natalStores = new Set(['alecrim', 'cidade jardim', 'igapo', 'lagoa nova', 'nova parnamirim',
  'petropolis', 'ponta negra', 'rota do sol', 'santa catarina', 'tirol']);
const normalized = value => String(value ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '')
  .toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();

function reachesNatal(tabloid, pdf) {
  const path = new URL(pdf).pathname;
  let decoded = path;
  try { decoded = decodeURIComponent(path); } catch { /* Store metadata remains available. */ }
  // Check the file label, not a display title shared across regional editions.
  const label = normalized(decoded.replace(/^.*[\/\\]tabloides[\/\\]/i, ''));
  const natal = /\bnatal\b/.test(label);
  const mossoro = /\bmossoro\b/.test(label);
  if (natal || mossoro) return natal;
  return Array.isArray(tabloid.availableStores) && tabloid.availableStores.some(store => {
    const name = normalized(store).replace(/^nordestao /, '');
    return natalStores.has(name) || (/\bnatal\b/.test(name) && !/\bmossoro\b/.test(name));
  });
}

export function assetUrl(value, extension) {
  try {
    const u = new URL(value);
    return u.protocol === 'https:' && u.hostname === 'datalakeidever.blob.core.windows.net' &&
      !u.username && !u.password && u.port === '' && u.pathname.toLowerCase().endsWith(extension) ? u.href : null;
  } catch { return null; }
}
export function imageAssetUrl(value) {
  try {
    const u = new URL(value);
    const path = u.pathname.toLowerCase();
    return u.protocol === 'https:' && u.hostname === 'datalakeidever.blob.core.windows.net' &&
      !u.username && !u.password && u.port === '' &&
      ['.png', '.jpg', '.jpeg', '.webp'].some(ext => path.endsWith(ext)) ? u.href : null;
  } catch { return null; }
}

export function validDate(value) {
  // Idever sends retailer-local timestamps with no zone. RN is UTC-03 year round.
  if (typeof value !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?$/.test(value)) return NaN;
  return Date.parse(value + '-03:00');
}
export function natalCatalog(payload, now = Date.now()) {
  if (!Array.isArray(payload?.tabloids)) throw new Error('Invalid catalog');
  const ids = new Set();
  return payload.tabloids.flatMap(t => {
    const id = Number(t.id), start = validDate(t.startDate), end = validDate(t.endDate);
    const pdf = assetUrl(t.uri, '.pdf'), image = imageAssetUrl(t.image);
    if (!Number.isSafeInteger(id) || id <= 0 || ids.has(id) || !pdf || !image ||
      typeof t.name !== 'string' || !t.name.trim() || start > now || end < now ||
      !Number.isFinite(start) || !Number.isFinite(end) || start > end || !reachesNatal(t, pdf)) return [];
    ids.add(id);
    return [{ id, name: t.name.trim().slice(0, 180), startDate: t.startDate, endDate: t.endDate, uri: pdf, image }];
  }).sort((a, b) => b.startDate.localeCompare(a.startDate) || a.id - b.id);
}
