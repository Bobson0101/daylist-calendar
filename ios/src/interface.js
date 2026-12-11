(() => {
  const C=DaylistCore;
  const $=id=>document.getElementById(id);
  const esc=value=>String(value??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'",'&#39;');
  const pale=hex=>'#'+[1,3,5].map(offset=>Math.round(parseInt(hex.slice(offset,offset+2),16)*.12+255*.88).toString(16).padStart(2,'0')).join('');
  let state=null,selected=C.dayString(new Date()),month=selected.slice(0,7),draftSerial=0,toastTimer;
  let stack=[];
  function visibleViewport(){if(window.visualViewport){document.documentElement.style.setProperty('--visible-height',window.visualViewport.height+'px');document.documentElement.style.setProperty('--visible-top',window.visualViewport.offsetTop+'px');}}
  if(window.visualViewport){window.visualViewport.addEventListener('resize',visibleViewport);window.visualViewport.addEventListener('scroll',visibleViewport);visibleViewport();}
  const send=data=>DaylistBridge.send(data);
  DaylistBridge.onState(value=>{state=value;render();});
  window.__boot=data=>{state=data;selected=data.today;month=selected.slice(0,7);render();if(data.open){const task=state.tasks.find(t=>t.id===data.open);if(task)editor(task);}window.__daylistReady=true;const loading=$('startup');if(loading)loading.hidden=true;};
  function toast(value){$('toast').textContent=value;$('toast').classList.add('visible');clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('toast').classList.remove('visible'),4200);}
  async function perform(data){try{const result=await send(data);if(result.message)toast(result.message);return result;}catch(error){toast(error.message);throw error;}}
  function calendar(container,current,chosen,tasks,onSelect,min=''){
    const first=current+'-01';const start=C.plus(first,-C.date(first).getUTCDay());
    const end=new Date(current+'-01T12:00:00Z');end.setUTCMonth(end.getUTCMonth()+1);end.setUTCDate(0);
    const count=Math.ceil((C.date(first).getUTCDay()+end.getUTCDate())/7)*7;
    const lines=C.lines(tasks,start,count);
    container.innerHTML='';
    for(let i=0;i<count;i++){
      const day=C.plus(start,i),button=document.createElement('button');
      button.type='button';button.className='date'+(day.slice(0,7)!==current?' out':'')+(day===chosen?' selected':'')+(day===state.today?' today':'');
      button.dataset.day=day;button.disabled=!!min&&day<min;
      button.setAttribute('aria-label',day.replaceAll('-','/')+(day===chosen?'，已選取':''));
      button.innerHTML='<span class="number">'+Number(day.slice(-2))+'</span>'+(tasks.length?'<span class="lines">'+C.colors.map((color,index)=>'<span class="line" style="background:'+(lines[i][index]?color:'transparent')+'"></span>').join('')+'</span>':'');
      button.onclick=()=>onSelect(day);container.append(button);
    }
  }
  function render(){
    if(!state)return;
    $('monthTitle').textContent=Number(month.slice(0,4))+'年 '+Number(month.slice(5))+'月';
    calendar($('dates'),month,selected,state.tasks,day=>{selected=day;month=day.slice(0,7);render();});
    const tasks=state.tasks.filter(t=>!t.memo&&C.includes(t,selected)).sort((a,b)=>(a.time||'99:99').localeCompare(b.time||'99:99'));
    const memos=state.tasks.filter(t=>t.memo&&C.includes(t,selected)).sort((a,b)=>b.updatedAt-a.updatedAt);
    const done=tasks.filter(t=>t.done).length;
    $('dayHeading').textContent=selected===state.today?'今天的待辦／備忘錄':Number(selected.slice(5,7))+'月'+Number(selected.slice(8))+'日的清單';
    $('count').textContent=(tasks.length-done)+' 項未完成';
    $('detail').textContent=selected.replaceAll('-','/')+' · 待辦 '+done+'/'+tasks.length+' · 備忘錄 '+memos.length;
    $('banner').textContent=state.pending&&state.line.bindingId?'還有 '+state.pending+' 筆 LINE 變更待同步。'+(state.syncError||'請保持畫面開啟，或到設定按「重新整理與同步」。')+' 離線時，先前雲端提醒仍可能發送。':state.notificationError||state.syncError||(state.notificationPending?'手機通知設定中，請保持畫面開啟片刻。':'');
    $('items').innerHTML='';
    if(!tasks.length&&!memos.length)$('items').innerHTML='<div class="empty"><strong>這一天還沒有安排</strong><p>用下方按鈕新增待辦或備忘錄。</p></div>';
    tasks.filter(t=>!t.done).forEach(card);
    if(memos.length){section('備忘錄 · '+memos.length);memos.forEach(card);}
    if(done){section('已完成');tasks.filter(t=>t.done).forEach(card);}
  }
  function section(value){const node=document.createElement('div');node.className='section-name';node.textContent=value;$('items').append(node);}
  function card(task){
    const row=document.createElement('article');row.className='task'+(task.memo?' memo':'')+(task.done?' done':'');row.style.background=pale(task.color);row.dataset.id=task.id;
    const stripe=document.createElement('span');stripe.className='stripe';stripe.style.background=task.color;row.append(stripe);
    if(!task.memo){const check=document.createElement('button');check.className='check';check.textContent=task.done?'☑':'▢';check.style.color=task.color;check.setAttribute('aria-label',(task.done?'恢復待辦：':'標示完成：')+task.title);check.onclick=()=>perform({type:'done',id:task.id,done:!task.done}).catch(()=>{});row.append(check);}
    const copy=document.createElement('button');copy.className='copy';copy.setAttribute('aria-label','編輯'+(task.memo?'備忘錄':'待辦')+'：'+task.title);
    copy.innerHTML='<h3>'+esc(task.title)+'</h3><p style="color:'+task.color+'">'+esc(C.range(task)+(task.time?' · '+task.time:''))+'</p>'+(task.note?'<p class="note">'+esc(task.note)+'</p>':'')+(task.reminder?'<p>'+esc(task.done?'通知已取消':'通知 '+task.reminder.replace('T',' '))+'</p>':'')+(task.lineMinutes>=0?'<p>'+esc(task.done?'LINE 已取消':task.lineStatus||'LINE 提前 '+task.lineMinutes+' 分鐘')+'</p>':'')+(task.notificationError?'<p>'+esc(task.notificationError)+'</p>':'');
    copy.onclick=()=>editor(task);row.append(copy);$('items').append(row);
  }
  function shift(value,delta){const date=C.date(value+'-01');date.setUTCMonth(date.getUTCMonth()+delta);return date.toISOString().slice(0,7);}
  function modal(title,subtitle='',actions=[]){
    const overlay=document.createElement('div');overlay.className='overlay';
    overlay.innerHTML='<section class="panel" role="dialog" aria-modal="true" aria-label="'+esc(title)+'"><div class="panel-head"><div class="panel-title"><h2>'+esc(title)+'</h2><button class="dismiss" aria-label="關閉">×</button></div>'+(subtitle?'<p>'+esc(subtitle)+'</p>':'')+'</div><div class="panel-body"></div><div class="panel-actions"></div></section>';
    const item={overlay,body:overlay.querySelector('.panel-body'),actions:overlay.querySelector('.panel-actions'),previous:document.activeElement};
    item.close=()=>{overlay.remove();stack=stack.filter(x=>x!==item);if(stack.length)stack.at(-1).overlay.hidden=false;item.previous?.focus();};
    overlay.querySelector('.dismiss').onclick=item.close;
    if(stack.length)stack.at(-1).overlay.hidden=true;
    stack.push(item);$('modals').append(overlay);
    for(const action of actions){const button=document.createElement('button');button.textContent=action.title;button.className=action.kind||'';button.onclick=()=>action.run(item,button);item.actions.append(button);}
    return item;
  }
  function button(parent,title,run,kind='full',id=''){const b=document.createElement('button');b.type='button';b.className=kind;b.textContent=title;if(id)b.id=id;b.onclick=run;parent.append(b);return b;}
  function label(parent,title){const node=document.createElement('label');node.textContent=title;parent.append(node);}
  function text(parent,value,kind='hint'){const p=document.createElement('p');p.className=kind;p.textContent=value;parent.append(p);return p;}
  function input(parent,value,hint='',multiline=false){const field=document.createElement(multiline?'textarea':'input');field.value=value||'';field.placeholder=hint;parent.append(field);return field;}
  function switchRow(parent,title,initial,onChange){const b=document.createElement('button');b.type='button';b.className='toggle-row quiet full';b.setAttribute('role','switch');b.setAttribute('aria-checked',String(initial));b.innerHTML='<span>'+esc(title)+'</span><span class="switch" aria-hidden="true"></span>';b.onclick=()=>{const value=b.getAttribute('aria-checked')!=='true';b.setAttribute('aria-checked',String(value));onChange(value);};parent.append(b);return b;}
  function editor(task=null,memo=false){
    if(task)memo=task.memo;
    const data=task?{...task}:{id:'ios-'+Date.now().toString(36)+'-'+(++draftSerial)+'-'+Math.random().toString(36).slice(2,12),revision:0,title:'',note:'',day:selected,endDay:selected,time:'',memo,color:C.colors[0],reminder:'',lineMinutes:-1};
    const save=async(item,b)=>{b.disabled=true;b.textContent='儲存中…';error.textContent='';try{
      data.title=title.value;data.note=note.value;data.lineMinutes=lineOn?Number(lead.value):-1;
      if(lineOn&&!/^\d{1,6}$/.test(lead.value))throw new Error('請輸入 0～525600 分鐘。');
      C.save({tasks:JSON.parse(JSON.stringify(state.tasks)),deleted:[],pending:[],line:state.line},data,data.id);
      const response=await send({type:'save',task:data});selected=data.day;month=selected.slice(0,7);item.close();render();toast(response.message||'已儲存');
    }catch(e){error.textContent=e.message;error.scrollIntoView({block:'nearest'});}finally{b.disabled=false;b.textContent='儲存';}};
    const actions=[{title:'取消',run:item=>item.close()},{title:'儲存',kind:'primary',run:save}];
    if(task)actions.unshift({title:'刪除',kind:'danger',run:()=>confirm('刪除'+(memo?'這則備忘錄？':'這項待辦？'),task.title,async()=>{await perform({type:'delete',id:task.id});m.close();})});
    const m=modal((task?'編輯':'新增')+(memo?'備忘錄':'待辦'),memo?'留下想法，在主畫面與小工具隨時接著寫':'安排日期、選顏色，設定適合你的提醒',actions);
    const title=input(m.body,data.title,memo?'標題（可留空）':'要做什麼？');title.id='taskTitle';title.maxLength=160;
    const note=document.createElement('textarea');note.value=data.note;note.maxLength=2000;note.placeholder=memo?'在這裡寫下想法、會議紀錄或提醒自己的話…':'補充細節、地點或準備事項';
    if(memo){note.className='notebook';note.style.marginTop='12px';m.body.append(note);text(m.body,'所有備忘錄會持續保留在小工具；點開即可再次編輯。');}
    label(m.body,'開始日期');const start=button(m.body,data.day.replaceAll('-','/'),()=>pickDate(data.day,day=>{const single=data.day===data.endDay;data.day=day;if(single||data.endDay<day)data.endDay=day;refresh();}),'field-button','startDate');
    label(m.body,'結束日期');const end=button(m.body,data.endDay.replaceAll('-','/'),()=>pickDate(data.endDay,day=>{data.endDay=day;refresh();},data.day),'field-button','endDate');
    text(m.body,'單日與跨天都顯示細色線，包含開始與結束日。');
    let lineOn=data.lineMinutes>=0;
    if(!memo){
      label(m.body,'開始時間（選填）');const time=button(m.body,data.time||'不指定時間',()=>pickTime(data.time||'09:00',value=>{data.time=value;time.textContent=value;}),'field-button','startTime');
      button(m.body,'清除開始時間',()=>{data.time='';time.textContent='不指定時間';},'quiet full');
      const tomorrow=new Date(Date.now()+3600000);let remindValue=data.reminder||C.dayString(tomorrow)+'T'+C.pad(tomorrow.getHours())+':'+C.pad(tomorrow.getMinutes());
      const reminderPanel=document.createElement('div');reminderPanel.className='subpanel';reminderPanel.hidden=!data.reminder;
      switchRow(m.body,'通知提醒（一次）',!!data.reminder,on=>{data.reminder=on?remindValue:'';reminderPanel.hidden=!on;});
      const rd=button(reminderPanel,remindValue.slice(0,10).replaceAll('-','/'),()=>pickDate(remindValue.slice(0,10),value=>{remindValue=value+remindValue.slice(10);data.reminder=remindValue;rd.textContent=value.replaceAll('-','/');}),'full white');
      const rt=button(reminderPanel,remindValue.slice(11),()=>pickTime(remindValue.slice(11),value=>{remindValue=remindValue.slice(0,11)+value;data.reminder=remindValue;rt.textContent=value;}),'full white');
      text(reminderPanel,'由 iPhone 系統安排通知；請允許 Scriptable 通知。完成、刪除或關閉提醒會取消尚未發出的通知。');m.body.append(reminderPanel);
    }
    label(m.body,'事項顏色');const colors=document.createElement('div');colors.className='colors';m.body.append(colors);
    function colorButtons(){colors.innerHTML='';C.colors.forEach((color,i)=>{const b=button(colors,(color===data.color?'✓ ':'')+C.names[i],()=>{data.color=color;colorButtons();},'');b.style.background=color===data.color?color:pale(color);b.style.color=color===data.color?'white':color;b.setAttribute('aria-pressed',String(color===data.color));});}colorButtons();
    let lead={value:'15'};
    if(!memo){
      const linePanel=document.createElement('div');linePanel.className='subpanel';linePanel.hidden=!lineOn;
      switchRow(m.body,'LINE 訊息提醒',lineOn,on=>{lineOn=on;linePanel.hidden=!on;});
      label(linePanel,'提前多久傳送（分鐘）');lead=input(linePanel,String(data.lineMinutes>=0?data.lineMinutes:15));lead.inputMode='numeric';lead.maxLength=6;lead.id='lineMinutes';
      const presets=document.createElement('div');presets.className='presets';[[15,'15 分'],[30,'30 分'],[60,'1 小時'],[1440,'1 天']].forEach(([value,name])=>button(presets,name,()=>{lead.value=String(value);},'white'));linePanel.append(presets);
      text(linePanel,state.line.bindingId?(state.line.cloudReady?'已綁定。提醒同步到伺服器後，關閉畫面仍可傳送。':'已綁定，但服務尚未啟用 iPhone 雲端排程。'):'請先到設定完成 LINE 綁定。');
      button(linePanel,'LINE 綁定設定',lineSettings,'full white');text(linePanel,'共用服務所有人每月合計最多 200 則。完成事項時需連網同步，才能取消伺服器尚未發出的提醒。');m.body.append(linePanel);
      label(m.body,'備註（選填）');m.body.append(note);
    }
    const error=text(m.body,'','form-error');error.setAttribute('role','alert');
    function refresh(){start.textContent=data.day.replaceAll('-','/');end.textContent=data.endDay.replaceAll('-','/');}
  }
  function confirm(title,detail,run){const m=modal(title,'',[{title:'取消',run:x=>x.close()},{title:'確認',kind:'danger',run:async(x,b)=>{b.disabled=true;try{await run();x.close();}catch{}finally{b.disabled=false;}}}]);text(m.body,detail,'');}
  function pickDate(value,onSelect,min=''){
    let chosen=value,current=value.slice(0,7);
    const m=modal('選擇日期','點年月可快速切換',[{title:'取消',run:x=>x.close()},{title:'選好日期',kind:'primary',run:x=>{onSelect(chosen);x.close();}}]);
    const selectedLabel=text(m.body,chosen.replaceAll('-','/'),'picker-selected');
    const nav=document.createElement('div');nav.className='months';m.body.append(nav);
    const prev=button(nav,'‹',()=>{current=shift(current,-1);refresh();},'');
    const title=button(nav,'',()=>pickMonth(current,month=>{current=month;refresh();},min),'');title.style.fontSize='16px';title.style.flex='1';
    button(nav,'›',()=>{current=shift(current,1);refresh();},'');
    const names=document.createElement('div');names.className='weekdays';names.innerHTML=['日','一','二','三','四','五','六'].map(n=>'<span>'+n+'</span>').join('');m.body.append(names);
    const grid=document.createElement('div');grid.className='dates picker-grid';m.body.append(grid);
    function refresh(){title.textContent=Number(current.slice(0,4))+'年 '+Number(current.slice(5))+'月 ⌄';prev.disabled=!!min&&current<=min.slice(0,7);selectedLabel.textContent=chosen.replaceAll('-','/');calendar(grid,current,chosen,[],day=>{chosen=day;current=day.slice(0,7);refresh();},min);}refresh();
  }
  function pickMonth(value,onSelect,min=''){
    const m=modal('快速選擇年月','輸入年份，再點月份',[{title:'取消',run:x=>x.close()}]);const year=input(m.body,value.slice(0,4),'年份');year.inputMode='numeric';year.maxLength=4;
    const grid=document.createElement('div');grid.className='year-months';m.body.append(grid);
    for(let i=1;i<=12;i++)button(grid,i+'月',()=>{const y=Number(year.value);const month=String(y).padStart(4,'0')+'-'+C.pad(i);if(!/^\d{1,4}$/.test(year.value)||y<1||y>9999){toast('請輸入有效年份。');return;}if(min&&month<min.slice(0,7)){toast('不能早於開始日期。');return;}onSelect(month);m.close();},'');
  }
  function pickTime(value,onSelect){
    const m=modal('選擇時間','24 小時制，可輸入數字或用加減按鈕調整',[{title:'取消',run:x=>x.close()},{title:'選好時間',kind:'primary',run:x=>{const h=Number(hour.value),n=Number(minute.value);if(!/^\d{1,2}$/.test(hour.value)||!/^\d{1,2}$/.test(minute.value)||h>23||n>59){error.textContent='請輸入 00:00～23:59。';return;}onSelect(C.pad(h)+':'+C.pad(n));x.close();}}]);
    const clock=document.createElement('div');clock.className='clock';m.body.append(clock);
    function number(name,initial,modulus){const col=document.createElement('div');text(col,name,'name');const up=button(col,'＋',()=>adjust(1),'');const field=input(col,initial);field.inputMode='numeric';field.maxLength=2;field.setAttribute('aria-label',name);field.onfocus=()=>field.select();button(col,'−',()=>adjust(-1),'');clock.append(col);function adjust(delta){field.value=C.pad(((Number(field.value)||0)+delta+modulus)%modulus);}return field;}
    const hour=number('小時',value.slice(0,2),24);const colon=document.createElement('span');colon.className='colon';colon.textContent=':';clock.append(colon);const minute=number('分鐘',value.slice(3),60);
    label(m.body,'常用時間');const presets=document.createElement('div');presets.className='presets';['現在','09:00','12:00','18:00'].forEach(v=>button(presets,v,()=>{const time=v==='現在'?C.pad(new Date().getHours())+':'+C.pad(new Date().getMinutes()):v;hour.value=time.slice(0,2);minute.value=time.slice(3);},'white'));m.body.append(presets);const error=text(m.body,'','form-error');
  }
  function settings(){const m=modal('設定','iPhone 免費版 · 日常清單 '+state.version,[{title:'完成',kind:'primary',run:x=>x.close()}]);button(m.body,'桌面小工具使用說明',widgetHelp);button(m.body,'LINE 加好友與綁定',lineSettings);button(m.body,'LINE 綁定說明',lineHelp);button(m.body,'重新整理與同步',()=>perform({type:'sync'}).catch(()=>{}));button(m.body,'匯出資料備份',()=>perform({type:'backup'}).catch(()=>{}));text(m.body,'待辦與備忘錄保存在這支 iPhone。移除 Scriptable 或清除資料會刪除內容；匯出備份不包含 LINE 憑證。');}
  function widgetHelp(){const m=modal('把日常清單放到桌面','待辦與全部備忘錄共用空間',[{title:'知道了',kind:'primary',run:x=>x.close()}]);[['1. 使用最新版 Scriptable','需 iOS 17 以上，請先在 App Store 將 Scriptable 更新至 1.8.5 或更新版本。'],['2. 加入大型小工具','回 iPhone 主畫面，長按空白處，點左上「編輯」或「＋」→「加入小工具」→ Scriptable，選大型尺寸並加入。'],['3. 選擇日常清單腳本','長按剛加入的小工具 →「編輯小工具」→「Script」，選擇 Daylist_iOS。點擊動作選「Run Script／執行腳本」。'],['4. 在桌面直接標記完成','點待辦卡片可直接完成；多頁內容用底部左右箭頭切換。記事卡片會開啟編輯畫面。'],['更新與顯示限制','小工具不能像 Android 清單自由捲動，這裡用分頁顯示。定期刷新由 iOS 決定；變更內容後可按 ↻ 重新整理。']].forEach(([h,p])=>guide(m.body,h,p));}
  function guide(parent,heading,body){const card=document.createElement('section');card.className='guide-card';const h=document.createElement('h3');h.textContent=heading;const p=document.createElement('p');p.textContent=body;card.append(h,p);parent.append(card);}
  function lineHelp(){const m=modal('LINE 綁定說明','每支手機各自綁定，之後收到自己的待辦提醒',[{title:'知道了',kind:'primary',run:x=>x.close()}]);text(m.body,'綁定服務網址','detail');text(m.body,C.defaultURL,'url');button(m.body,'複製綁定網址',()=>perform({type:'copy',kind:'url'}).catch(()=>{}));[['1. 產生本機綁定碼','在「設定」→「LINE 加好友與綁定」按「產生綁定碼」。'],['2. 複製完整訊息','綁定碼 10 分鐘有效；訊息需包含「綁定」及完整綁定碼。'],['3. 加好友並傳送','加入官方帳號，在這個帳號的私人聊天室貼上訊息並送出。'],['4. 回到日常清單檢查','按「檢查綁定」，再傳送一則測試提醒，確認自己的 LINE 收到訊息。'],['5. 為待辦開啟 LINE 提醒','設定開始日期、時間及提前分鐘數。看到「雲端已排程」才表示伺服器已收到排程。'],['完成與離線','標記完成、刪除或關閉提醒後，需連網同步才能取消尚未發出的雲端提醒；已送出或正在傳送的訊息無法撤回。']].forEach(([h,p])=>guide(m.body,h,p));text(m.body,'所有使用者共用每月最多 200 則。伺服器約每分鐘檢查，尖峰、網路或服務限制可能延遲，並非保證準點。');}
  function lineSettings(){
    const m=modal('LINE 加好友與綁定','提醒由伺服器排程，關閉畫面仍可傳送',[{title:'完成',kind:'primary',run:x=>x.close()}]);
    button(m.body,'查看 LINE 綁定說明',lineHelp,'quiet full');text(m.body,C.defaultURL,'url');
    const status=text(m.body,state.line.bindingId?'本機已保存綁定，可檢查狀態及傳送測試。':'尚未綁定，請按下方按鈕開始。','status');
    const code=text(m.body,'','code');
    async function run(type,b){b.disabled=true;try{const response=await send({type});if(response.code)code.textContent=response.code;status.textContent=response.message||'操作完成';}catch(e){status.textContent=e.message;}finally{b.disabled=false;}}
    const pair=button(m.body,'產生綁定碼（10 分鐘有效）',()=>run('pair',pair),'primary full');
    button(m.body,'複製綁定訊息',()=>perform({type:'copy',value:code.textContent}).catch(()=>{}));
    guide(m.body,'到 LINE 貼上並傳送','先加好友，再將完整訊息傳到官方帳號的私人聊天室。');button(m.body,'加入官方帳號／開啟 LINE',()=>perform({type:'friend'}).catch(()=>{}));
    guide(m.body,'回到這裡確認','送出綁定訊息後，回來檢查並傳送測試。');
    const check=button(m.body,'檢查綁定',()=>run('check',check));const test=button(m.body,'傳送一則測試提醒',()=>run('test',test));
    button(m.body,'解除本機綁定',()=>confirm('解除本機 LINE 綁定？','會停止這支手機尚未送出的 LINE 提醒。',async()=>{await perform({type:'unbind'});status.textContent='已解除本機綁定。';}),'danger full');
  }
  $('today').onclick=()=>{selected=state.today;month=selected.slice(0,7);render();};$('previous').onclick=()=>{month=shift(month,-1);selected=month+'-01';render();};$('next').onclick=()=>{month=shift(month,1);selected=month+'-01';render();};$('monthTitle').onclick=()=>pickDate(selected,day=>{selected=day;month=day.slice(0,7);render();});$('addTask').onclick=()=>editor();$('addMemo').onclick=()=>editor(null,true);$('settings').onclick=settings;
  document.addEventListener('keydown',event=>{if(event.key==='Escape'&&stack.length)stack.at(-1).close();});
})();
