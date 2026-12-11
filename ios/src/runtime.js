const C = DaylistCore;
const fm = FileManager.local();
const directory = fm.joinPath(fm.documentsDirectory(),'BobsonDaylist');
if (!fm.fileExists(directory)) fm.createDirectory(directory,true);
const statePath = fm.joinPath(directory,'state-v1.json');
const backupPath = fm.joinPath(directory,'state-v1.backup.json');
const installPath = fm.joinPath(directory,'installation-id.txt');
if (!fm.fileExists(installPath)) fm.writeString(installPath,UUID.string());
const keyName = 'bobson.daylist.ios.device.v1.'+fm.readString(installPath);
const runURL = URLScheme.forRunningScript();
const itemURL = (kind,id) => runURL+(runURL.includes('?')?'&':'?')+kind+'='+encodeURIComponent(id);

function readState() {
  if (!fm.fileExists(statePath)) return C.fresh();
  let state;
  try { state=JSON.parse(fm.readString(statePath)); }
  catch {
    if (!fm.fileExists(backupPath)) throw new Error('資料檔無法讀取，請保留 Scriptable 資料並聯絡管理者。');
    state=JSON.parse(fm.readString(backupPath));
    state.syncError='已讀取上一次備份，請確認最近新增的內容。';
  }
  if (state.schema!==1 || !Array.isArray(state.tasks) || !Array.isArray(state.deleted)) throw new Error('資料格式不符，請保留資料並更新日常清單。');
  if(!Array.isArray(state.notificationJobs))state.notificationJobs=[];
  return state;
}

function writeState(state) {
  if (fm.fileExists(statePath)) {
    const old=fm.readString(statePath);
    try { JSON.parse(old); fm.writeString(backupPath,old); } catch {}
  }
  fm.writeString(statePath,JSON.stringify(state));
}

function secret() {
  if (!Keychain.contains(keyName)) Keychain.set(keyName,(UUID.string()+UUID.string()).replaceAll('-',''));
  return Keychain.get(keyName);
}

async function api(path,method='GET',body=null,authenticated=true) {
  const request=new Request(C.defaultURL+path);
  request.method=method;
  request.timeoutInterval=7;
  const headers={'Content-Type':'application/json'};
  if (authenticated) headers.Authorization='Bearer '+secret();
  request.headers=headers;
  if (body!==null) request.body=JSON.stringify(body);
  let data;
  try { data=JSON.parse(await request.loadString()); }
  catch { throw new Error('暫時無法連線，已保存手機資料。請連網後再試。'); }
  if (request.response.statusCode<200 || request.response.statusCode>=300) throw new Error(data.message || '服務暫時無法使用。');
  return data;
}

async function flush(limit=100) {
  let state=readState();
  if (!state.line.bindingId || !state.line.cloudReady || !state.pending.length) return;
  const ordered=state.pending.slice().sort((a,b)=>Number(C.schedule(state,a)?.active)-Number(C.schedule(state,b)?.active));
  for (const id of ordered.slice(0,limit)) {
    state=readState();
    const body=C.schedule(state,id);
    if (!body) continue;
    try {
      const result=await api('/reminders','PUT',body);
      const latest=readState();
      const current=C.schedule(latest,id);
      if (current && current.revision===body.revision) {
        latest.pending=latest.pending.filter(value=>value!==id);
        const task=latest.tasks.find(value=>value.id===id);
        if (task) { task.lineStatus=result.terminal===2?'已提交 LINE':result.terminal===3?'LINE 未送出，請重新整理查看原因':body.active?'雲端已排程':'已取消'; task.lineError=''; }
      }
      latest.syncError=''; writeState(latest);
    } catch (error) {
      const latest=readState();
      latest.syncError=error.message;
      writeState(latest);
      break;
    }
  }
}

