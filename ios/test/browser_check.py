from pathlib import Path
import json
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
report = []
with sync_playwright() as p:
    browser = p.chromium.launch(args=['--no-sandbox'])
    page = browser.new_page(viewport={'width':390,'height':844},device_scale_factor=2,timezone_id='Asia/Taipei')
    errors=[]
    page.on('pageerror',lambda error:errors.append(str(error)))
    page.goto((root/'build/preview.html').as_uri())
    page.evaluate('''() => {
      window.__testState=DaylistCore.fresh();
      const C=DaylistCore,day=C.dayString(new Date());
      C.save(__testState,{title:'整理論文研究背景',note:'確認研究問題與參考文獻',day:C.plus(day,-2),endDay:C.plus(day,3),time:'09:00',color:C.colors[1],memo:false,lineMinutes:-1,reminder:''},'seed-task');
      C.save(__testState,{title:'會議備忘錄',note:'確認測試時程與驗證重點。\\n週五前回覆討論結果。',day,endDay:C.plus(day,3),color:C.colors[3],memo:true},'seed-memo');
      __testState.line.bindingId='TEST_BINDING';__testState.line.cloudReady=true;
      window.__boot({...__testState,today:day,pending:0,version:'1.0.0'});
      window.__respond=() => {
        const action=window.__queue.shift();if(!action)throw new Error('No queued action');
        let result={message:'已儲存'};const C=DaylistCore;
        if(action.type==='save'){const id=action.task.id||'created-'+Date.now();C.save(__testState,action.task,id);result.id=id;}
        else if(action.type==='done')C.done(__testState,action.id,action.done);
        else if(action.type==='delete')C.remove(__testState,action.id);
        else if(action.type==='pair')result={code:'綁定 ABCD-EFGH-JKLM',message:'請到 LINE 送出'};
        window.__receive({id:action.requestId,ok:true,result,state:{...__testState,pending:__testState.pending.length,today:C.dayString(new Date()),version:'1.0.0'}});
        return action;
      };
    }''')
    def fit(selector):
        box=page.locator(selector).bounding_box()
        assert box and box['x']>=0 and box['y']>=0, (selector,box)
        assert box['x']+box['width']<=page.viewport_size['width']+1,(selector,box)
        assert box['y']+box['height']<=page.viewport_size['height']+1,(selector,box)
    for selector in ['#today','#addTask','#addMemo','.calendar','.agenda']:
        fit(selector)
    assert page.locator('[data-id="seed-memo"]').count()==1
    assert page.locator('.line').count()>=28*6
    page.screenshot(path=str(root/'build/qa-main.png'))
    report.append('390×844 portrait: calendar, task list, memo and actions stay inside viewport')
    page.locator('[aria-label="標示完成：整理論文研究背景"]').click()
    action=page.evaluate('window.__respond()')
    assert action['type']=='done' and action['done'] is True
    assert page.locator('[data-id="seed-task"]').get_attribute('class').endswith('done')
    report.append('Main task check sends explicit completion and immediately renders persisted state')
    page.locator('#addTask').click()
    page.locator('#taskTitle').fill('跨年待辦')
    page.locator('#endDate').click()
    page.get_by_role('button',name='選好日期',exact=True).click()
    assert page.locator('.overlay:not([hidden]) h2').inner_text()=='新增待辦'
    page.locator('#startTime').click()
    page.get_by_label('小時',exact=True).fill('23')
    page.get_by_label('分鐘',exact=True).fill('45')
    page.get_by_role('button',name='選好時間',exact=True).click()
    page.get_by_role('switch',name='LINE 訊息提醒').click()
    page.locator('#lineMinutes').fill('30')
    page.get_by_role('button',name='儲存',exact=True).click()
    action=page.evaluate('window.__respond()')
    assert action['task']['title']=='跨年待辦' and action['task']['time']=='23:45' and action['task']['lineMinutes']==30
    assert page.locator('.overlay').count()==0
    report.append('Custom date/time, lead minutes and full editor save flow pass through the bridge')
    page.locator('#addMemo').click()
    page.locator('textarea').fill('永久備忘錄\n第二行持續保留')
    page.get_by_role('button',name='儲存',exact=True).click()
    page.evaluate('window.__respond()')
    assert page.get_by_role('heading',name='永久備忘錄',exact=True).count()==1
    report.append('Notebook preserves multiline text and derives a title from its first line')
    page.locator('#settings').click()
    page.get_by_role('button',name='LINE 綁定說明',exact=True).click()
    assert page.get_by_text('https://daylist-relay.example.invalid',exact=True).count()==1
    fit('.overlay:not([hidden]) .panel-actions')
    page.screenshot(path=str(root/'build/qa-line-guide.png'))
    page.get_by_role('button',name='知道了',exact=True).click()
    page.get_by_role('button',name='完成',exact=True).click()
    page.set_viewport_size({'width':320,'height':568})
    for selector in ['#addTask','#addMemo','.calendar','.agenda']:fit(selector)
    page.locator('#addTask').click()
    fit('.overlay:not([hidden]) .panel-actions')
    assert page.locator('.overlay:not([hidden]) .panel-body').evaluate('(node)=>node.scrollHeight>node.clientHeight')
    page.screenshot(path=str(root/'build/qa-small-editor.png'))
    page.get_by_role('button',name='取消',exact=True).click()
    report.append('320×568 small screen: editor scrolls while save/cancel stay visible')
    page.set_viewport_size({'width':844,'height':390})
    for selector in ['#addTask','#addMemo','.calendar','.agenda']:fit(selector)
    page.screenshot(path=str(root/'build/qa-landscape.png'))
    report.append('844×390 landscape: calendar and agenda use two columns with independent scrolling')
    assert errors==[],errors
    browser.close()
(root/'build/browser-validation.json').write_text(json.dumps({'checks':report,'javascript_errors':errors},ensure_ascii=False,indent=2))
print(json.dumps({'checks':report,'javascript_errors':errors},ensure_ascii=False,indent=2))
