package com.daylist.app;

public final class TaskColors {
    public static final int DEFAULT = 0xFF256B55;
    public static final int[] VALUES = {DEFAULT, 0xFF3261B6, 0xFF8254B4, 0xFFAC541F, 0xFFAE4562, 0xFF247982};
    public static final String[] NAMES = {"綠色", "藍色", "紫色", "橘色", "玫紅", "青色"};

    private TaskColors() {
    }

    public static int normalize(int color) {
        for (int candidate : VALUES) {
            if (candidate == color) {
                return color;
            }
        }
        return DEFAULT;
    }

    public static String name(int color) {
        for (int index = 0; index < VALUES.length; index++) {
            if (VALUES[index] == color) {
                return NAMES[index];
            }
        }
        return NAMES[0];
    }

    public static int light(int color) {
        int red = ((color >> 16) & 255) * 12 / 100 + 255 * 88 / 100;
        int green = ((color >> 8) & 255) * 12 / 100 + 255 * 88 / 100;
        int blue = (color & 255) * 12 / 100 + 255 * 88 / 100;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }
}
