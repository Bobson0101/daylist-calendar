# Daylist Android 1.7.0

Java 原生 Android App，最低 API 26，compile／target SDK 35，versionCode 10。使用 SQLite、Android Keystore、AlarmManager、JobScheduler 與 RemoteViews。

Android Studio 開啟本資料夾，使用 JDK 17、SDK Platform 35 與 Build Tools 35.0.0。

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Windows：

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

APK 在 `app/build/outputs/apk/debug/app-debug.apk`，不包含於儲存庫。

共用 LINE 伺服器位於根目錄的 [server](../server/README.md)。預設網址為範例；請修改 `app/src/main/java/com/daylist/app/RelaySettings.java` 的 `DEFAULT_URL`，或在 App 的「LINE 通知設定」填入自己的網址。

公開套件未附原始簽章金鑰。未設定私人簽章時使用本機產生的 debug 簽章；如需覆蓋更新既有安裝，必須使用原簽章。建置時可由環境變數提供 `DAYLIST_KEYSTORE_PATH`、`DAYLIST_KEYSTORE_PASSWORD`、`DAYLIST_KEY_ALIAS`、`DAYLIST_KEY_PASSWORD`，檔案與密碼均放在 Git 以外。詳細操作見 [Android 設定](../docs/ANDROID_SETUP.md)。

本機資料庫版本維持 5，支援舊版資料遷移；清單沒有跨裝置同步或匯出備份功能。
