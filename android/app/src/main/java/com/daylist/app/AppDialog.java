package com.daylist.app;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.LinkedHashMap;
import java.util.Map;

public class AppDialog extends Dialog {
    public static final int BUTTON_POSITIVE = -1;
    public static final int BUTTON_NEGATIVE = -2;
    public static final int BUTTON_NEUTRAL = -3;
    private final Map<Integer, AppButton> buttons = new LinkedHashMap<>();

    protected AppDialog(Context context) {
        super(context, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.35f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    protected void build(String title, String subtitle, View body, Map<Integer, String> labels,
                         Map<Integer, DialogInterface.OnClickListener> listeners) {
        Context context = getContext();
        super.setTitle(title);
        LinearLayout card = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int available = MeasureSpec.getSize(heightSpec);
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * 0.9f);
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) limit = Math.min(limit, available);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(AppUi.shape(context, Color.WHITE, 26, Color.TRANSPARENT));
        card.setClipToOutline(true);
        LinearLayout header = AppUi.column(context);
        header.setPadding(AppUi.dp(context, 20), AppUi.dp(context, 14), AppUi.dp(context, 12), AppUi.dp(context, 14));
        LinearLayout heading = AppUi.row(context);
        TextView name = AppUi.text(context, title, 21, AppUi.INK, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        AppButton close = new AppButton(context).style(Color.TRANSPARENT, AppUi.MUTED);
        close.setText("×");
        close.setTextSize(26);
        close.setContentDescription("關閉" + title);
        close.setOnClickListener(view -> cancel());
        heading.addView(close, new LinearLayout.LayoutParams(AppUi.dp(context, 48), AppUi.dp(context, 48)));
        header.addView(heading);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView detail = AppUi.text(context, subtitle, 13, AppUi.MUTED, false);
            detail.setPadding(0, AppUi.dp(context, 1), AppUi.dp(context, 8), 0);
            header.addView(detail);
        }
        card.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (body instanceof ScrollView) ((ScrollView) body).setVerticalScrollBarEnabled(false);
        card.addView(body, new LinearLayout.LayoutParams(-1, -2, 1));
        if (!labels.isEmpty()) {
            LinearLayout actions = AppUi.row(context);
            actions.setPadding(AppUi.dp(context, 16), AppUi.dp(context, 12), AppUi.dp(context, 16), AppUi.dp(context, 16));
            actions.setBackgroundColor(Color.WHITE);
            int textLength = labels.values().stream().mapToInt(String::length).sum();
            boolean vertical = textLength > 18;
            if (vertical) actions.setOrientation(LinearLayout.VERTICAL);
            int index = 0;
            for (Map.Entry<Integer, String> entry : labels.entrySet()) {
                int which = entry.getKey();
                AppButton button = new AppButton(context);
                button.setText(entry.getValue());
                if (which == BUTTON_POSITIVE) button.style(AppUi.ACCENT, Color.WHITE);
                else if (which == BUTTON_NEUTRAL) button.style(0xFFFBF0EC, AppUi.RED);
                else button.style(AppUi.LIGHT, AppUi.ACCENT);
                button.setId(which == BUTTON_POSITIVE ? android.R.id.button1
                        : which == BUTTON_NEGATIVE ? android.R.id.button2 : android.R.id.button3);
                button.setOnClickListener(view -> {
                    DialogInterface.OnClickListener listener = listeners.get(which);
                    if (listener != null) listener.onClick(this, which);
                    dismiss();
                });
                buttons.put(which, button);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(vertical ? -1 : 0, -2, vertical ? 0 : 1);
                if (index++ > 0) {
                    if (vertical) params.topMargin = AppUi.dp(context, 8);
                    else params.setMarginStart(AppUi.dp(context, 8));
                }
                actions.addView(button, params);
            }
            card.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        } else AppUi.space(card, 12);
        setContentView(card);
    }

    public AppButton getButton(int which) { return buttons.get(which); }

    @Override
    public void show() {
        super.show();
        Window window = getWindow();
        if (window != null) {
            int width = Math.min(AppUi.dp(getContext(), 560), getContext().getResources().getDisplayMetrics().widthPixels - AppUi.dp(getContext(), 24));
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }
    }

    public static final class Builder {
        private final Context context;
        private String title = "";
        private String subtitle;
        private CharSequence message;
        private View body;
        private String[] items;
        private DialogInterface.OnClickListener itemListener;
        private final Map<Integer, String> labels = new LinkedHashMap<>();
        private final Map<Integer, DialogInterface.OnClickListener> listeners = new LinkedHashMap<>();

        public Builder(Context context) { this.context = context; }
        public Builder setTitle(String value) { title = value; return this; }
        public Builder setSubtitle(String value) { subtitle = value; return this; }
        public Builder setMessage(CharSequence value) { message = value; return this; }
        public Builder setView(View value) { body = value; return this; }
        public Builder setItems(String[] value, DialogInterface.OnClickListener listener) {
            items = value; itemListener = listener; return this;
        }
        public Builder setPositiveButton(String value, DialogInterface.OnClickListener listener) { return action(BUTTON_POSITIVE, value, listener); }
        public Builder setNegativeButton(String value, DialogInterface.OnClickListener listener) { return action(BUTTON_NEGATIVE, value, listener); }
        public Builder setNeutralButton(String value, DialogInterface.OnClickListener listener) { return action(BUTTON_NEUTRAL, value, listener); }
        private Builder action(int which, String value, DialogInterface.OnClickListener listener) {
            labels.put(which, value); listeners.put(which, listener); return this;
        }

        public AppDialog create() {
            AppDialog dialog = new AppDialog(context);
            if (body == null) {
                LinearLayout content = AppUi.column(context);
                content.setPadding(AppUi.dp(context, 20), 0, AppUi.dp(context, 20), AppUi.dp(context, 8));
                if (message != null) content.addView(AppUi.text(context, message, 15, AppUi.MUTED, false));
                if (items != null) {
                    for (int index = 0; index < items.length; index++) {
                        final int position = index;
                        LinearLayout item = AppUi.row(context);
                        item.setPadding(AppUi.dp(context, 14), AppUi.dp(context, 18), AppUi.dp(context, 14), AppUi.dp(context, 18));
                        item.setBackground(AppUi.ripple(context, AppUi.PAGE, 16, Color.TRANSPARENT));
                        item.setFocusable(true);
                        item.addView(AppUi.text(context, items[index], 16, AppUi.INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                        item.addView(AppUi.text(context, "›", 23, AppUi.ACCENT, false));
                        item.setOnClickListener(view -> {
                            if (itemListener != null) itemListener.onClick(dialog, position);
                            dialog.dismiss();
                        });
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                        params.bottomMargin = AppUi.dp(context, 8);
                        content.addView(item, params);
                    }
                }
                ScrollView scroll = new ScrollView(context);
                scroll.addView(content);
                body = scroll;
            }
            LinkedHashMap<Integer, String> ordered = new LinkedHashMap<>();
            for (int which : new int[]{BUTTON_NEUTRAL, BUTTON_NEGATIVE, BUTTON_POSITIVE}) {
                if (labels.containsKey(which)) ordered.put(which, labels.get(which));
            }
            dialog.build(title, subtitle, body, ordered, listeners);
            return dialog;
        }

        public AppDialog show() { AppDialog dialog = create(); dialog.show(); return dialog; }
    }
}
