const encoder = new TextEncoder();
const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const day = 86400000;

class ApiError extends Error {
  constructor(status, message, retryable = false) {
    super(message);
    this.status = status;
    this.retryable = retryable;
  }
}

function json(value, status = 200) {
  return new Response(JSON.stringify(value), {status, headers: {'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'}});
}

export async function digest(value) {
  const bytes = await crypto.subtle.digest('SHA-256', encoder.encode(value));
  return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, '0')).join('');
}

async function signatureValid(body, signature, secret) {
  try {
    const bytes = Uint8Array.from(atob(signature), c => c.charCodeAt(0));
    const key = await crypto.subtle.importKey('raw', encoder.encode(secret), {name: 'HMAC', hash: 'SHA-256'}, false, ['verify']);
    return await crypto.subtle.verify('HMAC', key, bytes, encoder.encode(body));
  } catch { return false; }
}

async function bodyOf(request, limit = 20000) {
  if (!request.body) throw new ApiError(400, '請提供請求內容。');
  const reader = request.body.getReader();
  let size = 0;
  const chunks = [];
  while (true) {
    const {done, value} = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > limit) { await reader.cancel(); throw new ApiError(413, '內容超過大小限制。'); }
    chunks.push(value);
  }
  const all = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) { all.set(chunk, offset); offset += chunk.length; }
  return new TextDecoder('utf-8', {fatal: true}).decode(all);
}

function parse(text) {
  try { return JSON.parse(text); } catch { throw new ApiError(400, '請求格式有誤。'); }
}

function requireReady(env) {
  if (!env.DB || !env.LINE_CHANNEL_ACCESS_TOKEN || !env.LINE_CHANNEL_SECRET) throw new ApiError(503, '管理者尚未完成 LINE 伺服器設定。');
}

async function deviceKey(request) {
  const header = request.headers.get('Authorization') || '';
  if (!/^Bearer [A-Za-z0-9_-]{43,100}$/.test(header)) throw new ApiError(401, '裝置連線資料無效，請重新綁定。');
  return digest(header.slice(7));
}

async function rateLimit(env, key, max, period, now) {
  const bucket = key + ':' + Math.floor(now / period);
  const row = await env.DB.prepare('INSERT INTO rate_limits(bucket,count,expires_at) VALUES(?,1,?) ON CONFLICT(bucket) DO UPDATE SET count=count+1 RETURNING count').bind(bucket, now + period * 2).first();
  if (row.count > max) throw new ApiError(429, '操作太頻繁，請稍後再試。', true);
}

async function getDevice(env, hash) {
  const device = await env.DB.prepare('SELECT * FROM devices WHERE secret_hash=?').bind(hash).first();
  if (!device) throw new ApiError(401, '請先產生綁定碼。');
  return device;
}

function friendUrl(env) {
  const value = String(env.LINE_ADD_FRIEND_URL || '');
  return /^https:\/\/(line\.me|lin\.ee)\//.test(value) ? value : '';
}

async function pair(request, env, hash, now) {
  const ip = request.headers.get('CF-Connecting-IP');
  if (!ip) throw new ApiError(400, '無法確認連線來源。');
  await rateLimit(env, 'pair-ip:' + await digest(ip), 20, day, now);
  await rateLimit(env, 'pair-device:' + hash, 6, 600000, now);
  const bytes = crypto.getRandomValues(new Uint8Array(12));
  const code = Array.from(bytes, b => alphabet[b % alphabet.length]).join('');
  const codeHash = await digest(code);
  await env.DB.batch([
    env.DB.prepare('INSERT OR IGNORE INTO devices(secret_hash,created_at) VALUES(?,?)').bind(hash, now),
    env.DB.prepare('DELETE FROM pair_codes WHERE device_hash=? OR expires_at<?').bind(hash, now),
    env.DB.prepare('INSERT INTO pair_codes(code_hash,device_hash,expires_at) VALUES(?,?,?)').bind(codeHash, hash, now + 600000),
    env.DB.prepare('DELETE FROM rate_limits WHERE expires_at<?').bind(now),
    env.DB.prepare('DELETE FROM webhook_events WHERE created_at<?').bind(now - 7 * day),
    env.DB.prepare('DELETE FROM deliveries WHERE created_at<?').bind(now - 32 * day),
    env.DB.prepare('DELETE FROM devices WHERE user_id IS NULL AND created_at<? AND secret_hash NOT IN(SELECT device_hash FROM pair_codes)').bind(now - day)
  ]);
  return json({code: code.match(/.{4}/g).join('-'), expires_in: 600, friend_url: friendUrl(env)});
}

