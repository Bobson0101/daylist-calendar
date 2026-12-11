package com.daylist.app;

import android.content.Context;

public final class LineConnection {
    private LineConnection() { }
    public static boolean configured(Context context) {
        return RelaySettings.configured(context) || LineSettings.configured(context);
    }
}
