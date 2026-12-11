# Android 安裝與開發

## 開發

1. Android Studio 歡迎畫面點「Open」，選本專案的 `android` 資料夾。
2. 使用 JDK 17，安裝 Android SDK Platform 35 及 Build Tools 35.0.0，等 Gradle 同步完成。
3. 選手機或模擬器，點上方執行按鈕。
4. 命令列可在 `android` 執行 `./gradlew assembleDebug`；Windows 用 `.\gradlew.bat assembleDebug`。
5. 安裝 `app/build/outputs/apk/debug/app-debug.apk`。自建的 APK 使用自己的簽章，不一定能直接覆蓋原有安裝。

LINE 預設服務網址在 `app/src/main/java/com/daylist/app/RelaySettings.java` 的 `DEFAULT_URL`。先以 [管理者教學](SERVER_SETUP.md) 部署後端，再替換網址並建置；App 內「設定」→「LINE 通知設定」也可填入管理者提供的網址。

## 保留既有使用者的更新能力

原本的簽章金鑰必須私下保存，不上傳 GitHub。需要沿用時，在建置環境設定以下變數，並讓路徑指向儲存庫以外的原金鑰：

| 變數 | 值 |
| --- | --- |
| `DAYLIST_KEYSTORE_PATH` | 私人 keystore 的完整路徑 |
| `DAYLIST_KEYSTORE_PASSWORD` | keystore 密碼 |
| `DAYLIST_KEY_ALIAS` | 原本的 key alias |
| `DAYLIST_KEY_PASSWORD` | key 密碼 |

四個變數未設定時使用本機 debug 簽章。若指定路徑，四項都需齊全；debug 及 release 會沿用指定的簽章。不要用解除安裝來處理簽章不符，因為解除安裝會清除沒有備份的本機清單。

正式發佈可使用 Android Studio 的簽署 APK／App Bundle 流程；相關檔案與密碼仍應保存於 Git 以外。參考 [Android App 簽章](https://developer.android.com/studio/publish/app-signing)。

## 小工具及提醒

桌面長按空白處→「小工具」→「日常清單」，建議拉高至 4×4 或更高。待辦與全部備忘錄共用可捲動清單，點待辦直接切換完成；點備忘錄開啟編輯。App 編輯後可按小工具 ↻ 重新整理。

通知、準時提醒授權與省電限制由 Android 控制。LINE 提醒由手機到時連網提交，需開機及允許背景執行；沒有把 Android 排程改成 iOS 的伺服器同步模式。