function queueNotification(state,id,previous,current) {
  if(previous?.reminder || previous?.notificationScheduled || current?.reminder || state.notificationJobs.includes(id)) {
    if(!state.notificationJobs.includes(id))state.notificationJobs.push(id);
    if(current)current.notificationPending=true;
  }
}

async function applyNotification(id) {
  const state=readState();
  const task=state.tasks.find(value=>value.id===id);
  const revision=task?.revision || 0;
  if(!state.notificationJobs.includes(id) && !task?.reminder && !task?.notificationScheduled)return {skip:true,revision};
  const identifier='bobson.daylist.'+id;
  await Notification.removePending([identifier]);
  if (!task || task.memo || task.done || !task.reminder) {
    await Notification.removeDelivered([identifier]);
    return {scheduled:false,revision};
  }
  const timestamp=C.localMillis(task.reminder);
  if (timestamp<=Date.now()) return {scheduled:false,revision};
  const n=new Notification();
  n.identifier=identifier;
  n.title='日常清單 · '+task.title;
  n.body=task.note || C.range(task)+(task.time?' '+task.time:'');
  n.threadIdentifier='bobson.daylist';
  n.openURL=itemURL('task',id);
  n.sound='default';
  n.setTriggerDate(new Date(timestamp));
  await n.schedule();
  return {scheduled:true,revision};
}

async function localNotification(id) {
  try {
    const result=await applyNotification(id);
    if(result.skip)return;
    const state=readState();
    const task=state.tasks.find(value=>value.id===id);
    if((task?.revision || 0)===result.revision){
      state.notificationJobs=state.notificationJobs.filter(value=>value!==id);
      if(task){task.notificationPending=false;task.notificationScheduled=result.scheduled;task.notificationError='';}
      if(!state.notificationJobs.length)state.notificationError='';
      writeState(state);
    }
  }
  catch {
    const state=readState();
    if(!state.notificationJobs.includes(id))state.notificationJobs.push(id);
    state.notificationError='通知設定未完成，請檢查 Scriptable 通知權限後重新整理。';
    const task=state.tasks.find(value=>value.id===id);
    if(task){task.notificationPending=true;task.notificationError=state.notificationError;}
    writeState(state);
  }
}

function publicState(state) {
  return {tasks:state.tasks,line:state.line,pending:state.pending.length,notificationPending:state.notificationJobs.length,syncError:state.syncError,notificationError:state.notificationError || '',today:C.dayString(new Date()),version:DAYLIST_VERSION};
}

async function checkLine() {
  const config=await api('/config','GET',null,false);
  const status=await api('/status');
  const state=readState();
  const previous=state.line.bindingId;
  state.line.bindingId=status.bound?status.binding_id:'';
  state.line.friendURL=status.friend_url || config.friend_url || '';
  state.line.cloudReady=!!config.scheduled_reminders;
  if (previous && previous!==state.line.bindingId) {
    for (const task of state.tasks) if (task.lineMinutes>=0) {
      task.lineMinutes=-1; task.revision++; C.queue(state,task.id);
    }
  }
  writeState(state);
  if (status.bound) {
    await flush();
    if (state.line.cloudReady) {
      const jobs=await api('/reminders');
      const latest=readState();
      for (const job of jobs.items || []) {
        const task=latest.tasks.find(value=>value.id===job.task_id && value.revision===job.revision);
        if (task) task.lineStatus=job.terminal===2?'LINE 已提交':job.terminal===3?'LINE 未送出：'+job.last_error:job.terminal===1?'LINE 已取消':'雲端已排程';
      }
      writeState(latest);
    }
  }
  return {message:status.bound?'已完成綁定。'+(config.scheduled_reminders?'可以傳送測試提醒。':'管理者還需更新服務，才可使用 iPhone 雲端排程。'):'尚未綁定。請到 LINE 送出完整綁定訊息，再回來檢查。'};
}

