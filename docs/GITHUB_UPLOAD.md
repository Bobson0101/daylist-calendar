# 把 Daylist 放上 GitHub

## 建議填寫內容

| 欄位 | 內容 |
| --- | --- |
| Repository name | `daylist-calendar` |
| Description | `Calendar, to-do lists and notebook widgets for Android and iOS, with LINE reminders powered by Cloudflare Workers and D1.` |
| Topics | `android`、`ios`、`scriptable`、`calendar`、`todo-app`、`widgets`、`line-messaging-api`、`cloudflare-workers`、`sqlite` |
| License | 本套件已附保留著作權聲明，建立時不另選 MIT／Apache 等開源授權 |

本專案超過 100 個檔案，建議使用 Git 或 GitHub Desktop 一次保留完整結構。若使用網頁，需分批上傳，並確認 `.gitignore`、`.gitattributes`、`.github` 也有加入。[GitHub 說明](https://docs.github.com/en/repositories/working-with-files/managing-files/adding-a-file-to-a-repository)目前限制網頁每批最多 100 個檔案。

## 方法一：Windows GitHub Desktop

1. 將下載的 ZIP 全部解壓縮，找出有 `README.md`、`android`、`ios`、`server` 的 `daylist-calendar` 資料夾。
2. 開啟 GitHub Desktop 並登入自己的 GitHub。
3. 左上「File」→「Add local repository…」→「Choose…」，選擇上述資料夾。
4. 如果提示不是 Git 儲存庫，點「create a repository」；確認 Local path 是包含此資料夾的父層，最終位置仍是目前的 `daylist-calendar`，不要再多包一層。
5. 建立時 Git ignore 選 None、License 選 None；本套件已有設定檔及著作權聲明。不要用空白 README 覆蓋現有文件。
6. 左下 Summary 填 `Initial Daylist project`，確認待提交清單沒有金鑰、密碼或 `local.properties`，點「Commit to main」。若建立時已產生初始提交，先確認 History 內已包含全部檔案。
7. 上方點「Publish repository」。Name 填 `daylist-calendar`，Description 使用上方文字。
8. 依用途選「Keep this code private」；勾選為私人，取消為公開。確認後點「Publish repository」。

原始程式保留著作權；但公開 GitHub 儲存庫仍允許平台內查看與 fork。若需要限制他人看到原始碼，選 Private。參考 [GitHub 授權說明](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository)。

## 方法二：Git Bash／命令列

先在 GitHub 右上角「＋」→「New repository」，建立空白 `daylist-calendar`；先不勾 README、不選額外 .gitignore 或 License。Visibility 依自己的用途選擇。複製頁面上的 HTTPS repository URL。

在解壓縮後的 `daylist-calendar` 開啟 Git Bash，依序執行：

```bash
git init -b main
git add .
git status
git commit -m "Initial Daylist project"
git remote add origin https://github.com/YOUR_USERNAME/daylist-calendar.git
git push -u origin main
```

將 `YOUR_USERNAME` 替換為自己的帳號。登入由 Git Credential Manager 或 GitHub 的正式登入流程處理，不把 Token 寫進 remote URL。

## 完成後檢查

根目錄應直接看到 README、android、ios、server、docs，以及 LICENSE。`.github/workflows/ci.yml` 是隱藏資料夾內的 CI 設定，Git 推送會包含。到上方「Actions」看首次執行結果；本套件尚未替你在 GitHub 執行 CI。

右側「About」→齒輪，可貼 Description 及 Topics。發布 APK 或安裝腳本時用右側「Releases」；參考 [發佈與簽章](RELEASING.md)。不要把 ZIP 本身當成唯一原始碼上傳，也不要上傳先前含私人金鑰的原始打包檔。
