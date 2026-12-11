const DaylistBridge = (() => {
  let serial=0;
  let onState=()=>{};
  const pending=new Map();
  window.__queue=[];
  function send(data) {
    const requestId=++serial;
    const message=JSON.parse(JSON.stringify({...data,requestId}));
    return new Promise((resolve,reject)=>{
      const timer=setTimeout(()=>{
        pending.delete(requestId);
        reject(new Error(data.type==='save'?'未收到儲存確認，輸入內容仍保留。請先關閉表單查看清單，再重新操作。':'未收到回應，請稍後再試。'));
      },data.type==='save'?12000:30000);
      pending.set(requestId,{resolve,reject,timer});
      window.__queue.push(message);
    });
  }
  function receive(message) {
    const handler=pending.get(message.id);
    if(handler){
      clearTimeout(handler.timer);
      pending.delete(message.id);
      if(message.ok)handler.resolve(message.result || {});
      else handler.reject(new Error(message.error || '操作失敗，請重試。'));
    }
    if(message.state){
      try{onState(message.state);}
      catch(error){if(typeof window.__showStartupError==='function')window.__showStartupError(error.message);}
    }
    return 'ok';
  }
  window.__receive=receive;
  return {send,receive,onState:listener=>{onState=listener;}};
})();
