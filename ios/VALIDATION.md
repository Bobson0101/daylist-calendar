# iOS 與後端驗證

GitHub 整理版於 2026-12-11 重新驗證：iOS 35 項 API／DOM 模擬測試，以及共用 Worker 的 26 項測試全部通過，合計 61 項。後端測試使用真實 SQLite；未發送真實 LINE 訊息。

來源為 iOS 1.0.3，保留裝置驗證標頭一次設定的修正，以及先保存本機資料、再處理通知與 LINE 的順序。主程式與原版本比對，只有服務網址改為 `.invalid` 範例。

沒有實體 iPhone、Scriptable 或 iOS 模擬器測試；未執行可選的 Playwright 畫面檢查。安裝到自己的手機後，仍須確認保存、小工具互動、通知與實際 LINE 提醒。設定步驟見 [iOS 安裝](../docs/IOS_SETUP.md)，完整限制見根目錄 [VALIDATION.md](../VALIDATION.md)。
