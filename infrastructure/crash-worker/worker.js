// Pépouz' crash-report receiver — AR-4 (i), decided 21f77. Cloudflare Worker + KV.
// Contract identical to infrastructure/crash-reports/collector.py and CrashReportTransport:
// POST /v1/crash, exact closed schema, 204 without body. Stored value = the closed body only:
// no IP, header, user agent, time of day or identifier. Each report expires after 29 days by
// the platform's own TTL (A07: <= 30 days). No logging. Not deployed without PO authorization.
const SCHEMA = /^\{"schema":1,"versionCode":([1-9][0-9]{0,9}),"java":(0|[1-9][0-9]{0,2}),"native":(0|[1-9][0-9]{0,2})\}$/;
export const TTL_SECONDS = 29 * 24 * 60 * 60;
export const MAX_BYTES = 80;
const NO_STORE = { 'Cache-Control': 'no-store' };

export function parse(text) {
  const m = SCHEMA.exec(text);
  if (!m) return null;
  const version = Number(m[1]), java = Number(m[2]), native = Number(m[3]);
  if (version > 2147483647 || java > 255 || native > 255 || java + native === 0) return null;
  return { version, java, native };
}

async function boundedText(request) {
  const declared = request.headers.get('content-length');
  if (declared === null || !/^[0-9]{1,3}$/.test(declared) || Number(declared) > MAX_BYTES) return null;
  const reader = request.body ? request.body.getReader() : null;
  if (!reader) return null;
  const chunks = []; let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > MAX_BYTES) { await reader.cancel(); return null; }
    chunks.push(value);
  }
  if (size !== Number(declared)) return null;
  const bytes = new Uint8Array(size); let o = 0;
  for (const c of chunks) { bytes.set(c, o); o += c.byteLength; }
  for (const b of bytes) if (b < 0x20 || b > 0x7e) return null;
  return new TextDecoder('ascii').decode(bytes);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== '/v1/crash' || url.search !== '') return new Response(null, { status: 404, headers: NO_STORE });
    if (request.method !== 'POST') return new Response(null, { status: 405, headers: NO_STORE });
    if ((request.headers.get('content-type') || '') !== 'application/json') return new Response(null, { status: 415, headers: NO_STORE });
    const text = await boundedText(request);
    if (text === null) return new Response(null, { status: 413, headers: NO_STORE });
    if (parse(text) === null) return new Response(null, { status: 400, headers: NO_STORE });
    // Random key: no link between reports, no client-derived value. Day bucket only for listing.
    const day = new Date().toISOString().slice(0, 10);
    try {
      await env.REPORTS.put(`r/${day}/${crypto.randomUUID()}`, text, { expirationTtl: TTL_SECONDS });
    } catch (e) {
      return new Response(null, { status: 503, headers: NO_STORE });
    }
    return new Response(null, { status: 204, headers: NO_STORE });
  },
};