async function action(input) {
  const state=readState();
  if (input.type==='save') {
    const id=input.task.id || UUID.string().toLowerCase();
    const previous=state.tasks.find(value=>value.id===id);
    const saved=C.save(state,input.task,id);
    queueNotification(state,id,previous,saved);
    writeState(state);
    return {id,message:state.pending.length || state.notificationJobs.length?'已儲存到手機，提醒處理中。':'已儲存'};
  }
  if (input.type==='done') {
    const previous=state.tasks.find(value=>value.id===input.id);
    C.done(state,input.id,!!input.done);
    queueNotification(state,input.id,previous,state.tasks.find(value=>value.id===input.id));
    writeState(state);
    return {message:'已更新到手機'};
  }
  if (input.type==='delete') {
    const previous=state.tasks.find(value=>value.id===input.id);
    C.remove(state,input.id);queueNotification(state,input.id,previous,null);writeState(state);
    return {message:'已刪除'};
  }
  if (input.type==='pair') {
    const config=await api('/config','GET',null,false);
    const result=await api('/pair','POST',{});
    const latest=readState();
    latest.line.cloudReady=!!config.scheduled_reminders;
    latest.line.friendURL=result.friend_url || config.friend_url || '';
    writeState(latest);
    return {code:'綁定 '+result.code,message:'請複製完整訊息，在 LINE 官方帳號聊天室貼上並傳送。'};
  }
  if (input.type==='check') return checkLine();
  if (input.type==='test') {
    if (!state.line.bindingId) throw new Error('請先完成 LINE 綁定。');
    return api('/push','POST',{binding_id:state.line.bindingId,text:'日常清單 iPhone 測試：這支手機已綁定到你的 LINE。',retry_key:UUID.string().toLowerCase()});
  }
  if (input.type==='friend') {
    if (!/^https:\/\/(line\.me|lin\.ee)\//.test(state.line.friendURL)) throw new Error('請先產生綁定碼或檢查綁定，以取得好友連結。');
    Safari.open(state.line.friendURL); return {};
  }
  if (input.type==='copy') {
    const value=input.kind==='url'?C.defaultURL:String(input.value || '');
    if (input.kind!=='url' && !/^綁定 [A-Z2-9]{4}(-[A-Z2-9]{4}){2}$/.test(value)) throw new Error('請先產生綁定碼。');
    Pasteboard.copyString(value); return {message:'已複製'};
  }
  if (input.type==='unbind') {
    await api('/unbind','POST',{});
    const latest=readState();
    latest.line.bindingId=''; latest.line.cloudReady=false;
    for (const task of latest.tasks) if (task.lineMinutes>=0) { task.lineMinutes=-1; task.revision++; C.queue(latest,task.id); }
    writeState(latest); return {message:'已解除本機綁定並停止本機 LINE 排程。'};
  }
  if (input.type==='sync') {
    if (state.line.bindingId) await checkLine();
    for (const id of readState().notificationJobs)await localNotification(id);
    for (const task of readState().tasks) if (task.reminder && !task.done) await localNotification(task.id);
    return {message:readState().pending.length?'還有 LINE 變更待同步，請保持連網後再試。':'已重新整理'};
  }
  if (input.type==='backup') {
    const path=fm.joinPath(directory,'Daylist-backup-'+C.dayString(new Date())+'.json');
    fm.writeString(path,JSON.stringify({schema:1,tasks:state.tasks},null,2));
    await ShareSheet.present([path]); return {message:'備份不包含 LINE 綁定憑證。'};
  }
  if (input.type==='close') return {close:true};
  throw new Error('不支援的操作，請更新日常清單。');
}

function tint(hex) { return new Color(hex.replace('#','')); }
function light(hex) {
  const value=hex.replace('#','');
  return '#'+[0,2,4].map(offset=>Math.round(parseInt(value.slice(offset,offset+2),16)*0.12+255*0.88).toString(16).padStart(2,'0')).join('');
}
function widgetText(stack,value,size,color,bold=false) {
  const view=stack.addText(value);
  view.font=bold?Font.semiboldSystemFont(size):Font.systemFont(size);
  view.textColor=tint(color);
  view.lineLimit=1;
  view.minimumScaleFactor=0.8;
  return view;
}

async function widget() {
  const family=config.widgetFamily || 'large';
  const key=family+':'+String(args.widgetParameter || 'main').slice(0,40);
  let state=readState();
  const trigger=args.widgetAction;
  if (trigger?.id?.startsWith('done/')) {
    const [,id,value]=trigger.id.split('/');
    C.done(state,id,value==='1'); writeState(state);
    await localNotification(id); await flush(1);
  } else if (trigger?.id?.startsWith('page/')) {
    state.pages[key]=Math.max(0,Number(trigger.id.split('/')[1])||0); writeState(state);
  } else if (trigger?.id==='sync') await flush(2);
  state=readState();
  const today=C.dayString(new Date());
  const page=C.page(state,today,family,key);
  const w=new ListWidget();
  w.backgroundColor=tint('#F5F7F3');
  w.setPadding(12,12,12,12);
  w.url=runURL;
  w.refreshAfterDate=new Date(Date.now()+15*60000);
  const head=w.addStack(); head.centerAlignContent();
  if (typeof head.setAction!=='function') throw new Error('請更新 Scriptable 至 1.8.5 或更新版本。');
  widgetText(head,'日常清單',15,'#20372C',true);
  head.addSpacer();
  widgetText(head,`${new Date().getMonth()+1}/${new Date().getDate()}`,11,'#718176');
  const compact=family==='small' || family==='medium';
  w.addSpacer(compact?6:10);
  if (!page.list.length) {
    widgetText(w,'今天還沒有安排',14,'#718176');
    w.addSpacer(4); widgetText(w,'點開新增待辦或記事',11,'#718176');
  }
  for (const task of page.list) {
    const card=w.addStack(); card.layoutHorizontally(); card.centerAlignContent();
    card.setPadding(compact?4:7,8,compact?4:7,8);
    card.backgroundColor=tint(light(task.color)); card.cornerRadius=10;
    const stripe=card.addStack(); stripe.size=new Size(3,compact?18:30); stripe.backgroundColor=tint(task.color); stripe.cornerRadius=1.5;
    card.addSpacer(7);
    if (!task.memo) {
      const symbol=SFSymbol.named(task.done?'checkmark.square.fill':'square');
      const image=card.addImage(symbol.image); image.imageSize=new Size(18,18); image.tintColor=tint(task.color);
      card.addSpacer(6);
      if (typeof card.setAction==='function') card.setAction(task.done?'恢復待辦':'標示完成',{id:'done/'+task.id+'/'+(task.done?'0':'1')});
    } else card.url=itemURL('memo',task.id);
    const text=card.addStack(); text.layoutVertically();
    widgetText(text,(task.memo?'記事 · ':'')+task.title,compact?12:14,task.done?'#718176':'#20372C',!task.done);
    if (!compact) {
      text.addSpacer(3);
      widgetText(text,task.memo?(task.note || '點開繼續寫'):(task.time || '全天')+(task.day!==task.endDay?' · '+C.range(task):''),11,'#718176');
    }
    w.addSpacer(compact?4:6);
  }
  w.addSpacer();
  const footer=w.addStack(); footer.centerAlignContent();
  if (page.pages>1 && typeof footer.setAction==='function') {
    const previous=footer.addStack(); widgetText(previous,'‹',18,'#256B55',true);
    previous.setPadding(0,7,0,7);
    previous.setAction('上一頁',{id:'page/'+((page.index+page.pages-1)%page.pages)});
    footer.addSpacer(); widgetText(footer,`${page.index+1}/${page.pages} · 共 ${page.total} 項`,10,'#718176'); footer.addSpacer();
    const next=footer.addStack(); widgetText(next,'›',18,'#256B55',true);
    next.setPadding(0,7,0,7); next.setAction('下一頁',{id:'page/'+((page.index+1)%page.pages)});
  } else widgetText(footer,state.syncError?'LINE 變更待同步':'待辦與記事本',10,state.syncError?'#A4463B':'#718176');
  if (typeof footer.addButton==='function') { footer.addSpacer(5); footer.addButton('↻',{id:'sync'}); }
  Script.setWidget(w);
}

async function app() {
  const wv=new WebView();
  const boot={...publicState(readState()),open:args.queryParameters?.memo || args.queryParameters?.task || ''};
  const marker='<script id="daylist-data" type="application/json">null</script>';
  if(!DAYLIST_HTML.includes(marker))throw new Error('腳本缺少啟動資料區塊，請重新匯入完整新版腳本。');
  const initial=JSON.stringify(boot).replaceAll('<','\\u003c').replaceAll('&','\\u0026');
  await wv.loadHTML(DAYLIST_HTML.replace(marker,'<script id="daylist-data" type="application/json">'+initial+'</script>'));
  let closed=false;
  let timer=null;
  let firstPoll=true;
  let resumed=false;
  let effects=Promise.resolve();
  let evaluations=Promise.resolve();
  function evaluate(code){
    const current=evaluations.then(()=>closed?null:wv.evaluateJavaScript(code,false));
    evaluations=current.catch(()=>{});
    return current;
  }
  function queueEffects(){
    effects=effects.then(async()=>{
      const before=readState();
      if(!before.pending.length && !before.notificationJobs.length)return;
      await flush(3);
      for(const id of readState().notificationJobs)await localNotification(id);
      if(!closed)await evaluate('if(typeof window.__receive==="function"){window.__receive('+JSON.stringify({id:0,ok:true,state:publicState(readState())})+');} "ok"');
    }).catch(error=>{
      const state=readState();state.notificationError=error.message || '提醒設定未完成，請重新整理。';writeState(state);
    });
  }
  const ended=wv.present(true).then(()=>{closed=true;return null;});
  try {
    while (!closed) {
      await Promise.race([ended,new Promise(resolve=>{timer=Timer.schedule(firstPoll?600:200,false,()=>{firstPoll=false;timer=null;resolve();});})]);
      if(closed)break;
      let input;
      try {
        const raw=await evaluate('JSON.stringify(window.__queue ? (window.__queue.shift() || null) : null)');
        input=typeof raw==='string'?JSON.parse(raw):raw;
      } catch(error) { if(closed)break;throw error; }
      const resumeNow=!resumed;
      resumed=true;
      if (!input) {if(resumeNow)queueEffects();continue;}
      let result;
      try { result={id:input.requestId,ok:true,result:await action(input),state:publicState(readState())}; }
      catch(error) { result={id:input.requestId,ok:false,error:error.message,state:publicState(readState())}; }
      if (!closed) await evaluate('if(typeof window.__receive==="function"){window.__receive('+JSON.stringify(result)+');} "ok"');
      if(resumeNow || result.ok && ['save','done','delete'].includes(input.type))queueEffects();
      if (result.result?.close) break;
    }
  } finally {
    if(timer)timer.invalidate();
    await effects;
  }
}

try {
  if (config.runsInWidget) await widget();
  else await app();
} catch(error) {
  if (config.runsInWidget) {
    const failed=new ListWidget(); failed.backgroundColor=tint('#F5F7F3'); failed.url=runURL;
    widgetText(failed,'日常清單',16,'#256B55',true); failed.addSpacer(8);
    widgetText(failed,'請點開檢查或更新 Scriptable',12,'#A4463B'); Script.setWidget(failed);
  } else {
    const alert=new Alert(); alert.title='日常清單'; alert.message=error.message; alert.addAction('知道了'); await alert.presentAlert();
  }
}
Script.complete();
