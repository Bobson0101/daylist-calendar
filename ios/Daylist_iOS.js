const DAYLIST_VERSION = "1.0.3";
const DaylistCore = (() => {
  const colors = ['#256B55','#3261B6','#8254B4','#AC541F','#AE4562','#247982'];
  const names = ['綠色','藍色','紫色','橘色','玫紅','青色'];
  const defaultURL = 'https://daylist-relay.example.invalid';
  const pad = value => String(value).padStart(2,'0');
  const dayString = date => `${date.getFullYear()}-${pad(date.getMonth()+1)}-${pad(date.getDate())}`;
  function date(value) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value || '')) throw new Error('請選擇有效日期。');
    const result = new Date(value+'T12:00:00Z');
    if (!Number.isFinite(result.getTime()) || result.toISOString().slice(0,10)!==value) throw new Error('日期不存在，請重新選擇。');
    return result;
  }
  function plus(value,count) { const result=date(value); result.setUTCDate(result.getUTCDate()+count); return result.toISOString().slice(0,10); }
  function localMillis(value) {
    if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(value || '')) throw new Error('請選擇有效的日期與時間。');
    date(value.slice(0,10));
    const [h,m] = value.slice(11).split(':').map(Number);
    if (h>23 || m>59) throw new Error('時間需介於 00:00～23:59。');
    const result=new Date(value);
    if (!Number.isFinite(result.getTime()) || result.getHours()!==h || result.getMinutes()!==m || dayString(result)!==value.slice(0,10)) throw new Error('這個當地時間不存在，請重新選擇。');
    return result.getTime();
  }
  function fresh() { return {schema:1,tasks:[],deleted:[],pending:[],notificationJobs:[],pages:{},line:{url:defaultURL,bindingId:'',friendURL:'',cloudReady:false},syncError:''}; }
  function includes(task,day) { return task.day<=day && task.endDay>=day; }
  function save(state,input,id,now=Date.now()) {
    const old=state.tasks.find(t=>t.id===id);
    if (old && Number(input.revision)!==old.revision) throw new Error('這筆事項已在小工具或其他畫面更新，請關閉表單後重新開啟。');
    if (!old && state.deleted.some(t=>t.id===id)) throw new Error('這筆事項已刪除，請重新新增。');
    const memo=!!input.memo;
    const note=String(input.note || '').trim();
    let title=String(input.title || '').trim();
    if (!title && memo && note) title=Array.from(note.split('\n')[0]).slice(0,80).join('');
    if (!title) throw new Error(memo?'請輸入標題或記事內容。':'請輸入待辦名稱。');
    if (title.length>160 || note.length>2000) throw new Error('標題最多 160 字，內容最多 2000 字。');
    date(input.day); date(input.endDay);
    if (input.endDay<input.day) throw new Error('結束日期不能早於開始日期。');
    const time=memo?'':String(input.time || '');
    if (time) localMillis(input.day+'T'+time);
    const reminder=memo?'':String(input.reminder || '');
    if (reminder && localMillis(reminder)<=now && (!old || old.reminder!==reminder)) throw new Error('請選擇未來的通知時間。');
    const lineMinutes=memo || input.lineMinutes===null || input.lineMinutes===undefined ? -1 : Number(input.lineMinutes);
    if (!Number.isInteger(lineMinutes) || lineMinutes < -1 || lineMinutes>525600) throw new Error('提前分鐘數需介於 0～525600。');
    if (lineMinutes>=0) {
      if (!state.line.bindingId) throw new Error('請先完成 LINE 綁定。');
      if (!state.line.cloudReady) throw new Error('LINE 服務尚未啟用 iPhone 雲端排程，請先完成管理者設定。');
      if (!time) throw new Error('LINE 提醒需要先設定開始時間。');
      const unchanged=old && old.day===input.day && old.time===time && old.lineMinutes===lineMinutes;
      if (localMillis(input.day+'T'+time)-lineMinutes*60000<=now && !unchanged) throw new Error('LINE 提醒時間已過，請調整開始時間或提前分鐘數。');
    }
    const task={id,title,note,memo,day:input.day,endDay:input.endDay,time,color:colors.includes(input.color)?input.color:colors[0],done:old?old.done:false,reminder,lineMinutes,revision:(old?.revision||0)+1,updatedAt:now};
    state.tasks=state.tasks.filter(t=>t.id!==id).concat(task);
    if (lineMinutes>=0 || old?.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);
    return task;
  }
  function queue(state,id) { if (!state.pending.includes(id)) state.pending.push(id); }
  function done(state,id,value,now=Date.now()) {
    const task=state.tasks.find(t=>t.id===id);
    if (!task || task.memo || task.done===value) return false;
    task.done=!!value; task.revision++; task.updatedAt=now;
    if (task.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);
    return true;
  }
  function remove(state,id) {
    const task=state.tasks.find(t=>t.id===id);
    if (!task) return false;
    state.deleted=state.deleted.filter(t=>t.id!==id).concat({id,revision:task.revision+1});
    state.tasks=state.tasks.filter(t=>t.id!==id);
    if (task.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);
    return true;
  }
  function range(task) { return task.day===task.endDay ? task.day.replaceAll('-','/') : task.day.replaceAll('-','/')+'～'+task.endDay.replaceAll('-','/'); }
  function schedule(state,id,now=Date.now()) {
    const task=state.tasks.find(t=>t.id===id);
    const deleted=state.deleted.find(t=>t.id===id);
    if (!task && !deleted) return null;
    const active=!!task && !task.memo && !task.done && task.lineMinutes>=0 && !!task.time;
    return {task_id:id,revision:task?.revision || deleted.revision,binding_id:state.line.bindingId,active,
      due_at:active?localMillis(task.day+'T'+task.time)-task.lineMinutes*60000:0,
      text:active?'日常清單提醒\n'+task.title+'\n'+range(task)+(task.time?' '+task.time:'')+(task.note?'\n'+task.note:''):''};
  }
  function items(state,today) {
    const tasks=state.tasks.filter(t=>!t.memo && includes(t,today)).sort((a,b)=>(a.time || '99:99').localeCompare(b.time || '99:99') || a.id.localeCompare(b.id));
    const memos=state.tasks.filter(t=>t.memo).sort((a,b)=>b.updatedAt-a.updatedAt || a.id.localeCompare(b.id));
    return [...tasks.filter(t=>!t.done),...memos,...tasks.filter(t=>t.done)];
  }
  function page(state,today,family,key) {
    const list=items(state,today);
    const capacity=family==='large' || family==='extraLarge'?5:family==='medium'?3:2;
    const pages=Math.max(1,Math.ceil(list.length/capacity));
    const index=Math.min(Math.max(0,Number(state.pages[key])||0),pages-1);
    return {list:list.slice(index*capacity,(index+1)*capacity),index,pages,total:list.length,capacity};
  }
  function lines(tasks,first,count) {
    return Array.from({length:count},(_,index)=>{
      const day=plus(first,index);
      return colors.map(color=>tasks.some(t=>t.color===color && includes(t,day)));
    });
  }
  return {colors,names,defaultURL,pad,dayString,date,plus,localMillis,fresh,includes,save,done,remove,queue,range,schedule,items,page,lines};
})();

