import {test, beforeEach, afterEach} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {handle, digest} from '../src/worker.mjs';

class D1 {
  constructor() { this.db = new DatabaseSync(':memory:'); this.db.exec(readFileSync(new URL('../migrations/0001_initial.sql', import.meta.url), 'utf8')); }
  prepare(sql) {
    const db = this.db;
    return {bind(...args) { return {first: async () => db.prepare(sql).get(...args) || null, all: async () => ({results:db.prepare(sql).all(...args)}), run: async () => ({meta: {changes: Number(db.prepare(sql).run(...args).changes)}})}; }};
  }
  async batch(statements) {
    this.db.exec('BEGIN');
    try { const results = []; for (const s of statements) results.push(await s.run()); this.db.exec('COMMIT'); return results; }
    catch (error) { this.db.exec('ROLLBACK'); throw error; }
  }
}

let env, calls, fetcher;
const secretA = 'a'.repeat(43), secretB = 'b'.repeat(43);
const userA = 'U' + 'a'.repeat(32), userB = 'U' + 'b'.repeat(32);
beforeEach(() => {
  env = {DB: new D1(), LINE_CHANNEL_ACCESS_TOKEN: 'TEST_ONLY_SERVER_TOKEN', LINE_CHANNEL_SECRET: 'TEST_ONLY_CHANNEL_SECRET', LINE_ADD_FRIEND_URL: 'https://line.me/R/ti/p/%40test', MONTHLY_LIMIT: '200'};
  calls = [];
  fetcher = async (url, init) => { calls.push({url, ...init}); return new Response('{}'); };
});
afterEach(() => env.DB.db.close());

async function api(path, secret = secretA, data = {}, method = 'POST') {
  return handle(new Request('https://relay.example' + path, {method, headers: {'Authorization': 'Bearer ' + secret, 'CF-Connecting-IP': '192.0.2.1'}, body: method === 'GET' ? undefined : JSON.stringify(data)}), env, fetcher);
}
async function signed(event, mutate = false) {
  const body = JSON.stringify({events: event ? [event] : []});
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(env.LINE_CHANNEL_SECRET), {name: 'HMAC', hash: 'SHA-256'}, false, ['sign']);
  const bytes = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(body));
  const signature = btoa(String.fromCharCode(...new Uint8Array(bytes)));
  return handle(new Request('https://relay.example/webhook', {method: 'POST', headers: {'x-line-signature': signature}, body: mutate ? body + ' ' : body}), env, fetcher);
}
function bindEvent(code, user = userA, id = crypto.randomUUID()) {
  return {type: 'message', webhookEventId: id, replyToken: 'TEST_REPLY_TOKEN', source: {type: 'user', userId: user}, message: {type: 'text', text: '綁定 ' + code}};
}
async function bind(secret = secretA, user = userA) {
  const p = await (await api('/pair', secret)).json();
  assert.match(p.code, /^[A-Z2-9]{4}(-[A-Z2-9]{4}){2}$/);
  assert.equal((await signed(bindEvent(p.code, user))).status, 200);
  const status = await (await api('/status', secret, {}, 'GET')).json();
  assert.equal(status.bound, true);
  return status.binding_id;
}
function payload(binding, text = '待辦提醒', key = crypto.randomUUID()) { return {binding_id: binding, text, retry_key: key}; }

 test('unconfigured service fails closed and public config contains no token', async () => {
  const token = env.LINE_CHANNEL_ACCESS_TOKEN;
  delete env.LINE_CHANNEL_ACCESS_TOKEN;
  const config = await (await api('/config', secretA, {}, 'GET')).json();
  assert.equal(config.ready, false);
  assert.ok(!JSON.stringify(config).includes(token));
  assert.equal((await api('/pair')).status, 503);
  assert.equal(calls.length, 0);
});