async function reply(env, replyToken, text, fetcher) {
  if (!replyToken) return;
  try {
    await fetcher('https://api.line.me/v2/bot/message/reply', {
      method: 'POST', headers: {'Authorization': 'Bearer ' + env.LINE_CHANNEL_ACCESS_TOKEN, 'Content-Type': 'application/json'},
      body: JSON.stringify({replyToken, messages: [{type: 'text', text}]}), signal: AbortSignal.timeout(10000)
    });
  } catch {}
}

async function webhook(request, env, now, fetcher) {
  const text = await bodyOf(request, 100000);
  if (!await signatureValid(text, request.headers.get('x-line-signature') || '', env.LINE_CHANNEL_SECRET)) throw new ApiError(401, '簽章驗證失敗。');
  const data = parse(text);
  if (!Array.isArray(data.events) || data.events.length > 100) throw new ApiError(400, '事件格式有誤。');
  for (const event of data.events) {
    const userId = event.source?.type === 'user' ? event.source.userId : '';
    if (!/^U[0-9a-f]{32}$/.test(userId)) continue;
    const eventId = typeof event.webhookEventId === 'string' ? event.webhookEventId : '';
    if (!eventId || eventId.length > 100) continue;
    if (event.type === 'unfollow' || event.type === 'follow') {
      await env.DB.prepare('UPDATE devices SET blocked=? WHERE user_id=?').bind(event.type === 'unfollow' ? 1 : 0, userId).run();
      continue;
    }
    if (event.type !== 'message' || event.message?.type !== 'text') continue;
    const match = event.message.text?.trim().match(/^綁定\s+([A-Z2-9-]{12,18})$/i);
    if (!match) continue;
    const code = match[1].replaceAll('-', '').toUpperCase();
    if (code.length !== 12) continue;
    await rateLimit(env, 'bind-user:' + await digest(userId), 10, 600000, now);
    const codeHash = await digest(code);
    const bound = await env.DB.batch([
      env.DB.prepare("UPDATE devices SET user_id=?,binding_id=?,blocked=0,paired_at=? WHERE secret_hash=(SELECT device_hash FROM pair_codes WHERE code_hash=? AND expires_at>?) AND NOT EXISTS(SELECT 1 FROM webhook_events WHERE event_id=?)").bind(userId, crypto.randomUUID(), now, codeHash, now, eventId),
      env.DB.prepare('DELETE FROM pair_codes WHERE code_hash=? AND expires_at>?').bind(codeHash, now),
      env.DB.prepare('INSERT OR IGNORE INTO webhook_events(event_id,created_at) VALUES(?,?)').bind(eventId, now)
    ]);
    if (bound[2].meta.changes === 0) continue;
    await reply(env, event.replyToken, bound[0].meta.changes ? '日常清單綁定成功。請返回 App，按「檢查綁定」完成設定。' : '綁定碼已失效或已使用，請在 App 重新產生。', fetcher);
  }
  return json({ok: true});
}

