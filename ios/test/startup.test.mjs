import {test} from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../src/startup.js',import.meta.url),'utf8');

function page(data,boot){
  const listeners=new Map(),elements=new Map(['startup','startupTitle','startupMessage','startupError'].map(id=>[id,{hidden:false,textContent:''}]));
  elements.set('daylist-data',{textContent:JSON.stringify(data)});
  const window={__boot:boot,addEventListener:(name,callback)=>listeners.set(name,callback)};
  const document={getElementById:id=>elements.get(id),addEventListener:(name,callback)=>listeners.set(name,callback)};
  vm.runInNewContext(source,{window,document,JSON,String,Error});
  return {window,elements,fire:name=>listeners.get(name)(),listeners};
}
test('HTML initializes itself once the document is loaded without a native boot evaluation',()=>{
  let actual;
  const p=page({today:'2026-12-10',tasks:[]},value=>actual=value);
  p.fire('DOMContentLoaded');
  assert.equal(actual.today,'2026-12-10');
});
test('a missing or broken UI bootstrap displays a readable error instead of an empty screen',()=>{
  const p=page({today:'2026-12-10'},undefined);p.fire('DOMContentLoaded');
  assert.equal(p.elements.get('startup').hidden,false);
  assert.match(p.elements.get('startupError').textContent,/啟動畫面未完整載入/);
});
test('script errors expose only the readable message on the startup card',()=>{
  const p=page(null,()=>{});p.listeners.get('error')({message:'測試錯誤',lineno:3});
  assert.match(p.elements.get('startupError').textContent,/測試錯誤/);
  assert.match(p.elements.get('startupTitle').textContent,/暫時無法開啟/);
});