test('webhook signature covers the exact body and empty verification succeeds', async () => {
  assert.equal((await signed(null)).status, 200);
  assert.equal((await signed(null, true)).status, 401);
  const response = await handle(new Request('https://relay.example/webhook', {method: 'POST', body: '{"events":[]}'}), env, fetcher);
  assert.equal(response.status, 401);
  assert.equal(calls.length, 0);
});

test('two phones bind independently and cannot choose another recipient in a push', async () => {
  const a = await bind(secretA, userA), b = await bind(secretB, userB);
  assert.notEqual(a, b);
  let result = await api('/push', secretA, {...payload(a, 'A 的待辦'), user_id: userB});
  assert.equal(result.status, 200);
  result = await api('/push', secretB, payload(b, 'B 的待辦'));
  assert.equal(result.status, 200);
  const pushes = calls.filter(c => c.url.endsWith('/push'));
  assert.deepEqual(pushes.map(c => JSON.parse(c.body).to), [userA, userB]);
  assert.deepEqual(pushes.map(c => JSON.parse(c.body).messages[0].text), ['A 的待辦', 'B 的待辦']);
  const status = await (await api('/status', secretA, {}, 'GET')).json();
  assert.ok(!JSON.stringify(status).includes(userA));
  assert.equal(env.DB.db.prepare('SELECT secret_hash FROM devices WHERE user_id=?').get(userA).secret_hash, await digest(secretA));
  assert.ok(!JSON.stringify([...env.DB.db.prepare('SELECT * FROM devices').all()]).includes(secretA));
});

test('binding codes are single use, expire and a replayed event cannot rebind', async () => {
  const first = await (await api('/pair')).json();
  const event = bindEvent(first.code, userA, 'event-one');
  await signed(event);
  const original = await (await api('/status', secretA, {}, 'GET')).json();
  await signed(bindEvent(first.code, userB));
  await signed(event);
  assert.deepEqual(await (await api('/status', secretA, {}, 'GET')).json(), original);
  const next = await (await api('/pair', secretB)).json();
  env.DB.db.prepare('UPDATE pair_codes SET expires_at=?').run(Date.now() - 1);
  await signed(bindEvent(next.code, userB));
  assert.equal((await (await api('/status', secretB, {}, 'GET')).json()).bound, false);
});

test('retries preserve LINE retry key and accepted requests are not sent again', async () => {
  const binding = await bind();
  const body = payload(binding);
  const keys = [];
  let phase = 0;
  fetcher = async (url, init) => { keys.push(init.headers['X-Line-Retry-Key']); return phase++ === 0 ? new Response('{}', {status: 500}) : new Response('{}', {status: 409, headers: {'x-line-accepted-request-id': 'accepted-id'}}); };
  assert.equal((await api('/push', secretA, body)).status, 503);
  assert.equal((await api('/push', secretA, {...body, text: '改過的文字'})).status, 409);
  assert.equal((await api('/push', secretA, body)).status, 200);
  assert.equal((await api('/push', secretA, body)).status, 200);
  assert.equal(keys.length, 2);
  assert.equal(keys[0], keys[1]);
  assert.notEqual(keys[0], body.retry_key);
});

test('same client retry key from different phones creates separate LINE request identities', async () => {
  const a = await bind(secretA, userA), b = await bind(secretB, userB), key = crypto.randomUUID();
  await api('/push', secretA, payload(a, 'A', key));
  await api('/push', secretB, payload(b, 'B', key));
  const pushes = calls.filter(c => c.url.endsWith('/push'));
  assert.notEqual(pushes[0].headers['X-Line-Retry-Key'], pushes[1].headers['X-Line-Retry-Key']);
});

test('monthly free limit is shared and retries do not consume another slot', async () => {
  env.MONTHLY_LIMIT = '2';
  const a = await bind(secretA, userA), b = await bind(secretB, userB);
  const first = payload(a);
  await api('/push', secretA, first);
  await api('/push', secretA, first);
  await api('/push', secretB, payload(b));
  const stopped = await api('/push', secretA, payload(a));
  assert.equal(stopped.status, 429);
  assert.equal((await stopped.json()).retryable, false);
  assert.equal(calls.filter(c => c.url.endsWith('/push')).length, 2);
  env.MONTHLY_LIMIT = '999999';
  assert.equal((await (await api('/config', secretA, {}, 'GET')).json()).monthly_limit, 200);
});