async function push(request, env, hash, now, fetcher) {
  const device = await getDevice(env, hash);
  if (!device.user_id || device.blocked) throw new ApiError(409, '尚未綁定或已封鎖官方帳號，請重新確認。');
  const body = parse(await bodyOf(request));
  if (body.binding_id !== device.binding_id) throw new ApiError(409, '接收者綁定已變更，請更新綁定狀態並重新設定提醒。');
  if (typeof body.text !== 'string' || !body.text.trim() || body.text.length > 5000 || typeof body.retry_key !== 'string' || !/^[0-9a-f-]{36}$/i.test(body.retry_key)) throw new ApiError(400, '提醒內容或識別碼有誤。');
  const payloadHash = await digest(JSON.stringify({to: device.user_id, text: body.text}));
  const month = new Date(now + 9 * 3600000).toISOString().slice(0, 7);
  const cap = Math.max(1, Math.min(200, Number(env.MONTHLY_LIMIT) || 200));
  let item = await env.DB.prepare('SELECT * FROM deliveries WHERE device_hash=? AND retry_key=?').bind(hash, body.retry_key).first();
  if (!item) {
    await rateLimit(env, 'push-device:' + hash, 30, 60000, now);
    await env.DB.prepare('INSERT OR IGNORE INTO deliveries(device_hash,retry_key,payload_hash,binding_id,line_key,month,created_at) SELECT ?,?,?,?,?,?,? WHERE (SELECT COUNT(*) FROM deliveries WHERE month=?)<?').bind(hash, body.retry_key, payloadHash, device.binding_id, crypto.randomUUID(), month, now, month, cap).run();
    item = await env.DB.prepare('SELECT * FROM deliveries WHERE device_hash=? AND retry_key=?').bind(hash, body.retry_key).first();
    if (!item) throw new ApiError(429, '本服務已達本月免費傳送上限，請下月再試。');
  }
  if (item.payload_hash !== payloadHash || item.binding_id !== device.binding_id) throw new ApiError(409, '此識別碼的內容或接收者已變更，請重新建立提醒。');
  if (item.accepted) return json({accepted: true, retryable: false, message: 'LINE 已接受這則提醒。'});
  if (item.created_at < now - day) throw new ApiError(410, '此傳送已超過 24 小時重試範圍。');
  let result;
  try {
    result = await fetcher('https://api.line.me/v2/bot/message/push', {
      method: 'POST', headers: {'Authorization': 'Bearer ' + env.LINE_CHANNEL_ACCESS_TOKEN, 'Content-Type': 'application/json', 'X-Line-Retry-Key': item.line_key},
      body: JSON.stringify({to: device.user_id, messages: [{type: 'text', text: body.text}]}), signal: AbortSignal.timeout(10000)
    });
  } catch { throw new ApiError(503, 'LINE 暫時無法連線，將稍後重試。', true); }
  if (result.status === 200 || result.status === 409 && result.headers.get('x-line-accepted-request-id')) {
    await env.DB.prepare('UPDATE deliveries SET accepted=1 WHERE device_hash=? AND retry_key=?').bind(hash, body.retry_key).run();
    return json({accepted: true, retryable: false, message: 'LINE 已接受傳送請求，請到 LINE 查看。'});
  }
  const error = (await result.text()).slice(0, 2000).toLowerCase();
  if (result.status === 429 && error.includes('monthly')) throw new ApiError(429, 'LINE 本月訊息額度已用完。');
  if (result.status === 429 || result.status >= 500) throw new ApiError(503, 'LINE 暫時忙碌，將稍後重試。', true);
  throw new ApiError(400, 'LINE 未接受訊息，請管理者檢查官方帳號設定。');
}

