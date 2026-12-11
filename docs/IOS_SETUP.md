# iPhone 安裝與桌面小工具

使用 iOS 17 以上及 Scriptable 1.8.5 以上。由 [App Store](https://apps.apple.com/tw/app/scriptable/id1405459188) 安裝 Scriptable，開啟一次。這個方案不需要另外申請 Apple Developer 付費會員；Scriptable 與平台規則以商店當時資訊為準。

## 管理者先設定服務網址

1. 依 [伺服器設定](SERVER_SETUP.md) 部署。
2. 修改 `ios/src/core.js` 中的 `defaultURL`，換成部署後完整 HTTPS 網址，不含結尾路徑。
3. 在專案根目錄執行 `python3 ios/build.py`，把新產生的 `ios/Daylist_iOS.js` 交給使用者。

不使用 LINE 時可先操作月曆、待辦、記事本及本機通知，綁定服務需完成設定後才能使用。

## 匯入腳本

1. 在 iPhone 下載管理者設定好的 `Daylist_iOS.js`。
2. 開啟「檔案」App→下方「瀏覽」→「下載項目」。
3. 長按檔案→「搬移」，返回「位置」→點「iCloud 雲碟」→「Scriptable」資料夾→右上「搬移」。更新時取代同名檔案。
4. 回到 Scriptable，開啟 `Daylist_iOS`。若看到程式碼編輯器，點 ▶ 執行。

Scriptable 是 iCloud 雲碟內的資料夾，不一定會出現在「搬移」的第一層位置清單。若雲碟裡也沒有，先確認 iPhone 的 iCloud 雲碟及 Scriptable 的 iCloud 使用已啟用，再開啟 Scriptable。

不使用 iCloud 時，也可將完整腳本內容複製到剪貼簿，在 Scriptable 的「＋」新增腳本、貼上全部程式，將名稱設為 `Daylist_iOS` 並完成儲存。更新已有腳本時，以編輯該腳本、全選後貼上新版內容的方式替換。應複製檔案內完整文字，不能只複製檔案名稱或連結。

官方說明：[Scriptable 的檔案與 iCloud 儲存](https://scriptable.app/docs/reference/importmodule/)、[URL Scheme 新增腳本](https://scriptable.app/docs/reference/urlscheme/)。

## 加入桌面小工具

1. iPhone 桌面長按空白處→「＋」或「編輯」→「加入小工具」。
2. 搜尋 Scriptable，選大型，點「加入小工具」。
3. 長按這個小工具→「編輯小工具」→「Script」選 `Daylist_iOS`。
4. 若出現點擊行為選項，選 Run Script；Parameter 可留白。完成後點桌面空白處。

大型每頁 5 項、中型 3 項、小型 2 項；待辦與全部備忘錄共用空間。按 ‹／› 換頁，按 ↻ 重新整理；背景刷新頻率由 iOS 決定。支援的互動小工具可直接完成待辦，點備忘錄則開啟編輯。

## LINE 與保存

依 [LINE 綁定](LINE_BINDING.md) 完成自己的綁定。先按「檢查綁定」更新服務狀態，再用一筆 10 分鐘後的待辦、提前 0 分鐘測試；必須看到「雲端已排程」，實際收到才算驗證完成。

清單保存在 Scriptable 本機的 `BobsonDaylist/state-v1.json`；裝置憑證另存 Keychain。直接替換腳本會沿用資料。每支手機的清單各自獨立，匯出 JSON 不包含 LINE 憑證，本版未提供一鍵還原。

1.0.3 修正裝置驗證標頭，沿用 1.0.2 的啟動與儲存修正。如果出現黑畫面或儲存無回應，確認匯入的是完整新版腳本；若檔名多出 `(1)`，也要確認執行與小工具選的是同一份腳本。
