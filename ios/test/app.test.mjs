import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
const core=readFileSync(new URL('../src/core.js',import.meta.url),'utf8');
const runtime=readFileSync(new URL('../src/runtime.js',import.meta.url),'utf8');
const C=vm.runInNewContext(core+'\nDaylistCore',{Date,Error,Array,Number,JSON,Math,String});
const tomorrow=C.plus(C.dayString(new Date()),1);
const task={id:'app-task',revision:0,title:'iPhone 待辦',note:'內容',day:tomorrow,endDay:tomorrow,time:'09:30',memo:false,color:C.colors[0],reminder:tomorrow+'T09:00',lineMinutes:-1};

async function run(inputs,{offline=false,initialState=null,emptyPolls=0,cloudReady=true,storedCredential=null}={}){
  const files=new Map(),keychain=new Map(),requests=[],replies=[],boot=[],notifies=[],jobs=new Map();
  if(initialState)files.set('/docs/BobsonDaylist/state-v1.json',JSON.stringify(initialState));
  if(storedCredential){
    files.set('/docs/BobsonDaylist/installation-id.txt','existing-installation');
    keychain.set('bobson.daylist.ios.device.v1.existing-installation',storedCredential);
  }
  const lifecycle=[],loaded=[],updates=[];
  let presented=false;
  let close;
  const ended=new Promise(resolve=>close=resolve);
  class WV{
    async loadHTML(html){
      assert.ok(html.includes('自訂測試 HTML'));loaded.push(html);lifecycle.push('load');
      const match=html.match(/<script id="daylist-data" type="application\/json">([\s\S]*?)<\/script>/);
      assert.ok(match);boot.push(JSON.parse(match[1]));
    }
    present(){presented=true;lifecycle.push('present');return ended;}
    async evaluateJavaScript(code,useCallback){
      assert.equal(presented,true,'evaluateJavaScript must never run before the WebView is presented');
      assert.equal(useCallback,false,'startup must not leave a WebView callback waiting for a future tap');
      if(code.startsWith('JSON.stringify(window.__queue')){
        lifecycle.push('poll');
        if(emptyPolls-- >0)return 'null';
        if(inputs.length)return JSON.stringify({...inputs.shift(),requestId:replies.length+1});
        close();return 'null';
      }
      if(code.includes('window.__receive(')){
        const message=JSON.parse(code.slice(code.indexOf('window.__receive(')+'window.__receive('.length,code.lastIndexOf(');')));
        if(message.id){replies.push(message);lifecycle.push('reply:'+message.id);}else updates.push(message);
        return 'ok';
      }
      throw new Error('unexpected WebView evaluation');
    }
  }
  class Notify{
    static async removePending(ids){notifies.push({remove:ids});lifecycle.push('notification');}
    static async removeDelivered(){}
    setTriggerDate(date){this.date=date;}
    async schedule(){notifies.push({schedule:this.identifier,date:this.date});lifecycle.push('scheduled');}
  }
  class Req{
    constructor(url){this.url=url;this.response={statusCode:200};}
    get headers(){return {...this.savedHeaders};}
    set headers(value){this.savedHeaders={...value};}
    async loadString(){
      const body=JSON.parse(this.body||'{}');requests.push({url:this.url,method:this.method,body,headers:this.headers});
      lifecycle.push('http:'+this.method);
      if(offline)throw new Error('offline');
      if(this.url.endsWith('/config'))return JSON.stringify({ready:true,scheduled_reminders:cloudReady,friend_url:'https://line.me/R/ti/p/%40test'});
      if(this.headers.Authorization!=='Bearer '+[...keychain.values()][0]){
        this.response.statusCode=401;
        return JSON.stringify({message:'裝置連線資料無效，請重新綁定。'});
      }
      if(this.url.endsWith('/pair'))return JSON.stringify({code:'ABCD-EFGH-JKLM',friend_url:'https://line.me/R/ti/p/%40test'});
      if(this.url.endsWith('/status'))return JSON.stringify({bound:true,binding_id:'bound',friend_url:'https://line.me/R/ti/p/%40test'});
      if(this.url.endsWith('/reminders')&&this.method==='PUT'){jobs.set(body.task_id,{task_id:body.task_id,revision:body.revision,terminal:body.active?0:1,last_error:''});return JSON.stringify({ok:true,terminal:body.active?0:1});}
      if(this.url.endsWith('/reminders'))return JSON.stringify({items:[...jobs.values()]});
      return JSON.stringify({ok:true,message:'已接受'});
    }
  }
  const context={Date,Error,Array,Number,JSON,Math,String,Map,Set,console,RegExp,
    DAYLIST_VERSION:'1.0.3',DAYLIST_HTML:'自訂測試 HTML<script id="daylist-data" type="application/json">null</script>',config:{runsInWidget:false},args:{queryParameters:{}},WebView:WV,
    FileManager:{local:()=>({documentsDirectory:()=>'/docs',joinPath:(a,b)=>a+'/'+b,fileExists:path=>files.has(path),createDirectory(){},readString:path=>files.get(path),writeString:(path,text)=>files.set(path,text)})},
    Keychain:{contains:key=>keychain.has(key),get:key=>keychain.get(key),set:(key,value)=>keychain.set(key,value)},UUID:{string:()=>crypto.randomUUID()},URLScheme:{forRunningScript:()=> 'scriptable:///run?scriptName=Daylist_iOS'},Request:Req,Notification:Notify,
    Timer:{schedule(ms,repeats,callback){assert.equal(repeats,false);const handle=setTimeout(callback,0);return {invalidate(){clearTimeout(handle);}};}},
    Script:{complete(){}},Safari:{open(){}},Pasteboard:{copyString(){}},ShareSheet:{async present(){}},Alert:class{addAction(){}async presentAlert(){throw new Error(this.message);}}};
  await vm.runInNewContext('(async()=>{'+core+'\n'+runtime+'})()',context);
  return {files,keychain,requests,replies,boot,notifies,lifecycle,loaded,updates,state:files.has('/docs/BobsonDaylist/state-v1.json')?JSON.parse(files.get('/docs/BobsonDaylist/state-v1.json')):C.fresh()};
}

