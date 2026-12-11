# 日常清單 Daylist

月曆、待辦與記事本整合專案，包含 Android App、iPhone Scriptable 互動小工具，以及 Cloudflare Workers／D1 的 LINE 綁定與提醒服務。

單日事項以短色線標記，跨天事項以同色細線接續；完整名稱放在清單。小工具讓待辦與全部備忘錄共用空間，減少預留空白。

| 月曆跨天色線 | 桌面待辦小工具 | 記事本表單 |
| --- | --- | --- |
| ![月曆](docs/images/calendar.png) | ![待辦小工具](docs/images/widget-tasks.png) | ![備忘錄](docs/images/editor.png) |

以上為 Android 自動測試產生的介面預覽，使用示範資料；實際版面依裝置與桌面程式調整。

## 平台與功能

| 項目 | Android 1.7.0 | iOS 腳本 1.0.3 |
| --- | --- | --- |
| 執行環境 | Android 8.0／API 26 以上 | iOS 17 以上、Scriptable 1.8.5 以上 |
| 月曆＋待辦＋備忘錄同框 | 支援 | 支援 |
| 單日／跨天色線 | 支援跨週、跨月、跨年 | 支援跨週、跨月、跨年 |
| 共用小工具空間 | 可上下捲動 | 固定版面，以分頁顯示 |
| 小工具完成待辦 | 廣播直接切換，不開啟 App | 支援的 Scriptable 互動小工具直接切換 |
| 記事本 | 多行內容、可編輯、持續顯示於小工具 | 多行內容、可編輯、持續顯示於小工具 |
| 系統通知 | AlarmManager、Notification | Scriptable Notification |
| LINE 提醒 | 手機到時連網提交 | 手機先同步，伺服器 Cron 到時提交 |
| 保存 | SQLite、Android Keystore | 本機 JSON、Keychain |
| 清單跨裝置同步 | 未提供 | 未提供 |
| 備份 | 尚未提供匯出 | 可匯出 JSON，尚無一鍵還原 |

iOS 版本執行於 Scriptable，並非獨立上架的 iPhone App。主介面使用自訂 HTML／CSS／JavaScript；Android 使用自訂 Java 視覺元件。

## 專案結構

| 位置 | 內容 |
| --- | --- |
| [android](android/README.md) | Android 完整原始碼、Gradle Wrapper、單元測試 |
| [ios](ios/README.md) | iOS 腳本原始碼、完整腳本與建置工具 |
| [server](server/README.md) | 共用 LINE Worker、D1 migrations、排程及安全測試 |
| [docs](docs/GITHUB_UPLOAD.md) | 安裝、部署、GitHub 上傳與發佈說明 |
| [CI](.github/workflows/ci.yml) | Android 建置／測試及 JavaScript 測試工作流程 |
| [VALIDATION](VALIDATION.md) | 本次驗證與限制 |

## 快速開始

一般月曆、待辦與備忘錄可離線使用；LINE 提醒由管理者部署服務後啟用。儲存庫中的服務網址使用 `.invalid` 範例，必須替換成自己的部署網址。

1. Android 開發：用 Android Studio 開啟 `android`，依 [Android 安裝與開發](docs/ANDROID_SETUP.md) 建置。
2. iPhone 使用：依 [iOS 安裝與小工具](docs/IOS_SETUP.md) 匯入完整腳本；沒有 Scriptable 資料夾時也有處理步驟。
3. LINE 管理者：依 [Cloudflare 與 LINE 部署](docs/SERVER_SETUP.md) 建立服務並設定網址。
4. 使用者：加入管理者的 LINE 官方帳號，用自己手機產生綁定碼；參考 [LINE 綁定](docs/LINE_BINDING.md)。

## 提醒服務

```mermaid
flowchart TD
    A["Android App"] -->|"綁定／到時提交"| W["Cloudflare Worker 與 Cron"]
    I["iOS Scriptable"] -->|"綁定／同步排程"| W
    W <--> D["D1 資料庫"]
    W -->|"Messaging API"| L["LINE 官方帳號"]
```

Channel Access Token 與 Channel Secret 由管理者放在 Cloudflare Secrets。手機只使用各自的裝置憑證與綁定碼；D1 儲存裝置憑證雜湊及綁定狀態。Android 保留舊個人模式相容程式，新介面使用共用綁定流程。

iOS 只有開啟 LINE 提醒的事項會同步排程內容與時間；一般備忘錄不會整份上傳。完成或刪除事項後，必須連網同步，才可取消尚未發出的雲端提醒。已送出或正在傳送的訊息無法撤回。

伺服器預設每月最多預留 200 個傳送名額，可下調，上限仍受程式限制；所有綁定者共用。測試及部分失敗嘗試也可能占名額。這是程式上限，實際 LINE 方案、Cloudflare 資源與服務條款仍以帳號後台為準，並非無限制免費傳送。Cron 每分鐘最多處理 2 筆，網路、尖峰或平台限制可能延後提醒。

## 本機測試

JavaScript 測試需要 Node.js 24；iOS 建置及檢查工具需要 Python 3。以下命令在專案根目錄執行，無需先安裝 npm 套件：

```bash
python3 ios/build.py
npm test
python3 tools/check_repository.py
```

Android 需要 JDK 17、Android SDK 35 與 Build Tools 35.0.0：

```bash
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Windows 使用 `gradlew.bat`；Python 命令可依安裝方式改成 `py`。

## 授權

Copyright © 2026 Bobson0101. All rights reserved.

本專案保留著作權，未提供開源授權。使用、修改、散布與商用須取得書面授權，但適用法律及代管平台條款另有允許者除外。GitHub 公開儲存庫仍允許平台內的查看與 fork；若不希望公開可見，請選擇 Private。詳見 [LICENSE](LICENSE)、[第三方聲明](THIRD_PARTY_NOTICES.md) 與 [GitHub 授權說明](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository)。
