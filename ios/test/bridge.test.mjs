import {test} from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
const code=readFileSync(new URL('../src/bridge.js',import.meta.url),'utf8');
function bridge(){
  const timers=new Map(),errors=[];
  let next=0;
  const window={__showStartupError:message=>errors.push(message)};
  const context={window,Map,JSON,Promise,Error,setTimeout:callback=>{timers.set(++next,callback);return next;},clearTimeout:id=>timers.delete(id)};
  const b=vm.runInNewContext(code+'\nDaylistBridge',context);
  return {b,context,timers,errors,window};
}
test('a save payload travels through the actual JSON polling bridge and receives confirmation',async()=>{
  const p=bridge();const result=p.b.send({type:'save',task:{id:'one',title:'測試',note:'第一行\n第二行'}});
  const raw=vm.runInNewContext('JSON.stringify(window.__queue ? (window.__queue.shift() || null) : null)',p.context);
  const request=JSON.parse(raw);assert.equal(request.task.note,'第一行\n第二行');
  p.window.__receive({id:request.requestId,ok:true,result:{id:'one',message:'已儲存'}});
  assert.equal((await result).message,'已儲存');assert.equal(p.timers.size,0);
});
test('changing a form after send cannot mutate the request already queued for persistence',async()=>{
  const p=bridge();const task={title:'原始標題'};const result=p.b.send({type:'save',task});task.title='之後輸入';
  const request=p.window.__queue.shift();assert.equal(request.task.title,'原始標題');
  p.b.receive({id:request.requestId,ok:true,result:{}});await result;
});
test('no native reply produces an explicit timeout error instead of leaving save pending forever',async()=>{
  const p=bridge();const result=p.b.send({type:'save',task:{}});
  [...p.timers.values()][0]();
  await assert.rejects(result,/未收到儲存確認/);
});
test('a rendering error cannot swallow an already successful save acknowledgement',async()=>{
  const p=bridge();p.b.onState(()=>{throw new Error('渲染錯誤');});const result=p.b.send({type:'save',task:{}});
  const request=p.window.__queue.shift();p.b.receive({id:request.requestId,ok:true,result:{message:'已儲存'},state:{tasks:[]}});
  assert.equal((await result).message,'已儲存');assert.deepEqual(p.errors,['渲染錯誤']);
});
test('validation failures clear pending timers and return the actual storage error',async()=>{
  const p=bridge();const result=p.b.send({type:'save',task:{}});const request=p.window.__queue.shift();
  p.b.receive({id:request.requestId,ok:false,error:'請輸入待辦名稱。'});
  await assert.rejects(result,/請輸入待辦名稱/);assert.equal(p.timers.size,0);
});
