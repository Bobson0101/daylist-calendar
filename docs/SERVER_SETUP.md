# LINE 與 Cloudflare 管理者設定

需要自己的 LINE 官方帳號與 Cloudflare 帳號。朋友只要加好友＋綁定，不需操作此頁。程式設定了傳送上限，但平台方案與可用免費資源仍須以自己的帳號後台為準。

## 1. 準備 LINE Messaging API

1. 開啟 [LINE Official Account Manager](https://manager.line.biz/)，建立或選擇官方帳號。
2. 在官方帳號設定中啟用 Messaging API，選擇／建立 Provider。
3. 開啟 [LINE Developers Console](https://developers.line.biz/console/)，選對應的 Messaging API Channel。
4. 取得 Channel Secret 與可用的 Channel Access Token，稍後只填入 Cloudflare Secret。
5. 由官方帳號的加好友頁取得 `https://line.me/` 或 `https://lin.ee/` 完整好友網址。

建立 Channel 的最新流程參考 [LINE 官方教學](https://developers.line.biz/en/docs/messaging-api/getting-started/)。

## 2. Cloudflare 控制台部署

1. 左側「Storage & databases」→「D1」→建立資料庫，例如 `daylist-line-relay`。
2. 選資料庫→上方「Console」，將 [Cloudflare_Database.txt](../server/Cloudflare_Database.txt) 整份貼入下方框→「Execute」。內容為兩份 migration 的建表與索引，不清除既有資料。
3. 左側「Compute」→「Workers & Pages」→「Create application」→「Start with Hello World!」，建立 `daylist-line-relay`。
4. Worker 右上「Edit code」，以 [Cloudflare_Worker.txt](../server/Cloudflare_Worker.txt) 整份取代 `worker.js`，點「Deploy」。
5. 回「Settings」→右側「Bindings」→「Add binding」→選 D1，名稱填 `DB`，選剛建立的資料庫並儲存。
6. 「Settings」→「Variables and secrets」→「Add variable」，使用 Production：

| 名稱 | 類型 | 值 |
| --- | --- | --- |
| `LINE_CHANNEL_ACCESS_TOKEN` | Secret | 管理者自己的 Channel Access Token |
| `LINE_CHANNEL_SECRET` | Secret | 同一個 Channel 的 Channel Secret |
| `LINE_ADD_FRIEND_URL` | 一般變數 | 官方帳號完整加好友網址 |
| `MONTHLY_LIMIT` | 一般變數 | 例如 `200`，程式上限為 200，可下調 |

填好後使用「Add variable and deploy」，不要把上述兩個 Secret 放進 README、公開 Issue 或 Git。

## 3. 設定 LINE webhook

1. 在 LINE Developers 選對應 Channel→「Messaging API」。
2. Webhook URL 填 Worker 網址加 `/webhook`，例如 `https://YOUR_WORKER.YOUR_SUBDOMAIN.workers.dev/webhook`。
3. 儲存、Verify 驗證，開啟 Use webhook。
4. 視官方帳號用途關閉會干擾操作的自動回覆；綁定結果由本服務回覆。

## 4. 儲存每分鐘 Cron

1. Worker→上方「Settings」→右側「Trigger events」。
2. 「Cron triggers」→「Add」→「Cron expression」填入：

```text
* * * * *
```

3. 點「Add」。如果底部出現「Unsaved changes」，再點該黑色提示列右側的「Save」，直到提示消失。Add 不一定代表所有變更已儲存。
4. 「Settings」→「Observability」啟用需要的 Workers Logs。版本中的 Wrangler 設定已開啟 observability。
5. 首次設定最久可能約 15 分鐘才傳播完成；參考 [Cron 官方文件](https://developers.cloudflare.com/workers/configuration/cron-triggers/)。

## 5. 確認與測試

開啟 `https://YOUR_WORKER.YOUR_SUBDOMAIN.workers.dev/config`，確認 `ready: true`、好友網址正確，且 iOS 使用前 `scheduled_reminders: true`。`ready` 只表示必要設定已提供，不代表真實 LINE 傳送已成功。

如果排程一直 false：先確認 D1 有 `scheduled_reminders`、`cloud_runtime`；再查下列紀錄。沒有資料代表這個資料庫尚未記錄心跳：

```sql
SELECT value FROM cloud_runtime WHERE name = 'cron_last_run';
```

確認 Cron 儲存成功、Worker 已部署且有 scheduled handler。上方「Observability」搜尋可用下列條件查看排程事件：

```text
$workers.eventType = "scheduled"
```

如果 D1 Console 顯示 Authentication error，先重新整理控制台並依提示登入，再執行查詢；該錯誤不代表 SQL 成功或資料不存在。

完成後更新 Android 的 `RelaySettings.DEFAULT_URL` 與 iOS 的 `DaylistCore.defaultURL`，重新建置。以自己的手機綁定並測試手動提醒，再用未來 10 分鐘、提前 0 分鐘的待辦驗證自動提醒及完成後取消。

## Wrangler 部署

熟悉命令列者可改用以下流程，與控制台方式擇一管理排程：

```bash
cd server
npx wrangler@4 login
npx wrangler@4 d1 create daylist-line-relay
```

把回傳的資料庫 ID 填入 `wrangler.jsonc` 的 `database_id`，填入自己的好友網址；再執行：

```bash
npx wrangler@4 secret put LINE_CHANNEL_ACCESS_TOKEN
npx wrangler@4 secret put LINE_CHANNEL_SECRET
npx wrangler@4 d1 migrations apply DB --remote
npx wrangler@4 deploy
```

本機需要 Secret 時，將 `.dev.vars.example` 複製成 `.dev.vars` 再填值；後者已列入忽略。部署命令會將 Secret 設定到你的帳號，請確認目前登入的是目標帳號與服務。
