# Android 驗證

GitHub 整理版於 2026-12-11 重新驗證：`testDebugUnitTest` 135 項通過，0 失敗／錯誤／略過；`assembleDebug` 成功；`lintDebug` 0 錯誤、25 警告。

來源版本 1.7.0、versionCode 10、applicationId `com.daylist.app`、minSdk 26、targetSdk 35。以 JDK 17、Gradle 8.11.1、SDK 35 執行，使用 Robolectric 與 Native Graphics，沒有實體手機測試。

公開套件沒有既有簽章金鑰，自行建置的簽章與 APK 雜湊不等同原先私用版本。外部簽章環境變數的設定已驗證；依 [Android 設定](../docs/ANDROID_SETUP.md) 私下保存自己的金鑰。

完整整理範圍與限制見根目錄 [VALIDATION.md](../VALIDATION.md)。
