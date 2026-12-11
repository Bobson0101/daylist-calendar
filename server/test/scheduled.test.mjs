import {test,beforeEach,afterEach} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {handle,digest,runScheduled} from '../src/worker.mjs';

class D1 {
  constructor(){this.db=new DatabaseSync(':memory:');for(const name of ['0001_initial.sql','0002_scheduled.sql'])this.db.exec(readFileSync(new URL('../migrations/'+name,import.meta.url),'utf8'));}
  prepare(sql){const db=this.db;return {bind(...args){return {first:async()=>db.prepare(sql).get(...args)||null,all:async()=>({results:db.prepare(sql).all(...args)}),run:async()=>({meta:{changes:Number(db.prepare(sql).run(...args).changes)}})};}};}
  async batch(steps){this.db.exec('BEGIN');try{const result=[];for(const step of steps)result.push(await step.run());this.db.exec('COMMIT');return result;}catch(e){this.db.exec('ROLLBACK');throw e;}}
}
let env,calls,fetcher;
const secret='c'.repeat(43),other='d'.repeat(43),binding='binding-one';
beforeEach(async()=>{
  env={DB:new D1(),LINE_CHANNEL_ACCESS_TOKEN:'TEST_ONLY_TOKEN',LINE_CHANNEL_SECRET:'TEST_ONLY_SECRET',MONTHLY_LIMIT:'200'};
  for(const [key,user,bound]of [[secret,'U'+'a'.repeat(32),binding],[other,'U'+'b'.repeat(32),'binding-two']])env.DB.db.prepare('INSERT INTO devices(secret_hash,user_id,binding_id,created_at) VALUES(?,?,?,?)').run(await digest(key),user,bound,Date.now());
  calls=[];fetcher=async(url,init)=>{calls.push({url,...init});return new Response('{}');};
});
afterEach(()=>env.DB.db.close());
async function api(data,key=secret,method='PUT'){return handle(new Request('https://relay.test/reminders',{method,headers:{Authorization:'Bearer '+key},body:method==='GET'?undefined:JSON.stringify(data)}),env,fetcher);}
function payload(change={}){return {task_id:'task-one',revision:1,binding_id:binding,active:true,due_at:Date.now()+60000,text:'待辦提醒',...change};}
async function put(data,key=secret){const response=await api(data,key);assert.equal(response.status,200,await response.clone().text());return response.json();}
function row(id='task-one'){return env.DB.db.prepare('SELECT * FROM scheduled_reminders WHERE task_id=?').get(id);}

