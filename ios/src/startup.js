(() => {
  window.__daylistReady=false;
  window.__showStartupError=value=>{
    const apply=()=>{
      const screen=document.getElementById('startup');
      if(!screen)return;
      screen.hidden=false;
      document.getElementById('startupTitle').textContent='日常清單暫時無法開啟';
      document.getElementById('startupMessage').textContent='請保留原有資料，將下方錯誤文字提供給我。';
      document.getElementById('startupError').textContent=String(value || '未知的載入錯誤');
    };
    if(document.getElementById('startup'))apply();
    else document.addEventListener('DOMContentLoaded',apply,{once:true});
  };
  window.addEventListener('error',event=>window.__showStartupError((event.message || '畫面載入失敗')+(event.lineno?'（第 '+event.lineno+' 行）':'')));
  window.addEventListener('unhandledrejection',event=>window.__showStartupError(event.reason?.message || event.reason || '操作未完成，請重新執行。'));
  document.addEventListener('DOMContentLoaded',()=>{
    try{
      const element=document.getElementById('daylist-data');
      const data=element?JSON.parse(element.textContent):null;
      if(data){
        if(typeof window.__boot!=='function')throw new Error('啟動畫面未完整載入，請重新匯入完整腳本。');
        window.__boot(data);
      }
    }catch(error){window.__showStartupError(error.message);}
  },{once:true});
})();
