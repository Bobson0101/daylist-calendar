import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const C=vm.runInNewContext(readFileSync(new URL('../src/core.js',import.meta.url),'utf8')+'\nDaylistCore',{Date,Error,Array,Number,JSON,Math,String,Map,Set});
const now=new Date('2026-12-10T08:00:00').getTime();
const base={title:'論文進度',note:'確認資料',day:'2026-12-10',endDay:'2026-12-13',time:'09:30',memo:false,color:C.colors[1],reminder:'',lineMinutes:-1};

test('date math crosses week, month, year and leap day without local timezone drift',()=>{
  assert.equal(C.plus('2026-12-31',1),'2027-01-01');
  assert.equal(C.plus('2028-02-28',1),'2028-02-29');
  assert.throws(()=>C.date('2026-02-29'));
  assert.throws(()=>C.localMillis('2026-12-10T24:00'));
});
test('saving preserves ranges and colors; a single-day item uses the same line mechanism',()=>{
  const state=C.fresh();C.save(state,base,'a',now);
  const single=C.save(state,{...base,title:'單日',day:'2026-12-15',endDay:'2026-12-15'},'b',now);
  assert.equal(C.includes(state.tasks[0],'2026-12-13'),true);
  assert.equal(C.includes(state.tasks[0],'2026-12-14'),false);
  const lines=C.lines(state.tasks,'2026-12-14',3);
  assert.equal(lines[1][1],true);assert.equal(lines[0][1],false);assert.equal(lines[2][1],false);
  assert.equal(single.color,C.colors[1]);
});
test('memos keep multiline content and take their first line when title is empty',()=>{
  const state=C.fresh();const memo=C.save(state,{...base,memo:true,title:'',note:'會議記錄\n第二行',lineMinutes:60,reminder:'broken',time:'broken'},'memo',now);
  assert.equal(memo.title,'會議記錄');assert.equal(memo.note,'會議記錄\n第二行');assert.equal(memo.time,'');assert.equal(memo.lineMinutes,-1);assert.equal(memo.reminder,'');
});
test('invalid titles, date ranges, sizes and reminder times do not mutate storage',()=>{
  for(const change of [{title:''},{endDay:'2026-12-09'},{note:'a'.repeat(2001)},{reminder:'2026-12-09T09:00'}]){
    const state=C.fresh();assert.throws(()=>C.save(state,{...base,...change},'bad',now));assert.equal(state.tasks.length,0);
  }
});
test('stale editor revision cannot overwrite a widget completion',()=>{
  const state=C.fresh();const task=C.save(state,base,'one',now);
  const old={...task};C.done(state,'one',true,now+1);
  assert.throws(()=>C.save(state,{...old,title:'舊表單'},'one',now+2),/已在小工具/);
  assert.equal(state.tasks[0].done,true);
  assert.equal(C.done(state,'one',true),false);
  assert.equal(state.tasks[0].revision,2);
});
test('all memos remain in widget regardless of date and reuse task capacity',()=>{
  const state=C.fresh();
  for(let i=0;i<12;i++)C.save(state,{...base,title:'待辦'+i},'task'+i,now+i);
  C.save(state,{...base,title:'永久記事',memo:true,day:'2025-01-01',endDay:'2025-01-01'},'memo',now);
  assert.equal(C.items(state,'2026-12-10').length,13);
  const first=C.page(state,'2026-12-10','large','main');assert.equal(first.list.length,5);assert.equal(first.pages,3);
  state.pages.main=2;const last=C.page(state,'2026-12-10','large','main');assert.equal(last.list.length,3);assert.equal(last.list.at(-1).id,'memo');
  state.tasks=state.tasks.filter(t=>!t.memo);state.pages.main=0;assert.equal(C.page(state,'2026-12-10','large','main').list.length,5);
});
test('cloud reminders require binding, scheduling support, start time and valid lead',()=>{
  const state=C.fresh();assert.throws(()=>C.save(state,{...base,lineMinutes:15},'line',now),/綁定/);
  state.line.bindingId='bound';assert.throws(()=>C.save(state,{...base,lineMinutes:15},'line',now),/雲端排程/);
  state.line.cloudReady=true;
  for(const change of [{time:''},{lineMinutes:525601},{lineMinutes:1.5},{time:'07:00'}])assert.throws(()=>C.save(state,{...base,lineMinutes:15,...change},'line',now));
  const task=C.save(state,{...base,lineMinutes:30},'line',now);
  assert.equal(C.schedule(state,'line').due_at,new Date('2026-12-10T09:00:00').getTime());
  assert.equal(state.pending.length,1);
  assert.equal(task.lineMinutes,30);
});
test('completion, disabling and deletion produce newer cancellation tombstones',()=>{
  const state=C.fresh();state.line.bindingId='bound';state.line.cloudReady=true;
  const task=C.save(state,{...base,lineMinutes:30},'line',now);
  C.done(state,'line',true,now+1);assert.equal(C.schedule(state,'line').active,false);assert.equal(C.schedule(state,'line').revision,2);
  C.done(state,'line',false,now+2);assert.equal(C.schedule(state,'line').active,true);
  C.remove(state,'line');assert.equal(C.schedule(state,'line').active,false);assert.equal(C.schedule(state,'line').revision,4);
  assert.throws(()=>C.save(state,{...task,revision:4},'line',now+3),/已刪除/);
  assert.equal(state.pending.length,1);
});
test('ordinary tasks and memos never queue cloud uploads when LINE is disabled',()=>{
  const state=C.fresh();C.save(state,base,'task',now);C.done(state,'task',true,now+1);C.remove(state,'task');
  assert.equal(state.pending.length,0);
});