test('unfollow and unbind stop only the affected account or phone', async () => {
  const a = await bind(secretA, userA), b = await bind(secretB, userB);
  await signed({type: 'unfollow', webhookEventId: 'block-a', source: {type: 'user', userId: userA}});
  assert.equal((await api('/push', secretA, payload(a))).status, 409);
  assert.equal((await api('/push', secretB, payload(b))).status, 200);
  await signed({type: 'follow', webhookEventId: 'unblock-a', source: {type: 'user', userId: userA}});
  assert.equal((await api('/push', secretA, payload(a))).status, 200);
  assert.equal((await api('/unbind')).status, 200);
  assert.equal((await api('/push', secretA, payload(a))).status, 409);
  assert.equal((await (await api('/status', secretB, {}, 'GET')).json()).bound, true);
});

test('invalid device and binding cannot send, pair requests are rate limited', async () => {
  assert.equal((await api('/pair', 'short')).status, 401);
  assert.equal((await api('/push', secretB, payload('fake'))).status, 401);
  const binding = await bind();
  assert.equal((await api('/push', secretA, payload('old-binding'))).status, 409);
  for (let i = 0; i < 5; i++) assert.equal((await api('/pair')).status, 200);
  assert.equal((await api('/pair')).status, 429);
  assert.equal(calls.filter(c => c.url.endsWith('/push')).length, 0);
  assert.ok(binding);
});

test('LINE quota errors are permanent and network failures remain retryable', async () => {
  const binding = await bind();
  fetcher = async () => new Response('{"message":"You have reached your monthly limit."}', {status: 429});
  let response = await api('/push', secretA, payload(binding));
  assert.equal(response.status, 429);
  assert.equal((await response.json()).retryable, false);
  fetcher = async () => { throw new Error('offline'); };
  response = await api('/push', secretA, payload(binding));
  assert.equal(response.status, 503);
  assert.equal((await response.json()).retryable, true);
});

test('a newly bound account rejects the previous binding even with a fresh retry key', async () => {
  const old = await bind(secretA, userA);
  const newer = await bind(secretA, userB);
  assert.notEqual(old, newer);
  assert.equal((await api('/push', secretA, payload(old))).status, 409);
  assert.equal((await api('/push', secretA, payload(newer))).status, 200);
  assert.equal(JSON.parse(calls.filter(c => c.url.endsWith('/push')).at(-1).body).to, userB);
});

test('ambiguous failures older than 24 hours stop without another LINE request', async () => {
  const binding = await bind(), data = payload(binding);
  fetcher = async () => { throw new Error('timeout'); };
  await api('/push', secretA, data);
  env.DB.db.prepare('UPDATE deliveries SET created_at=?').run(Date.now() - 86400001);
  let sends = 0;
  fetcher = async () => { sends++; return new Response('{}'); };
  assert.equal((await api('/push', secretA, data)).status, 410);
  assert.equal(sends, 0);
});

test('monthly counter follows the Japan-time billing month and resets at its boundary', async t => {
  let now = Date.parse('2026-12-31T14:59:00Z');
  t.mock.method(Date, 'now', () => now);
  env.MONTHLY_LIMIT = '1';
  const binding = await bind();
  assert.equal((await api('/push', secretA, payload(binding))).status, 200);
  assert.equal((await api('/push', secretA, payload(binding))).status, 429);
  now = Date.parse('2026-12-31T15:01:00Z');
  assert.equal((await api('/push', secretA, payload(binding))).status, 200);
  assert.deepEqual(env.DB.db.prepare('SELECT month FROM deliveries ORDER BY created_at').all().map(r => r.month), ['2026-12', '2027-01']);
});
