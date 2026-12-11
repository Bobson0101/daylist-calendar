package com.daylist.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public final class RelaySettingsDialog {
    private RelaySettingsDialog() { }

    public static void show(Activity activity, Runnable changed) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int gap = Math.round(18 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(gap, 0, gap, gap);
        TextView intro = AppUi.text(activity, "", 14, AppUi.MUTED, false);
        intro.setText("跟著下方步驟，把這支手機綁定到自己的 LINE。綁定一次，之後就能收到自己的待辦提醒。");
        intro.setTextSize(14);
        form.addView(intro);
        AppButton help = addButton(activity, form, "查看 LINE 綁定說明", R.id.relay_help);
        help.setOnClickListener(view -> LineBindingHelp.show(activity));
        TextView steps = AppUi.text(activity, "", 13, AppUi.ACCENT, true);
        steps.setId(R.id.relay_steps);
        steps.setText("產生綁定碼  →  到 LINE 傳送  →  回來檢查");
        steps.setLineSpacing(gap / 4f, 1f);
        steps.setPadding(0, gap / 2, 0, gap / 2);
        form.addView(steps);
        TextView label = AppUi.text(activity, "", 12, AppUi.MUTED, true);
        label.setText("綁定服務網址（已預先填入）");
        label.setPadding(0, gap, 0, 0);
        form.addView(label);
        AppInput url = new AppInput(activity);
        url.setId(R.id.relay_url);
        url.setSingleLine(true);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint(RelaySettings.DEFAULT_URL);
        url.setText(RelaySettings.DEFAULT_URL);
        url.setSelectAllOnFocus(true);
        url.setTextSize(13);
        form.addView(url, new LinearLayout.LayoutParams(-1, -2));
        AppUi.space(form, 12);
        TextView status = AppUi.text(activity, "", 14, AppUi.ACCENT, false);
        status.setId(R.id.relay_status);
        status.setTextSize(14);
        status.setPadding(gap, gap * 2 / 3, gap, gap * 2 / 3);
        status.setBackground(AppUi.shape(activity, AppUi.LIGHT, 16, android.graphics.Color.TRANSPARENT));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        try {
            RelaySettings.Config current = RelaySettings.load(activity);
            url.setText(current.url.isEmpty() ? RelaySettings.DEFAULT_URL : current.url);
            status.setText(!current.bindingId.isEmpty() ? "本機已保存綁定，可檢查狀態或傳送測試訊息。" : LineSettings.configured(activity)
                    ? "原有連線仍保留，可依上方步驟改用共用綁定。" : "尚未綁定。網址已填好，請按「產生綁定碼」開始。");
        } catch (RuntimeException exception) { status.setText(exception.getMessage()); }
        form.addView(status);
        AppUi.section(form, "01  取得這支手機的綁定碼", "綁定碼 10 分鐘有效，每支手機各自產生。" );
        TextView code = AppUi.text(activity, "", 19, AppUi.ACCENT, true);
        code.setId(R.id.relay_code);
        code.setTypeface(android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD));
        code.setTextIsSelectable(true);
        code.setPadding(gap / 2, gap / 2, gap / 2, gap / 2);
        code.setGravity(android.view.Gravity.CENTER);
        code.setBackground(AppUi.shape(activity, AppUi.PAGE, 14, AppUi.BORDER));
        code.setVisibility(View.GONE);
        form.addView(code);
        AppButton pair = addButton(activity, form, "產生綁定碼（10 分鐘有效）", R.id.relay_pair);
        pair.style(AppUi.ACCENT, android.graphics.Color.WHITE);
        AppButton copy = addButton(activity, form, "複製綁定訊息", R.id.relay_copy);
        AppUi.section(form, "02  到 LINE 貼上並傳送", "先加好友，再將完整綁定訊息送到官方帳號聊天室。" );
        AppButton friend = addButton(activity, form, "加入官方帳號／開啟 LINE", R.id.relay_friend);
        AppUi.section(form, "03  回到這裡確認", "送出綁定訊息後，切回 App 檢查，再傳一則測試提醒。" );
        AppButton check = addButton(activity, form, "檢查綁定", R.id.relay_check);
        AppButton test = addButton(activity, form, "傳送一則測試提醒", R.id.relay_test);
        AppButton unbind = addButton(activity, form, "解除本機綁定", R.id.relay_unbind);
        unbind.style(android.graphics.Color.TRANSPARENT, AppUi.RED);
        copy.setOnClickListener(view -> {
            if (code.getText().length() == 0) { status.setText("請先產生綁定碼。"); return; }
            ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("日常清單綁定", code.getText()));
            status.setText("已複製。請到官方帳號聊天室貼上並送出，再回來檢查綁定。");
        });
        String[] friendUrl = {""};
        friend.setOnClickListener(view -> {
            Uri target = Uri.parse(friendUrl[0]);
            if (!"https".equals(target.getScheme()) || !("line.me".equals(target.getHost()) || "lin.ee".equals(target.getHost()))) {
                status.setText("請先產生綁定碼或檢查綁定；若仍無好友連結，請管理者設定服務的好友網址。"); return;
            }
            activity.startActivity(new Intent(Intent.ACTION_VIEW, target));
        });
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AppDialog dialog = new AppDialog.Builder(activity).setTitle("LINE 加好友與綁定").setSubtitle("連結自己的 LINE，接收這支手機的待辦提醒")
                .setView(scroll).setPositiveButton("完成", null).create();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AppButton[] actions = {pair, check, test, unbind};
        for (int index = 0; index < actions.length; index++) {
            int action = index;
            actions[index].setOnClickListener(view -> {
                RelaySettings.Config config;
                try {
                    config = RelaySettings.prepare(activity, url.getText().toString());
                    if (action == 2 && config.bindingId.isEmpty()) throw new IllegalStateException("請先完成綁定，再傳送測試提醒。");
                } catch (RuntimeException exception) { status.setText(exception.getMessage()); return; }
                for (AppButton button : actions) button.setEnabled(false);
                status.setText("正在連線…");
                executor.execute(() -> {
                    try {
                        JSONObject result;
                        if (action == 0) result = RelayApi.call("POST", config, "/pair", new JSONObject());
                        else if (action == 1) result = RelayApi.call("GET", config, "/status", null);
                        else if (action == 3) result = RelayApi.call("POST", config, "/unbind", new JSONObject());
                        else {
                            LineApi.Result sent = RelayApi.push(config, "日常清單測試：這支手機已綁定到你的 LINE。", UUID.randomUUID().toString());
                            result = new JSONObject().put("message", sent.message);
                        }
                        JSONObject data = result;
                        activity.runOnUiThread(() -> {
                            if (!dialog.isShowing() || activity.isFinishing()) return;
                            for (AppButton button : actions) button.setEnabled(true);
                            try {
                            friendUrl[0] = data.optString("friend_url", friendUrl[0]);
                            if (action == 0) {
                                code.setText("綁定 " + data.optString("code"));
                                code.setVisibility(View.VISIBLE);
                                status.setText("綁定碼 10 分鐘內有效。請加好友，將下方完整訊息傳到官方帳號聊天室，再回來按「檢查綁定」。");
                            } else if (action == 1) {
                                boolean bound = data.optBoolean("bound", false);
                                if (bound && data.optString("binding_id", "").isEmpty()) throw new IllegalStateException("綁定服務回傳資料不完整，請稍後再試。");
                                RelaySettings.save(activity, config.bound(bound ? data.optString("binding_id", "") : ""));
                                if (bound) {
                                    LineSettings.clear(activity);
                                    TaskStore.get(activity).retryLineFailures();
                                    LineScheduler.restore(activity);
                                    changed.run();
                                    code.setText("");
                                    code.setVisibility(View.GONE);
                                }
                                status.setText(bound ? "已完成綁定。請傳送測試提醒，確認你的 LINE 收到訊息。" : "尚未綁定或已封鎖官方帳號。請完成加好友及傳送綁定訊息。");
                            } else if (action == 3) {
                                LineScheduler.disconnect(activity);
                                RelaySettings.clear(activity);
                                LineSettings.clear(activity);
                                changed.run();
                                code.setText("");
                                code.setVisibility(View.GONE);
                                status.setText("已解除本機綁定並停止 LINE 傳送。");
                            } else status.setText(data.optString("message"));
                            } catch (RuntimeException exception) { status.setText(exception.getMessage()); }
                        });
                    } catch (Exception exception) {
                        activity.runOnUiThread(() -> {
                            if (!dialog.isShowing() || activity.isFinishing()) return;
                            for (AppButton button : actions) button.setEnabled(true);
                            status.setText(exception.getMessage() == null ? "連線失敗，請稍後再試。" : exception.getMessage());
                        });
                    }
                });
            });
        }
        dialog.setOnDismissListener(ignored -> executor.shutdownNow());
        dialog.show();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    private static AppButton addButton(Activity activity, LinearLayout form, String title, int id) {
        AppButton button = new AppButton(activity);
        if (id != View.NO_ID) button.setId(id);
        button.setText(title);
        if (id == R.id.relay_help) button.style(android.graphics.Color.TRANSPARENT, AppUi.ACCENT);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = AppUi.dp(activity, 8);
        form.addView(button, params);
        return button;
    }
}
