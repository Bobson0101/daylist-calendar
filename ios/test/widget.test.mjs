import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
const core=readFileSync(new URL('../src/core.js',import.meta.url),'utf8');
const runtime=readFileSync(new URL('../src/runtime.js',import.meta.url),'utf8');
const C=vm.runInNewContext(core+'\nDaylistCore',{Date,Error,Array,Number,JSON,Math,String});

async function run({state=C.fresh(),action=null,family='large',offline=false,notificationFailure=false,oldVersion=false,scriptURL='scriptable:///run?scriptName=Daylist_iOS'}={}){
  const files=new Map([['/docs/BobsonDaylist/state-v1.json',JSON.stringify(state)]]),calls=[],texts=[],actions=[],notifications=[];
  let launched=0,widget=null;
  class Stack{
    constructor(){this.children=[];if(oldVersion)this.setAction=undefined;}
    addStack(){const child=new Stack();this.children.push(child);return child;}
    addText(value){texts.push(value);return {};}
    addImage(){return {};}
    addSpacer(){}setPadding(){}centerAlignContent(){}layoutHorizontally(){}layoutVertically(){}
    setAction(title,options){actions.push({title,...options});}
    addButton(title,options){actions.push({title,...options});}
  }
  class Notify{
    static async removePending(ids){notifications.push({remove:ids});if(notificationFailure)throw new Error('denied');}
    static async removeDelivered(){}
    setTriggerDate(date){this.date=date;}
    async schedule(){notifications.push({scheduled:this.identifier});}
  }
  class Req{
    constructor(url){this.url=url;this.response={statusCode:200};}
    async loadString(){calls.push({url:this.url,method:this.method,body:JSON.parse(this.body||'{}'),headers:this.headers});if(offline)throw new Error('offline');return JSON.stringify({ok:true,terminal:JSON.parse(this.body||'{}').active?0:1});}
  }
  const context={Date,Error,Array,Number,JSON,Math,String,Map,Set,RegExp,console,
    DAYLIST_VERSION:'1.0.0',DAYLIST_HTML:'',FileManager:{local:()=>({documentsDirectory:()=>'/docs',joinPath:(a,b)=>a+'/'+b,fileExists:path=>files.has(path),createDirectory(){},readString:path=>files.get(path),writeString:(path,text)=>files.set(path,text)})},
    Keychain:{contains:()=>true,get:()=> 'a'.repeat(64)},UUID:{string:()=>crypto.randomUUID()},URLScheme:{forRunningScript:()=>scriptURL},
    Request:Req,Notification:Notify,ListWidget:Stack,Size:class{constructor(w,h){this.width=w;this.height=h;}},Color:class{},Font:{semiboldSystemFont:()=>0,systemFont:()=>0},SFSymbol:{named:()=>({image:{}})},Script:{setWidget:value=>widget=value,complete(){}},
    config:{runsInWidget:true,widgetFamily:family},args:{widgetAction:action},WebView:class{constructor(){launched++;throw new Error('must not launch app');}},Alert:class{},Safari:{open(){launched++;}},Pasteboard:{},ShareSheet:{}};
  await vm.runInNewContext('(async()=>{'+core+'\n'+runtime+'})()',context);
  return {state:JSON.parse(files.get('/docs/BobsonDaylist/state-v1.json')),calls,texts,actions,notifications,launched,widget};
}
function seed(count=8,memo=false){const state=C.fresh(),day=C.dayString(new Date());for(let index=0;index<count;index++)C.save(state,{title:'待辦'+index,note:'',memo:false,day,endDay:day,time:'',color:C.colors[index%6],lineMinutes:-1,reminder:''},'task'+index);if(memo)C.save(state,{title:'永久記事',note:'持續保留',memo:true,day:'2024-01-01',endDay:'2024-01-01'},'memo');return state;}

test('large widget fills all five rows with tasks when there are no memos',async()=>{
  const result=await run({state:seed()});assert.equal(result.texts.filter(t=>/^待辦\d/.test(t)).length,5);assert.ok(result.texts.includes('1/2 · 共 8 項'));assert.equal(result.launched,0);
});
test('widget completion cancels local and cloud reminders without launching any app',async()=>{
  const state=seed(1);state.line.bindingId='binding';state.line.cloudReady=true;state.tasks[0].lineMinutes=15;state.tasks[0].time='23:30';
  state.tasks[0].reminder=C.plus(C.dayString(new Date()),1)+'T09:00';
  const result=await run({state,action:{id:'done/task0/1'}});
  assert.equal(result.state.tasks[0].done,true);assert.equal(result.launched,0);assert.equal(result.calls.length,1);assert.equal(result.calls[0].body.active,false);
  assert.ok(result.notifications.some(n=>n.remove.includes('bobson.daylist.task0')));assert.equal(result.state.pending.length,0);
});
test('offline completion remains checked and records cancellation waiting for sync',async()=>{
  const state=seed(1);state.line.bindingId='bound';state.line.cloudReady=true;state.tasks[0].lineMinutes=15;
  const result=await run({state,action:{id:'done/task0/1'},offline:true});
  assert.equal(result.state.tasks[0].done,true);assert.equal(result.state.pending.length,1);assert.match(result.state.syncError,/無法連線/);assert.equal(result.launched,0);
});
test('notification permission failure still allows cloud cancellation to sync',async()=>{
  const state=seed(1);state.line.bindingId='bound';state.line.cloudReady=true;state.tasks[0].lineMinutes=15;
  state.tasks[0].reminder=C.plus(C.dayString(new Date()),1)+'T09:00';
  const result=await run({state,action:{id:'done/task0/1'},notificationFailure:true});
  assert.equal(result.state.tasks[0].done,true);assert.equal(result.calls[0].body.active,false);assert.equal(result.state.pending.length,0);
});
test('widget pages reach every task and persistent memo through in-place actions',async()=>{
  const state=seed(8,true);const result=await run({state,action:{id:'page/1'}});
  assert.ok(result.texts.includes('記事 · 永久記事'));assert.ok(result.texts.includes('2/2 · 共 9 項'));assert.equal(result.launched,0);
});
test('an obsolete Scriptable build gives an update prompt instead of silently opening on completion',async()=>{
  const result=await run({state:seed(1),oldVersion:true});
  assert.equal(result.launched,0);assert.ok(result.widget);assert.ok(result.texts.includes('請點開檢查或更新 Scriptable'));
});
test('memo links preserve routing for path-style Scriptable run URLs',async()=>{
  const result=await run({state:seed(0,true),scriptURL:'scriptable:///run/Daylist_iOS'});
  const urls=[];
  function visit(node){if(node.url)urls.push(node.url);for(const child of node.children)visit(child);}
  visit(result.widget);
  assert.ok(urls.includes('scriptable:///run/Daylist_iOS?memo=memo'));
});
