# Daylist iOS Scriptable 1.0.3

完整腳本為 [Daylist_iOS.js](Daylist_iOS.js)，包含自訂主畫面、記事本、互動小工具與 LINE 雲端排程同步。匯入前，先設定自己的 LINE 服務網址；此儲存庫使用 `.invalid` 範例，不會連到原作者的服務。

修改 `src/core.js` 的 `defaultURL` 後，在專案根目錄執行：

```bash
python3 ios/build.py
```

產物同時寫入 `ios/Daylist_iOS.js` 與 `ios/build/Daylist_iOS.js`；`ios/build/preview.html` 用於網頁預覽，不能取代 Scriptable 執行環境。

本資料夾的測試：

```bash
node --test test/*.test.mjs
```

共用後端與測試在根目錄 [server](../server/README.md)，全部 JavaScript 測試可在根目錄執行 `npm test`。

1.0.3 使用完整字典一次設定 Request.headers，避免原生橋接字典副本造成 Authorization 漏送。保留 1.0.2 的啟動與儲存修正。清單目錄、安裝 ID、Keychain 名稱及 schema 1 均沿用。

完整操作見 [iOS 安裝](../docs/IOS_SETUP.md)。`test/browser_check.py` 是可選的 Playwright 檢查腳本，本次未執行；不能將 API 模擬測試視為 iPhone 實機驗證。
