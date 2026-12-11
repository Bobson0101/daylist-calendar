# GitHub 整理版驗證

日期：2026-12-11（Asia/Taipei）。

## 結果

| 檢查 | 結果 |
| --- | --- |
| Android `testDebugUnitTest` | 135 項通過，0 失敗／錯誤／略過 |
| iOS＋共用後端 Node.js 測試 | 61 項通過，0 失敗／取消／略過 |
| Android `assembleDebug` | 成功 |
| Android `lintDebug` | 0 錯誤，25 警告 |
| 私人簽章環境變數設定 | debug／release 驗證工作成功，金鑰未納入專案 |
| 完整 iOS 腳本語法檢查 | 成功 |
| iOS 建置與完整腳本一致性 | 成功 |
| Worker 控制台貼上檔與來源比對 | 相同 |
| D1 控制台 SQL 與 migrations 比對 | 相同 |
| Markdown 相對連結 | 檢查通過 |
| 忽略規則 | 私人簽章、local.properties、實際環境變數、APK、build 輸出均排除 |
| CI YAML | 解析成功，包含 JavaScript 與 Android 工作，權限限 contents: read |

總計 196 項自動測試。Android 使用 JDK 17、Gradle 8.11.1、SDK 35，包含 Robolectric API 28／35 與 Native Graphics 測試。Node.js 使用 24，包含 35 項 iOS API／DOM 模擬測試、13 項既有 Worker 測試及 13 項排程測試；後端 SQL 使用真實 SQLite。

Lint 的 25 項警告主要是既有自訂介面的文字、尺寸、繪製與相容性建議，不代表零警告。可重新執行 `lintDebug` 查看完整報告。

## 整理範圍

Android 來源為 1.7.0，iOS 來源為 1.0.3。App 主程式與原始版本逐檔比對，除了將正式服務網址替換為 `.invalid` 範例，其餘一致。共用 Worker 來源與 iOS 原有後端一致；整合成單一根目錄 server，保留 Android 既有端點。

Android 建置改為由本機 debug 簽章或外部環境變數提供簽章，公開套件未附原私有 keystore。Wrangler 設定使用資料庫 ID 佔位符，並開啟 observability。重複與過時的部署文件改以統一教學取代。

掃描未發現列入檢查的正式服務網址、個人 Cloudflare 帳號／資料庫 ID、LINE 好友 ID、常見私鑰或 Token 形式，也未夾帶手機清單、裝置憑證、本機設定與建置 APK。自動掃描不能保證涵蓋所有形式的秘密；後續使用者仍需保護自行加入的資料。

## 限制

本整理版未在實體 Android、iPhone、Scriptable 或 iOS 模擬器上驗證，未執行可選的 Playwright 畫面腳本。預覽圖來自既有 Android 測試示範資料，不代表 iPhone 實機截圖。

GitHub Actions 目前只提供工作流程並完成 YAML 檢查，尚未在使用者 GitHub 儲存庫執行。本次沒有建立或公開 GitHub 儲存庫、部署 Cloudflare、變更既有 App 或發送真實 LINE 訊息。範例服務網址必須先設定，LINE 功能才可使用。
