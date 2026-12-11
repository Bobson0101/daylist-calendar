package com.daylist.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class LineBindingHelp {
    private LineBindingHelp() { }

    public static void show(Activity activity) {
        int gap = Math.round(18 * activity.getResources().getDisplayMetrics().density);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(gap, 0, gap, gap);
        TextView intro = text(activity, "綁定一次，提醒就送到你的 LINE", 16, true);
        intro.setTextColor(AppUi.ACCENT);
        intro.setPadding(gap, gap, gap, gap);
        intro.setBackground(AppUi.shape(activity, AppUi.LIGHT, 18, android.graphics.Color.TRANSPARENT));
        content.addView(intro, new LinearLayout.LayoutParams(-1, -2));
        TextView label = text(activity, "綁定服務網址", 14, true);
        label.setPadding(0, gap, 0, gap / 2);
        content.addView(label);
        TextView url = text(activity, RelaySettings.DEFAULT_URL, 14, false);
        url.setId(R.id.line_binding_guide_url);
        url.setTextColor(0xFF256B55);
        url.setTextIsSelectable(true);
        url.setPadding(gap * 2 / 3, gap * 2 / 3, gap * 2 / 3, gap * 2 / 3);
        url.setBackground(AppUi.shape(activity, AppUi.PAGE, 14, AppUi.BORDER));
        content.addView(url, new LinearLayout.LayoutParams(-1, -2));
        TextView filled = text(activity, "App 已預先填入這個網址，可直接開始綁定。", 13, false);
        filled.setPadding(0, gap / 2, 0, gap / 2);
        content.addView(filled);
        AppButton copy = new AppButton(activity);
        copy.setId(R.id.line_binding_copy_url);
        copy.setText("複製綁定網址");
        copy.setOnClickListener(view -> {
            activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("日常清單綁定網址", RelaySettings.DEFAULT_URL));
            Toast.makeText(activity, "已複製綁定網址", Toast.LENGTH_SHORT).show();
        });
        content.addView(copy, new LinearLayout.LayoutParams(-1, -2));
        step(activity, content, gap, "1. 產生本機綁定碼", "回主畫面右上「設定」→「LINE 通知設定」，點「產生綁定碼（10 分鐘有效）」。每支手機都要產生自己的綁定碼。");
        step(activity, content, gap, "2. 複製完整的綁定訊息", "點「複製綁定訊息」。訊息需包含「綁定」及後面的完整綁定碼。");
        step(activity, content, gap, "3. 加好友並在 LINE 送出", "點「加入官方帳號／開啟 LINE」，將官方帳號加為好友。在這個官方帳號的私人聊天室貼上綁定訊息，按傳送。");
        step(activity, content, gap, "4. 回到 App 檢查綁定", "切回日常清單，點「檢查綁定」。看到「已完成綁定」後，就能使用這支手機的 LINE 提醒。");
        step(activity, content, gap, "5. 傳送測試提醒", "點「傳送一則測試提醒」，確認自己的 LINE 收到訊息。之後新增待辦，設定開始日期與時間，再開啟「LINE 訊息提醒」並選提前分鐘數。");
        step(activity, content, gap, "遇到問題時", "綁定碼過期：重新產生，再複製最新訊息送出。\n找不到綁定成功：確認訊息送到官方帳號的私人聊天室，再回 App 按「檢查綁定」。\n更換手機：在新手機重新綁定；每台手機的待辦各自保存。");
        TextView note = text(activity, "手機需開機、連網並可在背景執行。共用服務每月最多 200 則提醒，所有人合計，測試訊息也計入。", 13, false);
        note.setPadding(0, gap, 0, 0);
        content.addView(note);
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.addView(content);
        new AppDialog.Builder(activity).setTitle("LINE 綁定說明").setSubtitle("每支手機各自綁定，跟著五個步驟就能開始")
                .setView(scroll).setPositiveButton("知道了", null).show();
    }

    private static void step(Activity activity, LinearLayout parent, int gap, String heading, String body) {
        LinearLayout card = AppUi.row(activity);
        card.setGravity(android.view.Gravity.TOP);
        card.setPadding(gap * 2 / 3, gap, gap * 2 / 3, gap);
        card.setBackground(AppUi.shape(activity, AppUi.PAGE, 18, android.graphics.Color.TRANSPARENT));
        boolean numbered = heading.length() > 2 && heading.charAt(1) == '.';
        if (numbered) {
            TextView number = text(activity, heading.substring(0, 1), 14, true);
            number.setTextColor(AppUi.ACCENT);
            number.setGravity(android.view.Gravity.CENTER);
            number.setBackground(AppUi.shape(activity, AppUi.LIGHT, 11, android.graphics.Color.TRANSPARENT));
            LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(AppUi.dp(activity, 30), AppUi.dp(activity, 30));
            numberParams.setMarginEnd(AppUi.dp(activity, 10));
            card.addView(number, numberParams);
        }
        LinearLayout detail = AppUi.column(activity);
        TextView title = text(activity, numbered ? heading.substring(3) : heading, 15, true);
        title.setPadding(0, AppUi.dp(activity, 3), 0, AppUi.dp(activity, 7));
        detail.addView(title);
        TextView explanation = text(activity, body, 14, false);
        explanation.setTextColor(AppUi.MUTED);
        detail.addView(explanation);
        card.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = AppUi.dp(activity, 10);
        parent.addView(card, params);
    }

    private static TextView text(Activity activity, String value, int size, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(0xFF20372C);
        view.setLineSpacing(4 * activity.getResources().getDisplayMetrics().density, 1f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
}
