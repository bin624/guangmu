package com.github.catvod.crawler;

import android.util.Log;

public final class SpiderDebug {
    private SpiderDebug() {}
    public static void log(Throwable error) {
        if (error != null) Log.w("TvBoxSpider", error.getMessage(), error);
    }
    public static void log(String message) {
        Log.d("TvBoxSpider", message == null ? "" : message);
    }
    public static String ec(int code) { return ""; }
}
