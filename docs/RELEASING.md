# 發佈與簽章

## Android

維持 applicationId 與原簽章，並在更新時增加 versionCode，才能讓既有使用者覆蓋安裝並沿用資料。此公開套件不包含既有的私人簽章；請依 [Android 設定](ANDROID_SETUP.md) 在本地提供原簽章。

測試 APK 與正式發佈 APK 應分清楚。對外發佈前在實機測試資料遷移、小工具勾選與 LINE 提醒。APK／AAB 放 GitHub Releases，避免作為原始碼版控檔案。既有 APK 若內建私人共用服務網址，公開散布前先確認服務用途與承載額度。

## iOS

先在 `ios/src/core.js` 設定部署網址，執行 `python3 ios/build.py`，將 `ios/Daylist_iOS.js` 與安裝說明放 Releases。iOS 檔案是 Scriptable 腳本，不是 IPA 或 App Store 上架套件。更新時替換同名腳本，保留 Scriptable 及本機資料。

## 建議驗收

新增普通待辦及多行備忘錄，關閉後重開確認保存；驗證跨天色線；在小工具勾選完成、編輯備忘錄並刷新；各自測試本機通知、手動 LINE 訊息、未來待辦自動提醒、完成後取消，以及離線變更再恢復連網的同步。