const DAYLIST_HTML = "<!doctype html>\n<html lang=\"zh-Hant\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">\n<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:;\">\n<title>日常清單</title>\n<script>(() => {\n  window.__daylistReady=false;\n  window.__showStartupError=value=>{\n    const apply=()=>{\n      const screen=document.getElementById('startup');\n      if(!screen)return;\n      screen.hidden=false;\n      document.getElementById('startupTitle').textContent='日常清單暫時無法開啟';\n      document.getElementById('startupMessage').textContent='請保留原有資料，將下方錯誤文字提供給我。';\n      document.getElementById('startupError').textContent=String(value || '未知的載入錯誤');\n    };\n    if(document.getElementById('startup'))apply();\n    else document.addEventListener('DOMContentLoaded',apply,{once:true});\n  };\n  window.addEventListener('error',event=>window.__showStartupError((event.message || '畫面載入失敗')+(event.lineno?'（第 '+event.lineno+' 行）':'')));\n  window.addEventListener('unhandledrejection',event=>window.__showStartupError(event.reason?.message || event.reason || '操作未完成，請重新執行。'));\n  document.addEventListener('DOMContentLoaded',()=>{\n    try{\n      const element=document.getElementById('daylist-data');\n      const data=element?JSON.parse(element.textContent):null;\n      if(data){\n        if(typeof window.__boot!=='function')throw new Error('啟動畫面未完整載入，請重新匯入完整腳本。');\n        window.__boot(data);\n      }\n    }catch(error){window.__showStartupError(error.message);}\n  },{once:true});\n})();\n</script>\n<style>\n:root{color-scheme:light;--ink:#20372c;--muted:#718176;--green:#256b55;--pale:#eaf2ec;--page:#f5f7f3;--border:#dfe7e0;--red:#a4463b;font:15px -apple-system,BlinkMacSystemFont,'Noto Sans TC',sans-serif}*{box-sizing:border-box}body{margin:0;background:var(--page);color:var(--ink)}button,input,textarea{font:inherit}button{-webkit-tap-highlight-color:transparent;cursor:pointer;border:0;background:var(--pale);color:var(--green);border-radius:14px;min-height:46px;padding:10px 14px;font-weight:600}button:active{opacity:.7}button:disabled{opacity:.45;cursor:default}button.primary{background:var(--green);color:white}button.quiet{background:transparent}button.danger{background:#fbf0ec;color:var(--red)}button.white{background:white;border:1px solid var(--border)}input,textarea{width:100%;border:1px solid var(--border);border-radius:14px;background:#f8faf7;color:var(--ink);padding:14px;outline:none;line-height:1.5;font-size:16px;-webkit-appearance:none}input:focus,textarea:focus{border-color:var(--green)}textarea{resize:none;min-height:100px}label{font-size:12px;font-weight:600;color:var(--muted);display:block;margin:16px 0 7px}h1,h2,h3,p{margin:0}p{line-height:1.65}#shell{height:100vh;height:100dvh;display:flex;flex-direction:column;max-width:1100px;margin:auto;padding:env(safe-area-inset-top) 16px env(safe-area-inset-bottom)}header{display:flex;align-items:center;gap:8px;padding:10px 0;flex-shrink:0}header h1{font-size:21px;flex:1}.logo{display:grid;place-items:center;width:36px;height:36px;border-radius:12px;background:var(--pale);color:var(--green);font-size:25px}.planner{display:flex;flex-direction:column;flex:1;min-height:0;gap:14px}.calendar{background:white;border-radius:24px;padding:10px 12px 14px;flex-shrink:0;max-height:51%;overflow:auto}.months{display:flex;align-items:center;justify-content:space-between}.months button{background:transparent;font-size:25px;padding:0 12px}.months #monthTitle{font-size:18px;flex:1}.weekdays,.dates{display:grid;grid-template-columns:repeat(7,minmax(0,1fr))}.weekdays span{text-align:center;color:var(--muted);font-size:12px;padding:8px 0}.weekdays span:first-child,.weekdays span:last-child{color:#a26e59}.date{position:relative;min-height:45px;background:transparent;border-radius:0;display:flex;justify-content:center;align-items:flex-start;padding:2px 0 0;font-weight:400;color:var(--ink)}.date .number{width:30px;height:30px;display:grid;place-items:center;border-radius:50%}.date.out{color:#b6c1b9}.date.selected .number{background:var(--green);color:white;font-weight:700}.date.today:not(.selected) .number{background:var(--pale);color:var(--green);font-weight:700}.lines{position:absolute;inset:auto 0 1px;height:9px;display:flex;flex-direction:column;justify-content:end;gap:0}.line{height:1.4px;width:100%;flex-shrink:0}.agenda{flex:1;min-height:0;overflow:auto;overscroll-behavior:contain;padding-bottom:6px}.agenda-heading{display:flex;align-items:center;justify-content:space-between;gap:8px}.agenda-heading h2{font-size:18px}.badge{background:var(--pale);color:var(--green);border-radius:12px;padding:7px 9px;font-size:11px;white-space:nowrap}.detail{font-size:12px;color:var(--muted);margin:7px 0 12px}.task{border-radius:18px;margin:0 0 9px;display:flex;align-items:stretch;overflow:hidden}.stripe{width:4px;flex-shrink:0;margin:13px 0 13px 11px;border-radius:3px}.task .check{min-width:45px;align-self:stretch;background:transparent;padding:0;color:var(--green);font-size:23px}.task .copy{display:block;flex:1;min-width:0;min-height:66px;text-align:left;background:transparent;color:var(--ink);padding:14px 12px 14px 7px;font-weight:400;border-radius:0}.task.memo .copy{padding-left:13px}.task h3{font-size:16px;line-height:1.45;overflow-wrap:anywhere}.task p{font-size:12px;line-height:1.5;white-space:pre-line;overflow-wrap:anywhere;margin-top:5px}.task p.note{display:-webkit-box;-webkit-line-clamp:4;-webkit-box-orient:vertical;overflow:hidden}.task.done h3{text-decoration:line-through;color:var(--muted)}.section-name{font-size:12px;color:var(--muted);padding:6px 0 9px}.empty{padding:24px 18px;background:white;border-radius:20px;text-align:center}.empty p{font-size:13px;color:var(--muted);margin-top:8px}.banner{font-size:12px;line-height:1.5;color:var(--red);background:#fbf0ec;border-radius:12px;padding:9px 12px;margin-bottom:10px}.banner:empty{display:none}footer{display:flex;gap:8px;padding:10px 0;flex-shrink:0}footer button{flex:1;font-size:16px;min-height:50px}.overlay{position:fixed;inset:0;background:#11261b66;z-index:10;display:flex;align-items:center;justify-content:center;padding:max(12px,env(safe-area-inset-top)) 12px max(12px,env(safe-area-inset-bottom))}.overlay[hidden]{display:none}.panel{background:white;border-radius:26px;width:min(100%,560px);max-height:100%;display:flex;flex-direction:column;overflow:hidden;box-shadow:0 12px 70px #10251d22}.panel-head{padding:16px 20px 12px;flex-shrink:0}.panel-title{display:flex;align-items:center;gap:8px}.panel h2{font-size:22px;flex:1}.panel-title button{background:transparent;color:var(--muted);font-size:26px;padding:0;width:42px;flex-shrink:0}.panel-head p{font-size:13px;color:var(--muted);margin-top:4px}.panel-body{padding:0 20px 16px;overflow:auto;min-height:0}.panel-actions{display:flex;gap:8px;padding:12px 16px 16px;flex-shrink:0}.panel-actions button{flex:1;min-width:0}.panel-body .hint{font-size:12px;color:var(--muted);margin-top:8px}.columns{display:grid;grid-template-columns:1fr 1fr;gap:8px}.columns>*{min-width:0}.field-button{width:100%;text-align:center}.toggle-row{display:flex;align-items:center;justify-content:space-between;gap:8px;min-height:52px;cursor:pointer;font-weight:500}.switch{width:43px;height:26px;border-radius:14px;background:#d9e2d9;position:relative;flex-shrink:0}.switch:after{content:'';position:absolute;top:3px;left:3px;width:20px;height:20px;border-radius:50%;background:white}.toggle-row[aria-checked=true] .switch{background:var(--green)}.toggle-row[aria-checked=true] .switch:after{left:20px}.subpanel{background:#f0f5ef;padding:12px;border-radius:16px}.subpanel[hidden]{display:none}.colors{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:7px}.colors button{padding:11px 4px;font-size:14px;min-width:0}.presets{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:5px;margin-top:8px}.presets button{padding:10px 0;font-size:12px;min-width:0}.notebook{background:#fffef4;min-height:190px;line-height:1.8}.guide-card{background:var(--page);border-radius:17px;padding:16px;margin:10px 0}.guide-card h3{font-size:15px;margin-bottom:6px}.guide-card p{font-size:14px;color:var(--muted)}.url{overflow-wrap:anywhere;background:var(--page);border:1px solid var(--border);padding:13px;border-radius:14px;color:var(--green);font-size:13px;line-height:1.6;user-select:text}.full{width:100%;margin-top:9px}.status{background:var(--pale);color:var(--green);padding:13px;border-radius:15px;font-size:14px;margin:12px 0;line-height:1.6}.status:empty{display:none}.code{font:700 18px ui-monospace,monospace;text-align:center;background:var(--page);padding:14px;border-radius:13px;color:var(--green);overflow-wrap:anywhere}.code:empty{display:none}.form-error{color:var(--red);font-size:13px;line-height:1.6;margin-top:10px}.picker-selected{text-align:center;background:var(--pale);color:var(--green);border-radius:16px;padding:15px;font-weight:700}.picker-grid button{min-height:43px;padding:0;border-radius:13px;font-size:15px}.picker-grid button.chosen{background:var(--green);color:white}.year-months{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px;margin-top:12px}.clock{display:grid;grid-template-columns:1fr 24px 1fr;gap:8px;align-items:center}.clock input{text-align:center;font-size:36px;padding:10px 0}.clock button{width:100%;font-size:24px;background:transparent}.clock .colon{text-align:center;font-size:30px;color:var(--green)}.clock .name{font-size:12px;color:var(--muted);display:block;padding-bottom:4px}#toast{position:fixed;left:50%;bottom:calc(85px + env(safe-area-inset-bottom));transform:translateX(-50%);background:#20372cee;color:white;border-radius:14px;padding:12px 16px;max-width:88vw;min-width:160px;text-align:center;font-size:13px;z-index:30;pointer-events:none;opacity:0;transition:opacity .15s}#toast.visible{opacity:1}.sr-only{position:absolute;width:1px;height:1px;overflow:hidden;clip:rect(0,0,0,0)}\n@media(min-width:720px) and (max-height:700px),(min-width:850px){.planner{display:grid;grid-template-columns:minmax(300px,.95fr) minmax(300px,1fr);gap:18px}.calendar{max-height:100%;height:100%;min-height:0}.date{min-height:48px}.agenda{height:100%}}@media(max-height:610px) and (max-width:719px){.calendar{max-height:48%}.date{min-height:40px}header{padding:5px 0}footer{padding:6px 0}.planner{gap:10px}}\n</style>\n<style>.overlay{top:var(--visible-top,0px);bottom:auto;height:var(--visible-height,100%)}html,body{background:#f5f7f3}.startup{position:fixed;inset:0;z-index:100;background:#f5f7f3;color:#20372c;display:flex;align-items:center;justify-content:center;padding:24px}.startup[hidden]{display:none}.startup-card{max-width:420px;width:100%;background:white;border-radius:24px;padding:24px;box-shadow:0 10px 40px #20372c15}.startup-card h1{font-size:24px;margin-bottom:12px}.startup-card p{font-size:15px;line-height:1.7;color:#718176}.startup-card pre{white-space:pre-wrap;overflow-wrap:anywhere;color:#a4463b;font:13px -apple-system,sans-serif;line-height:1.6;user-select:text}.startup-card small{display:block;color:#718176;margin-top:16px}\n</style>\n</head>\n<body>\n<section id=\"startup\" class=\"startup\" role=\"status\"><div class=\"startup-card\"><h1 id=\"startupTitle\">日常清單</h1><p id=\"startupMessage\">正在載入你的月曆與記事本…</p><pre id=\"startupError\"></pre><small>iPhone 版 1.0.3</small></div></section>\n<div id=\"shell\">\n<header><div class=\"logo\" aria-hidden=\"true\">✓</div><h1>日常清單</h1><button id=\"today\">今天</button><button id=\"settings\" class=\"quiet\">設定</button></header>\n<main class=\"planner\"><section class=\"calendar\" aria-label=\"月曆\"><div class=\"months\"><button id=\"previous\" aria-label=\"上個月\">‹</button><button id=\"monthTitle\">日曆</button><button id=\"next\" aria-label=\"下個月\">›</button></div><div class=\"weekdays\" aria-hidden=\"true\"><span>日</span><span>一</span><span>二</span><span>三</span><span>四</span><span>五</span><span>六</span></div><div id=\"dates\" class=\"dates\"></div></section><section class=\"agenda\" aria-label=\"待辦與備忘錄\"><div id=\"banner\" class=\"banner\" role=\"status\"></div><div class=\"agenda-heading\"><h2 id=\"dayHeading\">今天的待辦／備忘錄</h2><span id=\"count\" class=\"badge\"></span></div><p id=\"detail\" class=\"detail\"></p><div id=\"items\"></div></section></main>\n<footer><button id=\"addTask\" class=\"primary\">＋ 待辦</button><button id=\"addMemo\">＋ 備忘錄</button></footer>\n</div>\n<div id=\"modals\"></div><div id=\"toast\" role=\"status\"></div>\n<script id=\"daylist-data\" type=\"application/json\">null</script>\n<script>const DaylistCore = (() => {\n  const colors = ['#256B55','#3261B6','#8254B4','#AC541F','#AE4562','#247982'];\n  const names = ['綠色','藍色','紫色','橘色','玫紅','青色'];\n  const defaultURL = 'https://daylist-relay.example.invalid';\n  const pad = value => String(value).padStart(2,'0');\n  const dayString = date => `${date.getFullYear()}-${pad(date.getMonth()+1)}-${pad(date.getDate())}`;\n  function date(value) {\n    if (!/^\\d{4}-\\d{2}-\\d{2}$/.test(value || '')) throw new Error('請選擇有效日期。');\n    const result = new Date(value+'T12:00:00Z');\n    if (!Number.isFinite(result.getTime()) || result.toISOString().slice(0,10)!==value) throw new Error('日期不存在，請重新選擇。');\n    return result;\n  }\n  function plus(value,count) { const result=date(value); result.setUTCDate(result.getUTCDate()+count); return result.toISOString().slice(0,10); }\n  function localMillis(value) {\n    if (!/^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}$/.test(value || '')) throw new Error('請選擇有效的日期與時間。');\n    date(value.slice(0,10));\n    const [h,m] = value.slice(11).split(':').map(Number);\n    if (h>23 || m>59) throw new Error('時間需介於 00:00～23:59。');\n    const result=new Date(value);\n    if (!Number.isFinite(result.getTime()) || result.getHours()!==h || result.getMinutes()!==m || dayString(result)!==value.slice(0,10)) throw new Error('這個當地時間不存在，請重新選擇。');\n    return result.getTime();\n  }\n  function fresh() { return {schema:1,tasks:[],deleted:[],pending:[],notificationJobs:[],pages:{},line:{url:defaultURL,bindingId:'',friendURL:'',cloudReady:false},syncError:''}; }\n  function includes(task,day) { return task.day<=day && task.endDay>=day; }\n  function save(state,input,id,now=Date.now()) {\n    const old=state.tasks.find(t=>t.id===id);\n    if (old && Number(input.revision)!==old.revision) throw new Error('這筆事項已在小工具或其他畫面更新，請關閉表單後重新開啟。');\n    if (!old && state.deleted.some(t=>t.id===id)) throw new Error('這筆事項已刪除，請重新新增。');\n    const memo=!!input.memo;\n    const note=String(input.note || '').trim();\n    let title=String(input.title || '').trim();\n    if (!title && memo && note) title=Array.from(note.split('\\n')[0]).slice(0,80).join('');\n    if (!title) throw new Error(memo?'請輸入標題或記事內容。':'請輸入待辦名稱。');\n    if (title.length>160 || note.length>2000) throw new Error('標題最多 160 字，內容最多 2000 字。');\n    date(input.day); date(input.endDay);\n    if (input.endDay<input.day) throw new Error('結束日期不能早於開始日期。');\n    const time=memo?'':String(input.time || '');\n    if (time) localMillis(input.day+'T'+time);\n    const reminder=memo?'':String(input.reminder || '');\n    if (reminder && localMillis(reminder)<=now && (!old || old.reminder!==reminder)) throw new Error('請選擇未來的通知時間。');\n    const lineMinutes=memo || input.lineMinutes===null || input.lineMinutes===undefined ? -1 : Number(input.lineMinutes);\n    if (!Number.isInteger(lineMinutes) || lineMinutes < -1 || lineMinutes>525600) throw new Error('提前分鐘數需介於 0～525600。');\n    if (lineMinutes>=0) {\n      if (!state.line.bindingId) throw new Error('請先完成 LINE 綁定。');\n      if (!state.line.cloudReady) throw new Error('LINE 服務尚未啟用 iPhone 雲端排程，請先完成管理者設定。');\n      if (!time) throw new Error('LINE 提醒需要先設定開始時間。');\n      const unchanged=old && old.day===input.day && old.time===time && old.lineMinutes===lineMinutes;\n      if (localMillis(input.day+'T'+time)-lineMinutes*60000<=now && !unchanged) throw new Error('LINE 提醒時間已過，請調整開始時間或提前分鐘數。');\n    }\n    const task={id,title,note,memo,day:input.day,endDay:input.endDay,time,color:colors.includes(input.color)?input.color:colors[0],done:old?old.done:false,reminder,lineMinutes,revision:(old?.revision||0)+1,updatedAt:now};\n    state.tasks=state.tasks.filter(t=>t.id!==id).concat(task);\n    if (lineMinutes>=0 || old?.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);\n    return task;\n  }\n  function queue(state,id) { if (!state.pending.includes(id)) state.pending.push(id); }\n  function done(state,id,value,now=Date.now()) {\n    const task=state.tasks.find(t=>t.id===id);\n    if (!task || task.memo || task.done===value) return false;\n    task.done=!!value; task.revision++; task.updatedAt=now;\n    if (task.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);\n    return true;\n  }\n  function remove(state,id) {\n    const task=state.tasks.find(t=>t.id===id);\n    if (!task) return false;\n    state.deleted=state.deleted.filter(t=>t.id!==id).concat({id,revision:task.revision+1});\n    state.tasks=state.tasks.filter(t=>t.id!==id);\n    if (task.lineMinutes>=0 || state.pending.includes(id)) queue(state,id);\n    return true;\n  }\n  function range(task) { return task.day===task.endDay ? task.day.replaceAll('-','/') : task.day.replaceAll('-','/')+'～'+task.endDay.replaceAll('-','/'); }\n  function schedule(state,id,now=Date.now()) {\n    const task=state.tasks.find(t=>t.id===id);\n    const deleted=state.deleted.find(t=>t.id===id);\n    if (!task && !deleted) return null;\n    const active=!!task && !task.memo && !task.done && task.lineMinutes>=0 && !!task.time;\n    return {task_id:id,revision:task?.revision || deleted.revision,binding_id:state.line.bindingId,active,\n      due_at:active?localMillis(task.day+'T'+task.time)-task.lineMinutes*60000:0,\n      text:active?'日常清單提醒\\n'+task.title+'\\n'+range(task)+(task.time?' '+task.time:'')+(task.note?'\\n'+task.note:''):''};\n  }\n  function items(state,today) {\n    const tasks=state.tasks.filter(t=>!t.memo && includes(t,today)).sort((a,b)=>(a.time || '99:99').localeCompare(b.time || '99:99') || a.id.localeCompare(b.id));\n    const memos=state.tasks.filter(t=>t.memo).sort((a,b)=>b.updatedAt-a.updatedAt || a.id.localeCompare(b.id));\n    return [...tasks.filter(t=>!t.done),...memos,...tasks.filter(t=>t.done)];\n  }\n  function page(state,today,family,key) {\n    const list=items(state,today);\n    const capacity=family==='large' || family==='extraLarge'?5:family==='medium'?3:2;\n    const pages=Math.max(1,Math.ceil(list.length/capacity));\n    const index=Math.min(Math.max(0,Number(state.pages[key])||0),pages-1);\n    return {list:list.slice(index*capacity,(index+1)*capacity),index,pages,total:list.length,capacity};\n  }\n  function lines(tasks,first,count) {\n    return Array.from({length:count},(_,index)=>{\n      const day=plus(first,index);\n      return colors.map(color=>tasks.some(t=>t.color===color && includes(t,day)));\n    });\n  }\n  return {colors,names,defaultURL,pad,dayString,date,plus,localMillis,fresh,includes,save,done,remove,queue,range,schedule,items,page,lines};\n})();\n</script>\n<script>const DaylistBridge = (() => {\n  let serial=0;\n  let onState=()=>{};\n  const pending=new Map();\n  window.__queue=[];\n  function send(data) {\n    const requestId=++serial;\n    const message=JSON.parse(JSON.stringify({...data,requestId}));\n    return new Promise((resolve,reject)=>{\n      const timer=setTimeout(()=>{\n        pending.delete(requestId);\n        reject(new Error(data.type==='save'?'未收到儲存確認，輸入內容仍保留。請先關閉表單查看清單，再重新操作。':'未收到回應，請稍後再試。'));\n      },data.type==='save'?12000:30000);\n      pending.set(requestId,{resolve,reject,timer});\n      window.__queue.push(message);\n    });\n  }\n  function receive(message) {\n    const handler=pending.get(message.id);\n    if(handler){\n      clearTimeout(handler.timer);\n      pending.delete(message.id);\n      if(message.ok)handler.resolve(message.result || {});\n      else handler.reject(new Error(message.error || '操作失敗，請重試。'));\n    }\n    if(message.state){\n      try{onState(message.state);}\n      catch(error){if(typeof window.__showStartupError==='function')window.__showStartupError(error.message);}\n    }\n    return 'ok';\n  }\n  window.__receive=receive;\n  return {send,receive,onState:listener=>{onState=listener;}};\n})();\n</script>\n<script>(() => {\n  const C=DaylistCore;\n  const $=id=>document.getElementById(id);\n  const esc=value=>String(value??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('\"','&quot;').replaceAll(\"'\",'&#39;');\n  const pale=hex=>'#'+[1,3,5].map(offset=>Math.round(parseInt(hex.slice(offset,offset+2),16)*.12+255*.88).toString(16).padStart(2,'0')).join('');\n  let state=null,selected=C.dayString(new Date()),month=selected.slice(0,7),draftSerial=0,toastTimer;\n  let stack=[];\n  function visibleViewport(){if(window.visualViewport){document.documentElement.style.setProperty('--visible-height',window.visualViewport.height+'px');document.documentElement.style.setProperty('--visible-top',window.visualViewport.offsetTop+'px');}}\n  if(window.visualViewport){window.visualViewport.addEventListener('resize',visibleViewport);window.visualViewport.addEventListener('scroll',visibleViewport);visibleViewport();}\n  const send=data=>DaylistBridge.send(data);\n  DaylistBridge.onState(value=>{state=value;render();});\n  window.__boot=data=>{state=data;selected=data.today;month=selected.slice(0,7);render();if(data.open){const task=state.tasks.find(t=>t.id===data.open);if(task)editor(task);}window.__daylistReady=true;const loading=$('startup');if(loading)loading.hidden=true;};\n  function toast(value){$('toast').textContent=value;$('toast').classList.add('visible');clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('toast').classList.remove('visible'),4200);}\n  async function perform(data){try{const result=await send(data);if(result.message)toast(result.message);return result;}catch(error){toast(error.message);throw error;}}\n  function calendar(container,current,chosen,tasks,onSelect,min=''){\n    const first=current+'-01';const start=C.plus(first,-C.date(first).getUTCDay());\n    const end=new Date(current+'-01T12:00:00Z');end.setUTCMonth(end.getUTCMonth()+1);end.setUTCDate(0);\n    const count=Math.ceil((C.date(first).getUTCDay()+end.getUTCDate())/7)*7;\n    const lines=C.lines(tasks,start,count);\n    container.innerHTML='';\n    for(let i=0;i<count;i++){\n      const day=C.plus(start,i),button=document.createElement('button');\n      button.type='button';button.className='date'+(day.slice(0,7)!==current?' out':'')+(day===chosen?' selected':'')+(day===state.today?' today':'');\n      button.dataset.day=day;button.disabled=!!min&&day<min;\n      button.setAttribute('aria-label',day.replaceAll('-','/')+(day===chosen?'，已選取':''));\n      button.innerHTML='<span class=\"number\">'+Number(day.slice(-2))+'</span>'+(tasks.length?'<span class=\"lines\">'+C.colors.map((color,index)=>'<span class=\"line\" style=\"background:'+(lines[i][index]?color:'transparent')+'\"></span>').join('')+'</span>':'');\n      button.onclick=()=>onSelect(day);container.append(button);\n    }\n  }\n  function render(){\n    if(!state)return;\n    $('monthTitle').textContent=Number(month.slice(0,4))+'年 '+Number(month.slice(5))+'月';\n    calendar($('dates'),month,selected,state.tasks,day=>{selected=day;month=day.slice(0,7);render();});\n    const tasks=state.tasks.filter(t=>!t.memo&&C.includes(t,selected)).sort((a,b)=>(a.time||'99:99').localeCompare(b.time||'99:99'));\n    const memos=state.tasks.filter(t=>t.memo&&C.includes(t,selected)).sort((a,b)=>b.updatedAt-a.updatedAt);\n    const done=tasks.filter(t=>t.done).length;\n    $('dayHeading').textContent=selected===state.today?'今天的待辦／備忘錄':Number(selected.slice(5,7))+'月'+Number(selected.slice(8))+'日的清單';\n    $('count').textContent=(tasks.length-done)+' 項未完成';\n    $('detail').textContent=selected.replaceAll('-','/')+' · 待辦 '+done+'/'+tasks.length+' · 備忘錄 '+memos.length;\n    $('banner').textContent=state.pending&&state.line.bindingId?'還有 '+state.pending+' 筆 LINE 變更待同步。'+(state.syncError||'請保持畫面開啟，或到設定按「重新整理與同步」。')+' 離線時，先前雲端提醒仍可能發送。':state.notificationError||state.syncError||(state.notificationPending?'手機通知設定中，請保持畫面開啟片刻。':'');\n    $('items').innerHTML='';\n    if(!tasks.length&&!memos.length)$('items').innerHTML='<div class=\"empty\"><strong>這一天還沒有安排</strong><p>用下方按鈕新增待辦或備忘錄。</p></div>';\n    tasks.filter(t=>!t.done).forEach(card);\n    if(memos.length){section('備忘錄 · '+memos.length);memos.forEach(card);}\n    if(done){section('已完成');tasks.filter(t=>t.done).forEach(card);}\n  }\n  function section(value){const node=document.createElement('div');node.className='section-name';node.textContent=value;$('items').append(node);}\n  function card(task){\n    const row=document.createElement('article');row.className='task'+(task.memo?' memo':'')+(task.done?' done':'');row.style.background=pale(task.color);row.dataset.id=task.id;\n    const stripe=document.createElement('span');stripe.className='stripe';stripe.style.background=task.color;row.append(stripe);\n    if(!task.memo){const check=document.createElement('button');check.className='check';check.textContent=task.done?'☑':'▢';check.style.color=task.color;check.setAttribute('aria-label',(task.done?'恢復待辦：':'標示完成：')+task.title);check.onclick=()=>perform({type:'done',id:task.id,done:!task.done}).catch(()=>{});row.append(check);}\n    const copy=document.createElement('button');copy.className='copy';copy.setAttribute('aria-label','編輯'+(task.memo?'備忘錄':'待辦')+'：'+task.title);\n    copy.innerHTML='<h3>'+esc(task.title)+'</h3><p style=\"color:'+task.color+'\">'+esc(C.range(task)+(task.time?' · '+task.time:''))+'</p>'+(task.note?'<p class=\"note\">'+esc(task.note)+'</p>':'')+(task.reminder?'<p>'+esc(task.done?'通知已取消':'通知 '+task.reminder.replace('T',' '))+'</p>':'')+(task.lineMinutes>=0?'<p>'+esc(task.done?'LINE 已取消':task.lineStatus||'LINE 提前 '+task.lineMinutes+' 分鐘')+'</p>':'')+(task.notificationError?'<p>'+esc(task.notificationError)+'</p>':'');\n    copy.onclick=()=>editor(task);row.append(copy);$('items').append(row);\n  }\n  function shift(value,delta){const date=C.date(value+'-01');date.setUTCMonth(date.getUTCMonth()+delta);return date.toISOString().slice(0,7);}\n  function modal(title,subtitle='',actions=[]){\n    const overlay=document.createElement('div');overlay.className='overlay';\n    overlay.innerHTML='<section class=\"panel\" role=\"dialog\" aria-modal=\"true\" aria-label=\"'+esc(title)+'\"><div class=\"panel-head\"><div class=\"panel-title\"><h2>'+esc(title)+'</h2><button class=\"dismiss\" aria-label=\"關閉\">×</button></div>'+(subtitle?'<p>'+esc(subtitle)+'</p>':'')+'</div><div class=\"panel-body\"></div><div class=\"panel-actions\"></div></section>';\n    const item={overlay,body:overlay.querySelector('.panel-body'),actions:overlay.querySelector('.panel-actions'),previous:document.activeElement};\n    item.close=()=>{overlay.remove();stack=stack.filter(x=>x!==item);if(stack.length)stack.at(-1).overlay.hidden=false;item.previous?.focus();};\n    overlay.querySelector('.dismiss').onclick=item.close;\n    if(stack.length)stack.at(-1).overlay.hidden=true;\n    stack.push(item);$('modals').append(overlay);\n    for(const action of actions){const button=document.createElement('button');button.textContent=action.title;button.className=action.kind||'';button.onclick=()=>action.run(item,button);item.actions.append(button);}\n    return item;\n  }\n  function button(parent,title,run,kind='full',id=''){const b=document.createElement('button');b.type='button';b.className=kind;b.textContent=title;if(id)b.id=id;b.onclick=run;parent.append(b);return b;}\n  function label(parent,title){const node=document.createElement('label');node.textContent=title;parent.append(node);}\n  function text(parent,value,kind='hint'){const p=document.createElement('p');p.className=kind;p.textContent=value;parent.append(p);return p;}\n  function input(parent,value,hint='',multiline=false){const field=document.createElement(multiline?'textarea':'input');field.value=value||'';field.placeholder=hint;parent.append(field);return field;}\n  function switchRow(parent,title,initial,onChange){const b=document.createElement('button');b.type='button';b.className='toggle-row quiet full';b.setAttribute('role','switch');b.setAttribute('aria-checked',String(initial));b.innerHTML='<span>'+esc(title)+'</span><span class=\"switch\" aria-hidden=\"true\"></span>';b.onclick=()=>{const value=b.getAttribute('aria-checked')!=='true';b.setAttribute('aria-checked',String(value));onChange(value);};parent.append(b);return b;}\n  function editor(task=null,memo=false){\n    if(task)memo=task.memo;\n    const data=task?{...task}:{id:'ios-'+Date.now().toString(36)+'-'+(++draftSerial)+'-'+Math.random().toString(36).slice(2,12),revision:0,title:'',note:'',day:selected,endDay:selected,time:'',memo,color:C.colors[0],reminder:'',lineMinutes:-1};\n    const save=async(item,b)=>{b.disabled=true;b.textContent='儲存中…';error.textContent='';try{\n      data.title=title.value;data.note=note.value;data.lineMinutes=lineOn?Number(lead.value):-1;\n      if(lineOn&&!/^\\d{1,6}$/.test(lead.value))throw new Error('請輸入 0～525600 分鐘。');\n      C.save({tasks:JSON.parse(JSON.stringify(state.tasks)),deleted:[],pending:[],line:state.line},data,data.id);\n      const response=await send({type:'save',task:data});selected=data.day;month=selected.slice(0,7);item.close();render();toast(response.message||'已儲存');\n    }catch(e){error.textContent=e.message;error.scrollIntoView({block:'nearest'});}finally{b.disabled=false;b.textContent='儲存';}};\n    const actions=[{title:'取消',run:item=>item.close()},{title:'儲存',kind:'primary',run:save}];\n    if(task)actions.unshift({title:'刪除',kind:'danger',run:()=>confirm('刪除'+(memo?'這則備忘錄？':'這項待辦？'),task.title,async()=>{await perform({type:'delete',id:task.id});m.close();})});\n    const m=modal((task?'編輯':'新增')+(memo?'備忘錄':'待辦'),memo?'留下想法，在主畫面與小工具隨時接著寫':'安排日期、選顏色，設定適合你的提醒',actions);\n    const title=input(m.body,data.title,memo?'標題（可留空）':'要做什麼？');title.id='taskTitle';title.maxLength=160;\n    const note=document.createElement('textarea');note.value=data.note;note.maxLength=2000;note.placeholder=memo?'在這裡寫下想法、會議紀錄或提醒自己的話…':'補充細節、地點或準備事項';\n    if(memo){note.className='notebook';note.style.marginTop='12px';m.body.append(note);text(m.body,'所有備忘錄會持續保留在小工具；點開即可再次編輯。');}\n    label(m.body,'開始日期');const start=button(m.body,data.day.replaceAll('-','/'),()=>pickDate(data.day,day=>{const single=data.day===data.endDay;data.day=day;if(single||data.endDay<day)data.endDay=day;refresh();}),'field-button','startDate');\n    label(m.body,'結束日期');const end=button(m.body,data.endDay.replaceAll('-','/'),()=>pickDate(data.endDay,day=>{data.endDay=day;refresh();},data.day),'field-button','endDate');\n    text(m.body,'單日與跨天都顯示細色線，包含開始與結束日。');\n    let lineOn=data.lineMinutes>=0;\n    if(!memo){\n      label(m.body,'開始時間（選填）');const time=button(m.body,data.time||'不指定時間',()=>pickTime(data.time||'09:00',value=>{data.time=value;time.textContent=value;}),'field-button','startTime');\n      button(m.body,'清除開始時間',()=>{data.time='';time.textContent='不指定時間';},'quiet full');\n      const tomorrow=new Date(Date.now()+3600000);let remindValue=data.reminder||C.dayString(tomorrow)+'T'+C.pad(tomorrow.getHours())+':'+C.pad(tomorrow.getMinutes());\n      const reminderPanel=document.createElement('div');reminderPanel.className='subpanel';reminderPanel.hidden=!data.reminder;\n      switchRow(m.body,'通知提醒（一次）',!!data.reminder,on=>{data.reminder=on?remindValue:'';reminderPanel.hidden=!on;});\n      const rd=button(reminderPanel,remindValue.slice(0,10).replaceAll('-','/'),()=>pickDate(remindValue.slice(0,10),value=>{remindValue=value+remindValue.slice(10);data.reminder=remindValue;rd.textContent=value.replaceAll('-','/');}),'full white');\n      const rt=button(reminderPanel,remindValue.slice(11),()=>pickTime(remindValue.slice(11),value=>{remindValue=remindValue.slice(0,11)+value;data.reminder=remindValue;rt.textContent=value;}),'full white');\n      text(reminderPanel,'由 iPhone 系統安排通知；請允許 Scriptable 通知。完成、刪除或關閉提醒會取消尚未發出的通知。');m.body.append(reminderPanel);\n    }\n    label(m.body,'事項顏色');const colors=document.createElement('div');colors.className='colors';m.body.append(colors);\n    function colorButtons(){colors.innerHTML='';C.colors.forEach((color,i)=>{const b=button(colors,(color===data.color?'✓ ':'')+C.names[i],()=>{data.color=color;colorButtons();},'');b.style.background=color===data.color?color:pale(color);b.style.color=color===data.color?'white':color;b.setAttribute('aria-pressed',String(color===data.color));});}colorButtons();\n    let lead={value:'15'};\n    if(!memo){\n      const linePanel=document.createElement('div');linePanel.className='subpanel';linePanel.hidden=!lineOn;\n      switchRow(m.body,'LINE 訊息提醒',lineOn,on=>{lineOn=on;linePanel.hidden=!on;});\n      label(linePanel,'提前多久傳送（分鐘）');lead=input(linePanel,String(data.lineMinutes>=0?data.lineMinutes:15));lead.inputMode='numeric';lead.maxLength=6;lead.id='lineMinutes';\n      const presets=document.createElement('div');presets.className='presets';[[15,'15 分'],[30,'30 分'],[60,'1 小時'],[1440,'1 天']].forEach(([value,name])=>button(presets,name,()=>{lead.value=String(value);},'white'));linePanel.append(presets);\n      text(linePanel,state.line.bindingId?(state.line.cloudReady?'已綁定。提醒同步到伺服器後，關閉畫面仍可傳送。':'已綁定，但服務尚未啟用 iPhone 雲端排程。'):'請先到設定完成 LINE 綁定。');\n      button(linePanel,'LINE 綁定設定',lineSettings,'full white');text(linePanel,'共用服務所有人每月合計最多 200 則。完成事項時需連網同步，才能取消伺服器尚未發出的提醒。');m.body.append(linePanel);\n      label(m.body,'備註（選填）');m.body.append(note);\n    }\n    const error=text(m.body,'','form-error');error.setAttribute('role','alert');\n    function refresh(){start.textContent=data.day.replaceAll('-','/');end.textContent=data.endDay.replaceAll('-','/');}\n  }\n  function confirm(title,detail,run){const m=modal(title,'',[{title:'取消',run:x=>x.close()},{title:'確認',kind:'danger',run:async(x,b)=>{b.disabled=true;try{await run();x.close();}catch{}finally{b.disabled=false;}}}]);text(m.body,detail,'');}\n  function pickDate(value,onSelect,min=''){\n    let chosen=value,current=value.slice(0,7);\n    const m=modal('選擇日期','點年月可快速切換',[{title:'取消',run:x=>x.close()},{title:'選好日期',kind:'primary',run:x=>{onSelect(chosen);x.close();}}]);\n    const selectedLabel=text(m.body,chosen.replaceAll('-','/'),'picker-selected');\n    const nav=document.createElement('div');nav.className='months';m.body.append(nav);\n    const prev=button(nav,'‹',()=>{current=shift(current,-1);refresh();},'');\n    const title=button(nav,'',()=>pickMonth(current,month=>{current=month;refresh();},min),'');title.style.fontSize='16px';title.style.flex='1';\n    button(nav,'›',()=>{current=shift(current,1);refresh();},'');\n    const names=document.createElement('div');names.className='weekdays';names.innerHTML=['日','一','二','三','四','五','六'].map(n=>'<span>'+n+'</span>').join('');m.body.append(names);\n    const grid=document.createElement('div');grid.className='dates picker-grid';m.body.append(grid);\n    function refresh(){title.textContent=Number(current.slice(0,4))+'年 '+Number(current.slice(5))+'月 ⌄';prev.disabled=!!min&&current<=min.slice(0,7);selectedLabel.textContent=chosen.replaceAll('-','/');calendar(grid,current,chosen,[],day=>{chosen=day;current=day.slice(0,7);refresh();},min);}refresh();\n  }\n  function pickMonth(value,onSelect,min=''){\n    const m=modal('快速選擇年月','輸入年份，再點月份',[{title:'取消',run:x=>x.close()}]);const year=input(m.body,value.slice(0,4),'年份');year.inputMode='numeric';year.maxLength=4;\n    const grid=document.createElement('div');grid.className='year-months';m.body.append(grid);\n    for(let i=1;i<=12;i++)button(grid,i+'月',()=>{const y=Number(year.value);const month=String(y).padStart(4,'0')+'-'+C.pad(i);if(!/^\\d{1,4}$/.test(year.value)||y<1||y>9999){toast('請輸入有效年份。');return;}if(min&&month<min.slice(0,7)){toast('不能早於開始日期。');return;}onSelect(month);m.close();},'');\n  }\n  function pickTime(value,onSelect){\n    const m=modal('選擇時間','24 小時制，可輸入數字或用加減按鈕調整',[{title:'取消',run:x=>x.close()},{title:'選好時間',kind:'primary',run:x=>{const h=Number(hour.value),n=Number(minute.value);if(!/^\\d{1,2}$/.test(hour.value)||!/^\\d{1,2}$/.test(minute.value)||h>23||n>59){error.textContent='請輸入 00:00～23:59。';return;}onSelect(C.pad(h)+':'+C.pad(n));x.close();}}]);\n    const clock=document.createElement('div');clock.className='clock';m.body.append(clock);\n    function number(name,initial,modulus){const col=document.createElement('div');text(col,name,'name');const up=button(col,'＋',()=>adjust(1),'');const field=input(col,initial);field.inputMode='numeric';field.maxLength=2;field.setAttribute('aria-label',name);field.onfocus=()=>field.select();button(col,'−',()=>adjust(-1),'');clock.append(col);function adjust(delta){field.value=C.pad(((Number(field.value)||0)+delta+modulus)%modulus);}return field;}\n    const hour=number('小時',value.slice(0,2),24);const colon=document.createElement('span');colon.className='colon';colon.textContent=':';clock.append(colon);const minute=number('分鐘',value.slice(3),60);\n    label(m.body,'常用時間');const presets=document.createElement('div');presets.className='presets';['現在','09:00','12:00','18:00'].forEach(v=>button(presets,v,()=>{const time=v==='現在'?C.pad(new Date().getHours())+':'+C.pad(new Date().getMinutes()):v;hour.value=time.slice(0,2);minute.value=time.slice(3);},'white'));m.body.append(presets);const error=text(m.body,'','form-error');\n  }\n  function settings(){const m=modal('設定','iPhone 免費版 · 日常清單 '+state.version,[{title:'完成',kind:'primary',run:x=>x.close()}]);button(m.body,'桌面小工具使用說明',widgetHelp);button(m.body,'LINE 加好友與綁定',lineSettings);button(m.body,'LINE 綁定說明',lineHelp);button(m.body,'重新整理與同步',()=>perform({type:'sync'}).catch(()=>{}));button(m.body,'匯出資料備份',()=>perform({type:'backup'}).catch(()=>{}));text(m.body,'待辦與備忘錄保存在這支 iPhone。移除 Scriptable 或清除資料會刪除內容；匯出備份不包含 LINE 憑證。');}\n  function widgetHelp(){const m=modal('把日常清單放到桌面','待辦與全部備忘錄共用空間',[{title:'知道了',kind:'primary',run:x=>x.close()}]);[['1. 使用最新版 Scriptable','需 iOS 17 以上，請先在 App Store 將 Scriptable 更新至 1.8.5 或更新版本。'],['2. 加入大型小工具','回 iPhone 主畫面，長按空白處，點左上「編輯」或「＋」→「加入小工具」→ Scriptable，選大型尺寸並加入。'],['3. 選擇日常清單腳本','長按剛加入的小工具 →「編輯小工具」→「Script」，選擇 Daylist_iOS。點擊動作選「Run Script／執行腳本」。'],['4. 在桌面直接標記完成','點待辦卡片可直接完成；多頁內容用底部左右箭頭切換。記事卡片會開啟編輯畫面。'],['更新與顯示限制','小工具不能像 Android 清單自由捲動，這裡用分頁顯示。定期刷新由 iOS 決定；變更內容後可按 ↻ 重新整理。']].forEach(([h,p])=>guide(m.body,h,p));}\n  function guide(parent,heading,body){const card=document.createElement('section');card.className='guide-card';const h=document.createElement('h3');h.textContent=heading;const p=document.createElement('p');p.textContent=body;card.append(h,p);parent.append(card);}\n  function lineHelp(){const m=modal('LINE 綁定說明','每支手機各自綁定，之後收到自己的待辦提醒',[{title:'知道了',kind:'primary',run:x=>x.close()}]);text(m.body,'綁定服務網址','detail');text(m.body,C.defaultURL,'url');button(m.body,'複製綁定網址',()=>perform({type:'copy',kind:'url'}).catch(()=>{}));[['1. 產生本機綁定碼','在「設定」→「LINE 加好友與綁定」按「產生綁定碼」。'],['2. 複製完整訊息','綁定碼 10 分鐘有效；訊息需包含「綁定」及完整綁定碼。'],['3. 加好友並傳送','加入官方帳號，在這個帳號的私人聊天室貼上訊息並送出。'],['4. 回到日常清單檢查','按「檢查綁定」，再傳送一則測試提醒，確認自己的 LINE 收到訊息。'],['5. 為待辦開啟 LINE 提醒','設定開始日期、時間及提前分鐘數。看到「雲端已排程」才表示伺服器已收到排程。'],['完成與離線','標記完成、刪除或關閉提醒後，需連網同步才能取消尚未發出的雲端提醒；已送出或正在傳送的訊息無法撤回。']].forEach(([h,p])=>guide(m.body,h,p));text(m.body,'所有使用者共用每月最多 200 則。伺服器約每分鐘檢查，尖峰、網路或服務限制可能延遲，並非保證準點。');}\n  function lineSettings(){\n    const m=modal('LINE 加好友與綁定','提醒由伺服器排程，關閉畫面仍可傳送',[{title:'完成',kind:'primary',run:x=>x.close()}]);\n    button(m.body,'查看 LINE 綁定說明',lineHelp,'quiet full');text(m.body,C.defaultURL,'url');\n    const status=text(m.body,state.line.bindingId?'本機已保存綁定，可檢查狀態及傳送測試。':'尚未綁定，請按下方按鈕開始。','status');\n    const code=text(m.body,'','code');\n    async function run(type,b){b.disabled=true;try{const response=await send({type});if(response.code)code.textContent=response.code;status.textContent=response.message||'操作完成';}catch(e){status.textContent=e.message;}finally{b.disabled=false;}}\n    const pair=button(m.body,'產生綁定碼（10 分鐘有效）',()=>run('pair',pair),'primary full');\n    button(m.body,'複製綁定訊息',()=>perform({type:'copy',value:code.textContent}).catch(()=>{}));\n    guide(m.body,'到 LINE 貼上並傳送','先加好友，再將完整訊息傳到官方帳號的私人聊天室。');button(m.body,'加入官方帳號／開啟 LINE',()=>perform({type:'friend'}).catch(()=>{}));\n    guide(m.body,'回到這裡確認','送出綁定訊息後，回來檢查並傳送測試。');\n    const check=button(m.body,'檢查綁定',()=>run('check',check));const test=button(m.body,'傳送一則測試提醒',()=>run('test',test));\n    button(m.body,'解除本機綁定',()=>confirm('解除本機 LINE 綁定？','會停止這支手機尚未送出的 LINE 提醒。',async()=>{await perform({type:'unbind'});status.textContent='已解除本機綁定。';}),'danger full');\n  }\n  $('today').onclick=()=>{selected=state.today;month=selected.slice(0,7);render();};$('previous').onclick=()=>{month=shift(month,-1);selected=month+'-01';render();};$('next').onclick=()=>{month=shift(month,1);selected=month+'-01';render();};$('monthTitle').onclick=()=>pickDate(selected,day=>{selected=day;month=day.slice(0,7);render();});$('addTask').onclick=()=>editor();$('addMemo').onclick=()=>editor(null,true);$('settings').onclick=settings;\n  document.addEventListener('keydown',event=>{if(event.key==='Escape'&&stack.length)stack.at(-1).close();});\n})();\n</script>\n</body></html>\n";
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
