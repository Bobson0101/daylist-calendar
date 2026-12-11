# Daylist LINE Relay

Cloudflare Workers＋D1，共用於 Android 及 iOS。管理者保管 LINE Secrets，使用者以加好友＋限時綁定碼連結自己的手機。

| 端點 | 用途 |
| --- | --- |
| `GET /config` | 公開就緒狀態、好友網址、額度設定及 Cron 心跳 |
| `POST /pair` | 建立 10 分鐘、單次使用的綁定碼 |
| `GET /status` | 查詢本裝置綁定 |
| `POST /unbind` | 解除本裝置綁定 |
| `POST /push` | 裝置驗證後傳送一次 LINE 提醒 |
| `GET /reminders`、`PUT /reminders` | 本裝置的 iOS 雲端排程 |
| `POST /webhook` | LINE 簽章驗證、綁定與封鎖狀態 |

裝置端點須帶 Bearer 裝置憑證；webhook 使用 LINE 簽章。資料庫保存憑證雜湊，使用者不能在請求中指定其他人的接收帳號。

```bash
node --test test/*.test.mjs
```

測試使用 Node.js 24 的 SQLite 與模擬 LINE，無需真實 Token。部署前完成 [管理者設定](../docs/SERVER_SETUP.md)。

`Cloudflare_Worker.txt` 是可整份貼到控制台的版本，`Cloudflare_Database.txt` 包含兩份可重複執行的建表 migration。Wrangler 使用 `src/worker.mjs` 與 `migrations/`，不需另貼 TXT。

Cron 心跳寫入成功且排程表存在、最近一次寫入在 5 分鐘內，`scheduled_reminders` 才會為 true。這是服務就緒檢查，實際 LINE 自動提醒仍需端到端測試。每輪最多 2 筆、最多 5 次嘗試；逾期 24 小時不再補送。
