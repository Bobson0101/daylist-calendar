package com.daylist.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class LineSettingsDialog {
    private LineSettingsDialog() {
    }

    public static void show(Activity activity, Runnable saved) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, padding);
        TextView explanation = new TextView(activity);
        explanation.setText("使用 LINE 官方帳號的 Messaging API 傳送到你的個人 LINE。先把官方帳號加入好友；訊息使用該帳號的傳送額度。連線資料只會加密保存在此手機。");
        explanation.setTextSize(13);
        form.addView(explanation);
        TextView tokenLabel = new TextView(activity);
        tokenLabel.setText("Channel access token");
        tokenLabel.setPadding(0, padding, 0, 0);
        form.addView(tokenLabel);
        AppInput token = new AppInput(activity);
        token.setId(R.id.line_token);
        token.setSingleLine(true);
        token.setSaveEnabled(false);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint("貼上 Token，不加 Bearer");
        form.addView(token, new LinearLayout.LayoutParams(-1, -2));
        TextView recipientLabel = new TextView(activity);
        recipientLabel.setText("接收者 User ID（U 開頭，不是 @ 帳號）");
        recipientLabel.setPadding(0, padding, 0, 0);
        form.addView(recipientLabel);
        AppInput recipient = new AppInput(activity);
        recipient.setId(R.id.line_user_id);
        recipient.setSingleLine(true);
        recipient.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        recipient.setHint("Uxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
        form.addView(recipient, new LinearLayout.LayoutParams(-1, -2));
        TextView status = new TextView(activity);
        status.setId(R.id.line_connection_status);
        status.setPadding(0, padding / 2, 0, padding / 2);
        status.setTextSize(13);
        try {
            LineSettings.Config current = LineSettings.load(activity);
            token.setText(current.token);
            recipient.setText(current.userId);
            status.setText(LineSettings.configured(activity) ? "已儲存連線資料，可驗證或傳送測試訊息。" : "尚未設定 LINE。先按下方教學建立官方帳號。");
        } catch (RuntimeException exception) { status.setText(exception.getMessage()); }
        form.addView(status);
        AppButton help = new AppButton(activity);
        help.setText("查看 LINE 設定教學");
        help.setOnClickListener(view -> showHelp(activity));
        form.addView(help);
        AppButton verify = new AppButton(activity);
        verify.setId(R.id.line_verify);
        verify.setText("驗證連線（不傳訊息）");
        form.addView(verify);
        AppButton test = new AppButton(activity);
        test.setId(R.id.line_test_message);
        test.setText("傳送一則測試訊息到 LINE");
        form.addView(test);
        AppButton retry = new AppButton(activity);
        retry.setText("重試尚未送出的 LINE 提醒");
        retry.setOnClickListener(view -> {
            if (!LineSettings.configured(activity)) { status.setText("請先儲存有效的連線資料。"); return; }
            TaskStore.get(activity).retryLineFailures();
            LineScheduler.restore(activity);
            status.setText("已重新安排尚未送出的提醒，最多補送 24 小時內的事項。");
        });
        form.addView(retry);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AppDialog dialog = new AppDialog.Builder(activity).setTitle("LINE 通知設定").setView(scroll)
                .setPositiveButton("儲存", null).setNegativeButton("取消", null).setNeutralButton("解除連線", null).create();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicBoolean busy = new AtomicBoolean(false);
        View.OnClickListener run = view -> {
            LineSettings.Config config = new LineSettings.Config(token.getText().toString(), recipient.getText().toString());
            try { config.validate(); } catch (IllegalArgumentException exception) { status.setText(exception.getMessage()); return; }
            if (!busy.compareAndSet(false, true)) return;
            verify.setEnabled(false);
            test.setEnabled(false);
            status.setText(view == verify ? "正在驗證連線…" : "正在傳送測試訊息…");
            executor.execute(() -> {
                LineApi.Result result = view == verify ? LineApi.verify(config)
                        : LineApi.push(config, "日常清單測試：LINE 提醒已連線。請在 App 儲存設定後，再為待辦開啟 LINE 提醒。", UUID.randomUUID().toString());
                activity.runOnUiThread(() -> {
                    busy.set(false);
                    if (dialog.isShowing() && !activity.isFinishing()) {
                        verify.setEnabled(true);
                        test.setEnabled(true);
                        status.setText(result.message + (view == test && result.accepted ? " 請按儲存套用連線。" : ""));
                    }
                });
            });
        };
        verify.setOnClickListener(run);
        test.setOnClickListener(run);
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AppDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    LineSettings.save(activity, new LineSettings.Config(token.getText().toString(), recipient.getText().toString()));
                    TaskStore.get(activity).retryLineFailures();
                    LineScheduler.restore(activity);
                    saved.run();
                    dialog.dismiss();
                    Toast.makeText(activity, "LINE 連線資料已儲存，請先傳送測試訊息確認。", Toast.LENGTH_LONG).show();
                } catch (RuntimeException exception) { status.setText(exception.getMessage()); }
            });
            dialog.getButton(AppDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                LineScheduler.disconnect(activity);
                LineSettings.clear(activity);
                saved.run();
                dialog.dismiss();
            });
        });
        dialog.setOnDismissListener(ignored -> executor.shutdownNow());
        dialog.show();
    }

    private static void showHelp(Activity activity) {
        new AppDialog.Builder(activity).setTitle("LINE 串接步驟")
                .setMessage("1. 到 LINE Official Account Manager 建立官方帳號。\n\n2. 右上方「設定」→「Messaging API」→ 啟用，建立 Provider。\n\n3. 到 LINE Developers Console，開啟該 Messaging API channel。\n\n4. Messaging API 分頁：取得 Channel access token；Basic settings 分頁：複製 Your user ID。\n\n5. 用你的個人 LINE 加這個官方帳號為好友。\n\n6. 將 Token 與 User ID 填入 App，驗證、測試並儲存。\n\n7. 在待辦設定開始時間，再開啟 LINE 提醒、選提前分鐘數。\n\nLINE Notify 已停止服務，本 App 使用 Messaging API。手機需開機並連網，省電設定可能延後傳送。")
                .setPositiveButton("開啟 LINE 管理後台", (dialog, which) -> activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://manager.line.biz/"))))
                .setNeutralButton("開啟 Developers", (dialog, which) -> activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.line.biz/console/"))))
                .setNegativeButton("關閉", null).show();
    }
}