async function schedules(request, env, hash, now) {
  const device = await getDevice(env, hash);
  if (request.method === 'GET') {
    const rows = await env.DB.prepare('SELECT task_id,revision,terminal,last_error,due_at FROM scheduled_reminders WHERE device_hash=? ORDER BY updated_at DESC LIMIT 512').bind(hash).all();
    return json({items: rows.results});
  }
  await rateLimit(env,'schedule:'+hash,120,60000,now);
  const body = parse(await bodyOf(request));
  if (!device.user_id || device.blocked || body.binding_id !== device.binding_id) throw new ApiError(409, 'LINE 綁定已改變，請先檢查綁定。');
  if (typeof body.task_id !== 'string' || !/^[a-zA-Z0-9_-]{1,64}$/.test(body.task_id) || !Number.isSafeInteger(body.revision) || body.revision < 1 || typeof body.active !== 'boolean') throw new ApiError(400, '排程識別碼或版本無效。');
  if (body.active && (!Number.isSafeInteger(body.due_at) || body.due_at < now - day || body.due_at > now + 3660 * day || typeof body.text !== 'string' || !body.text.trim() || body.text.length > 5000)) throw new ApiError(400, '請檢查 LINE 提醒時間及內容。');
  const message = body.active ? body.text : '';
  const due = body.active ? body.due_at : 0;
  const payloadHash = await digest(JSON.stringify([body.binding_id, body.active, due, message]));
  const old = await env.DB.prepare('SELECT revision,payload_hash,terminal,sent_due_at,sent_binding_id FROM scheduled_reminders WHERE device_hash=? AND task_id=?').bind(hash, body.task_id).first();
  if (old && old.revision > body.revision) throw new ApiError(409, '伺服器已有較新的事項版本，請重新開啟日常清單。');
  if (old && old.revision === body.revision) {
    if (old.payload_hash !== payloadHash) throw new ApiError(409, '同一事項版本不能更改排程內容。');
    return json({ok:true, revision:body.revision, terminal:old.terminal});
  }
  const terminal = body.active ? old && old.sent_due_at === due && old.sent_binding_id === body.binding_id ? 2 : 0 : 1;
  if (terminal === 0 && (!old || old.terminal !== 0)) {
    const count = await env.DB.prepare('SELECT COUNT(*) AS total FROM scheduled_reminders WHERE device_hash=? AND terminal=0').bind(hash).first();
    if (count.total >= 256) throw new ApiError(429, '這支手機最多保留 256 筆待發 LINE 提醒。');
  }
  await env.DB.prepare('INSERT INTO scheduled_reminders(device_hash,task_id,revision,binding_id,retry_key,payload_hash,message,due_at,next_at,terminal,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(device_hash,task_id) DO UPDATE SET revision=excluded.revision,binding_id=excluded.binding_id,retry_key=excluded.retry_key,payload_hash=excluded.payload_hash,message=excluded.message,due_at=excluded.due_at,next_at=excluded.next_at,attempts=0,terminal=excluded.terminal,lease_until=0,last_error=\'\',updated_at=excluded.updated_at WHERE scheduled_reminders.revision<excluded.revision')
      .bind(hash, body.task_id, body.revision, body.binding_id, crypto.randomUUID(), payloadHash, terminal===2?'':message, due, due, terminal, now).run();
  const current = await env.DB.prepare('SELECT revision,payload_hash,terminal FROM scheduled_reminders WHERE device_hash=? AND task_id=?').bind(hash,body.task_id).first();
  if (current.revision !== body.revision || current.payload_hash !== payloadHash) throw new ApiError(409, '事項版本已更新，請重試同步。');
  return json({ok:true,revision:current.revision,terminal:current.terminal});
}

export async function runScheduled(env, fetcher = fetch, now = Date.now()) {
  requireReady(env);
  await env.DB.prepare("INSERT INTO cloud_runtime(name,value) VALUES('cron_last_run',?) ON CONFLICT(name) DO UPDATE SET value=excluded.value").bind(now).run();
  await env.DB.prepare("UPDATE scheduled_reminders SET terminal=3,message='',last_error='提醒已過期或重試次數已滿' WHERE terminal=0 AND (due_at<? OR (attempts>=5 AND lease_until<=?))").bind(now-day,now).run();
  const due = await env.DB.prepare('SELECT device_hash,task_id,revision FROM scheduled_reminders WHERE terminal=0 AND next_at<=? AND lease_until<=? AND attempts<5 ORDER BY next_at LIMIT 2').bind(now,now).all();
  let accepted = 0;
  for (const candidate of due.results) {
    const row = await env.DB.prepare('UPDATE scheduled_reminders SET lease_until=?,attempts=attempts+1 WHERE device_hash=? AND task_id=? AND revision=? AND terminal=0 AND lease_until<=? AND next_at<=? RETURNING *')
        .bind(now+90000,candidate.device_hash,candidate.task_id,candidate.revision,now,now).first();
    if (!row) continue;
    let terminal = 0;
    let errorText = '';
    try {
      const response = await push(new Request('https://internal.invalid/push',{method:'POST',body:JSON.stringify({binding_id:row.binding_id,text:row.message,retry_key:row.retry_key})}),env,row.device_hash,now,fetcher);
      const result = await response.json();
      if (result.accepted) { terminal=2; accepted++; }
      else { errorText=result.message || 'LINE 尚未接受提醒'; terminal=result.retryable && row.attempts<5?0:3; }
    } catch (error) {
      errorText = error instanceof ApiError ? error.message : '網路暫時無法連線';
      terminal = (error instanceof ApiError ? error.retryable : true) && row.attempts<5?0:3;
    }
    const delay = [60000,120000,300000,900000,1800000][Math.min(4,row.attempts-1)];
    await env.DB.prepare("UPDATE scheduled_reminders SET terminal=?,message=CASE WHEN ?=0 THEN message ELSE '' END,sent_due_at=CASE WHEN ?=2 THEN due_at ELSE sent_due_at END,sent_binding_id=CASE WHEN ?=2 THEN binding_id ELSE sent_binding_id END,lease_until=0,next_at=?,last_error=? WHERE device_hash=? AND task_id=? AND revision=? AND lease_until=?")
        .bind(terminal,terminal,terminal,terminal,now+delay,errorText,row.device_hash,row.task_id,row.revision,now+90000).run();
  }
  return {accepted,checked:due.results.length};
}

