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
