// node --test worker.test.mjs — host tests with an in-memory KV double.
import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { parse, TTL_SECONDS, MAX_BYTES } from './worker.js';
const GOOD = '{"schema":1,"versionCode":35,"java":2,"native":1}';
function env() { const puts = []; return { puts, REPORTS: { async put(k, v, o) { puts.push({ k, v, o }); } } }; }
function req(body, { method = 'POST', path = '/v1/crash', type = 'application/json', length } = {}) {
  const headers = { 'content-type': type, 'cf-connecting-ip': '203.0.113.7', 'user-agent': 'secret-agent' };
  if (body !== undefined) headers['content-length'] = String(length ?? new TextEncoder().encode(body).byteLength);
  return new Request('https://crash.example' + path, { method, headers, body: method === 'POST' ? body : undefined });
}
test('accepts exactly the closed schema and stores only the body with 29-day TTL', async () => {
  const e = env(); const r = await worker.fetch(req(GOOD), e);
  assert.equal(r.status, 204); assert.equal(await r.text(), ''); assert.equal(r.headers.get('cache-control'), 'no-store');
  assert.equal(e.puts.length, 1); assert.equal(e.puts[0].v, GOOD); assert.equal(e.puts[0].o.expirationTtl, TTL_SECONDS);
  assert.ok(TTL_SECONDS <= 30 * 86400 && TTL_SECONDS === 29 * 86400);
  assert.match(e.puts[0].k, /^r\/\d{4}-\d{2}-\d{2}\/[0-9a-f-]{36}$/);
  const all = JSON.stringify(e.puts); for (const s of ['203.0.113.7', 'secret-agent']) assert.ok(!all.includes(s));
});
test('rejects anything outside the schema', async () => {
  for (const b of ['{"schema":1,"versionCode":35,"java":0,"native":0}', '{"schema":2,"versionCode":35,"java":1,"native":0}',
    '{"schema":1,"versionCode":35,"java":256,"native":0}', '{"schema":1,"versionCode":0,"java":1,"native":0}',
    '{"schema":1,"versionCode":35,"java":01,"native":0}', '{"schema":1, "versionCode":35,"java":1,"native":0}',
    '{"schema":1,"versionCode":2147483648,"java":1,"native":0}', GOOD + ' ', 'x']) {
    const e = env(); const r = await worker.fetch(req(b), e);
    assert.ok([400, 413].includes(r.status), b); assert.equal(e.puts.length, 0);
  }
  assert.equal(parse(GOOD).java, 2);
});
test('method, path, query, type, size and length mismatch', async () => {
  const cases = [[req(GOOD, { path: '/v1/crash?x=1' }), 404], [req(GOOD, { path: '/' }), 404], [req(undefined, { method: 'GET' }), 405],
    [req(GOOD, { type: 'text/plain' }), 415], [req('a'.repeat(MAX_BYTES + 1)), 413], [req(GOOD, { length: 10 }), 413]];
  for (const [r, s] of cases) { const e = env(); assert.equal((await worker.fetch(r, e)).status, s); assert.equal(e.puts.length, 0); }
});
test('storage failure is a 503, never a false receipt', async () => {
  const e = { REPORTS: { async put() { throw new Error('kv down'); } } };
  assert.equal((await worker.fetch(req(GOOD), e)).status, 503);
});
test('no logging or IP access in source', async () => {
  const src = await (await import('node:fs/promises')).readFile(new URL('./worker.js', import.meta.url), 'utf8');
  for (const f of ['console.', 'cf-connecting-ip', 'x-forwarded-for', 'request.cf', 'user-agent']) assert.ok(!src.toLowerCase().includes(f), f);
});