test('the app bridge saves multiline content, schedules local notification and cancels on complete',async()=>{
  const result=await run([{type:'save',task:{...task}},{type:'done',id:task.id,done:true}]);
  assert.equal(result.replies.length,2);assert.ok(result.replies.every(reply=>reply.ok));
  assert.equal(result.state.tasks[0].done,true);assert.equal(result.state.tasks[0].note,'內容');
  assert.ok(result.notifies.some(n=>n.schedule==='bobson.daylist.app-task'));
  assert.equal(result.notifies.filter(n=>n.remove?.includes('bobson.daylist.app-task')).length,2);
});
test('binding and cloud scheduling keep per-device credential outside files and WebView state',async()=>{
  const result=await run([{type:'pair'},{type:'check'},{type:'save',task:{...task,lineMinutes:30}},{type:'done',id:task.id,done:true}]);
  assert.ok(result.replies.every(reply=>reply.ok));assert.equal(result.state.line.bindingId,'bound');
  const saved=result.requests.filter(request=>request.method==='PUT');assert.equal(saved.length,2);assert.equal(saved[0].body.active,true);assert.equal(saved[1].body.active,false);
  const secret=[...result.keychain.values()][0];assert.equal(secret.length,64);
  assert.ok(!JSON.stringify([...result.files.values()]).includes(secret));assert.ok(!JSON.stringify(result.replies).includes(secret));assert.ok(!JSON.stringify(result.boot).includes(secret));
  assert.ok(result.requests.filter(request=>!request.url.endsWith('/config')).every(request=>request.headers.Authorization==='Bearer '+secret));
});
test('public config sends no device credential while protected requests include the full header dictionary',async()=>{
  const result=await run([{type:'pair'},{type:'check'},{type:'test'},{type:'unbind'}]);
  assert.ok(result.replies.every(reply=>reply.ok));
  const secret=[...result.keychain.values()][0];
  const publicRequests=result.requests.filter(request=>request.url.endsWith('/config'));
  assert.equal(publicRequests.length,2);
  assert.ok(publicRequests.every(request=>request.headers.Authorization===undefined));
  assert.ok(result.requests.every(request=>request.headers['Content-Type']==='application/json'));
  const protectedRequests=result.requests.filter(request=>!request.url.endsWith('/config'));
  assert.ok(['/pair','/status','/push','/unbind'].every(path=>protectedRequests.some(request=>request.url.endsWith(path))));
  assert.ok(protectedRequests.every(request=>request.headers.Authorization==='Bearer '+secret));
});
test('pairing and a manual LINE test work before Cron is ready and preserve existing data and credential',async()=>{
  const state=C.fresh();C.save(state,{...task,reminder:''},task.id);
  const before=JSON.stringify(state.tasks);
  const storedCredential='d'.repeat(64);
  const result=await run([{type:'pair'},{type:'check'},{type:'test'}],{initialState:state,cloudReady:false,storedCredential});
  assert.ok(result.replies.every(reply=>reply.ok));
  assert.match(result.replies[0].result.code,/^綁定 /);
  assert.equal(result.state.line.bindingId,'bound');
  assert.equal(result.state.line.cloudReady,false);
  assert.equal(JSON.stringify(result.state.tasks),before);
  assert.deepEqual([...result.keychain.values()],[storedCredential]);
  assert.equal(result.requests.some(request=>request.url.endsWith('/reminders')),false);
  assert.ok(result.requests.some(request=>request.url.endsWith('/push')));
});
test('validation errors leave data intact and return a visible bridge error',async()=>{
  const result=await run([{type:'save',task:{...task,title:''}},{type:'save',task:{...task}}]);
  assert.equal(result.replies[0].ok,false);assert.match(result.replies[0].error,/名稱/);assert.equal(result.replies[1].ok,true);assert.equal(result.state.tasks.length,1);
});
test('stale app editor cannot overwrite a newer completion',async()=>{
  const result=await run([{type:'save',task:{...task}},{type:'done',id:task.id,done:true},{type:'save',task:{...task,revision:1,title:'過期表單'}}]);
  assert.equal(result.replies[2].ok,false);assert.equal(result.state.tasks[0].done,true);assert.equal(result.state.tasks[0].title,task.title);
});
test('startup embeds data in HTML and presents before any JavaScript evaluation',async()=>{
  const state=C.fresh();C.save(state,{...task},task.id);
  const result=await run([],{initialState:state});
  assert.deepEqual(result.lifecycle.slice(0,2),['load','present']);
  assert.equal(result.boot[0].tasks[0].title,task.title);
  assert.deepEqual(result.state,JSON.parse(JSON.stringify(state)));
  assert.equal(result.requests.length,0);
});
test('idle WebView polls stay alive until a user action and always return JSON strings',async()=>{
  const result=await run([{type:'save',task:{...task}}],{emptyPolls:3});
  assert.ok(result.lifecycle.filter(value=>value==='poll').length>=5);
  assert.equal(result.replies[0].ok,true);
  assert.equal(result.state.tasks.length,1);
});
test('startup payload escapes HTML terminators while preserving the original memo',async()=>{
  const state=C.fresh();const note='</script><script>alert("測試")</script>&記事';
  C.save(state,{...task,memo:true,note},task.id);
  const result=await run([],{initialState:state});
  assert.equal(result.loaded[0].includes('</script><script>alert'),false);
  assert.equal(result.loaded[0].includes('\\u003c'),true);
  assert.equal(result.boot[0].tasks[0].note,note);
});
test('ordinary save acknowledges local persistence without asking notification APIs or the network',async()=>{
  const result=await run([{type:'save',task:{...task,reminder:''}}]);
  assert.equal(result.replies[0].ok,true);assert.equal(result.replies[0].state.tasks[0].title,task.title);
  assert.equal(result.notifies.length,0);assert.equal(result.requests.length,0);
});
test('save acknowledges before notification work and LINE upload, then publishes their status',async()=>{
  const state=C.fresh();state.line.bindingId='bound';state.line.cloudReady=true;
  const result=await run([{type:'save',task:{...task,lineMinutes:30}}],{initialState:state});
  assert.ok(result.lifecycle.indexOf('reply:1')<result.lifecycle.indexOf('http:PUT'));
  assert.ok(result.lifecycle.indexOf('reply:1')<result.lifecycle.indexOf('notification'));
  assert.equal(result.replies[0].state.tasks.length,1);
  assert.equal(result.state.pending.length,0);
  assert.equal(result.state.notificationJobs.length,0);
  assert.equal(result.state.tasks[0].notificationScheduled,true);
});