test('cloud scheduling requires the device credential and its current bound recipient',async()=>{
  assert.equal((await api(payload(),'short')).status,401);
  assert.equal((await api(payload({binding_id:'someone-else'}))).status,409);
  assert.equal((await api(payload({text:'x'.repeat(5001)}))).status,400);
  assert.equal(calls.length,0);
});
test('scheduled jobs wait until due and an accepted job is never repeated',async()=>{
  const job=payload();await put(job);
  await runScheduled(env,fetcher,job.due_at-1);assert.equal(calls.length,0);
  await runScheduled(env,fetcher,job.due_at);await runScheduled(env,fetcher,job.due_at+60000);
  assert.equal(calls.length,1);assert.equal(row().terminal,2);assert.equal(row().message,'');
  assert.equal(JSON.parse(calls[0].body).to,'U'+'a'.repeat(32));
});
test('completed or deleted cancellation beats old upload and duplicate cancellation is idempotent',async()=>{
  const job=payload();await put(job);
  const cancel={...job,revision:2,active:false,due_at:0,text:''};await put(cancel);await put(cancel);
  assert.equal((await api(job)).status,409);
  await runScheduled(env,fetcher,job.due_at+1);assert.equal(calls.length,0);assert.equal(row().terminal,1);
});
test('a new revision edits time while reused revision cannot silently change the payload',async()=>{
  const job=payload();await put(job);
  assert.equal((await api({...job,text:'不同文字'})).status,409);
  await put({...job,revision:2,due_at:job.due_at+60000});
  await runScheduled(env,fetcher,job.due_at);assert.equal(calls.length,0);
  await runScheduled(env,fetcher,job.due_at+60000);assert.equal(calls.length,1);
});
test('two devices can use same task id without accessing another recipient or status',async()=>{
  const job=payload();await put(job);await put({...job,binding_id:'binding-two'},other);
  await runScheduled(env,fetcher,job.due_at);
  assert.equal(new Set(calls.map(call=>JSON.parse(call.body).to)).size,2);
  const data=await(await api({},other,'GET')).json();assert.equal(data.items.length,1);
  assert.ok(!JSON.stringify(data).includes(secret));assert.ok(!JSON.stringify(data).includes('待辦提醒'));
});
test('overlapping cron calls claim a lease and make only one LINE request',async()=>{
  const job=payload();await put(job);
  await Promise.all([runScheduled(env,fetcher,job.due_at),runScheduled(env,fetcher,job.due_at)]);
  assert.equal(calls.length,1);
});
test('retry uses the same LINE idempotency key and consumes one monthly slot',async()=>{
  const job=payload();await put(job);
  let first=true;fetcher=async(url,init)=>{calls.push({url,...init});if(first){first=false;throw new Error('ambiguous');}return new Response('{}');};
  await runScheduled(env,fetcher,job.due_at);assert.equal(row().terminal,0);
  await runScheduled(env,fetcher,job.due_at+60000);assert.equal(row().terminal,2);
  assert.equal(calls[0].headers['X-Line-Retry-Key'],calls[1].headers['X-Line-Retry-Key']);
  assert.equal(env.DB.db.prepare('SELECT COUNT(*) AS n FROM deliveries').get().n,1);
});
test('quota and changed binding stop jobs without bypassing the shared cap',async()=>{
  env.MONTHLY_LIMIT='1';const job=payload();await put(job);await put({...job,task_id:'task-two'});
  await runScheduled(env,fetcher,job.due_at);assert.equal(calls.length,1);
  assert.equal(env.DB.db.prepare('SELECT COUNT(*) AS n FROM scheduled_reminders WHERE terminal=3').get().n,1);
  await put({...job,task_id:'task-three'});env.DB.db.prepare('UPDATE devices SET binding_id=?').run('new-binding');
  await runScheduled(env,fetcher,job.due_at);assert.equal(calls.length,1);assert.equal(row('task-three').terminal,3);
});
test('editing title or completing and reopening an already sent plan does not resend',async()=>{
  const job=payload();await put(job);await runScheduled(env,fetcher,job.due_at);
  await put({...job,revision:2,text:'更新過的名稱'});await runScheduled(env,fetcher,job.due_at+60000);assert.equal(calls.length,1);
  await put({...job,revision:3,active:false,text:'',due_at:0});
  await put({...job,revision:4});await runScheduled(env,fetcher,job.due_at+120000);assert.equal(calls.length,1);
});
test('cancel during an in-flight send remains cancelled after the old result returns',async()=>{
  const job=payload();await put(job);
  fetcher=async()=>{await put({...job,revision:2,active:false,text:'',due_at:0});return new Response('{}');};
  await runScheduled(env,fetcher,job.due_at);assert.equal(row().revision,2);assert.equal(row().terminal,1);
});
test('expired jobs are scrubbed and schema readiness is advertised without exposing secrets',async()=>{
  const job=payload();await put(job);await runScheduled(env,fetcher,job.due_at+86400001);
  assert.equal(calls.length,0);assert.equal(row().terminal,3);assert.equal(row().message,'');
  const config=await(await handle(new Request('https://relay.test/config'),env,fetcher)).json();
  assert.equal(config.scheduled_reminders,true);assert.ok(!JSON.stringify(config).includes(env.LINE_CHANNEL_ACCESS_TOKEN));
});
test('the database addition is repeatable and keeps existing Android bindings intact',async()=>{
  const before=env.DB.db.prepare('SELECT * FROM devices ORDER BY secret_hash').all();
  const sql=readFileSync(new URL('../migrations/0002_scheduled.sql',import.meta.url),'utf8');
  env.DB.db.exec(sql);env.DB.db.exec(sql);
  assert.deepEqual(env.DB.db.prepare('SELECT * FROM devices ORDER BY secret_hash').all(),before);
});
test('cloud-ready stays false until the scheduled handler has actually run recently',async()=>{
  const config=async()=> (await handle(new Request('https://relay.test/config'),env,fetcher)).json();
  assert.equal((await config()).scheduled_reminders,false);
  await runScheduled(env,fetcher);
  assert.equal((await config()).scheduled_reminders,true);
  env.DB.db.prepare("UPDATE cloud_runtime SET value=? WHERE name='cron_last_run'").run(Date.now()-300001);
  assert.equal((await config()).scheduled_reminders,false);
});