export async function handle(request, env, fetcher = fetch) {
  try {
    const path = new URL(request.url).pathname;
    if (request.method === 'GET' && path === '/') return new Response('日常清單 LINE 綁定服務。請由 App 產生綁定碼，再到官方帳號聊天室傳送「綁定 綁定碼」。', {headers: {'Content-Type': 'text/plain; charset=utf-8'}});
    if (request.method === 'GET' && path === '/config') {
      let scheduled = false;
      if (env.DB) try {
        const schema = await env.DB.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name='scheduled_reminders'").bind().first();
        const heartbeat = await env.DB.prepare("SELECT value FROM cloud_runtime WHERE name='cron_last_run'").bind().first();
        scheduled = !!schema && !!heartbeat && heartbeat.value > Date.now()-300000;
      } catch {}
      return json({ready: !!(env.DB && env.LINE_CHANNEL_ACCESS_TOKEN && env.LINE_CHANNEL_SECRET), friend_url: friendUrl(env), monthly_limit: Math.max(1, Math.min(200, Number(env.MONTHLY_LIMIT) || 200)), scheduled_reminders:scheduled});
    }
    requireReady(env);
    const now = Date.now();
    if (request.method === 'POST' && path === '/webhook') return await webhook(request, env, now, fetcher);
    const hash = await deviceKey(request);
    if ((request.method === 'PUT' || request.method === 'GET') && path === '/reminders') return await schedules(request,env,hash,now);
    if (request.method === 'POST' && path === '/pair') return await pair(request, env, hash, now);
    if (request.method === 'GET' && path === '/status') {
      const device = await getDevice(env, hash);
      return json({bound: !!device.user_id && !device.blocked, binding_id: device.user_id && !device.blocked ? device.binding_id : '', friend_url: friendUrl(env)});
    }
    if (request.method === 'POST' && path === '/unbind') {
      await env.DB.batch([
        env.DB.prepare("UPDATE devices SET user_id=NULL,binding_id='',blocked=0 WHERE secret_hash=?").bind(hash),
        env.DB.prepare('DELETE FROM pair_codes WHERE device_hash=?').bind(hash)
      ]);
      return json({ok: true});
    }
    if (request.method === 'POST' && path === '/push') return await push(request, env, hash, now, fetcher);
    throw new ApiError(404, '找不到此服務。');
  } catch (error) {
    const known = error instanceof ApiError;
    return json({accepted: false, retryable: known ? error.retryable : true, message: known ? error.message : '服務暫時無法使用，請稍後再試。'}, known ? error.status : 503);
  }
}

export default {
  fetch(request, env) { return handle(request, env); },
  scheduled(controller,env,ctx) { ctx.waitUntil(runScheduled(env)); }
};
