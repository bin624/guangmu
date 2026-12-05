package com.github.catvod;

import android.content.Context;
import java.lang.ref.WeakReference;

public final class Init {
    private static volatile WeakReference<Context> context = new WeakReference<>(null);
    private Init() {}
    public static void set(Context value) {
        context = new WeakReference<>(value == null ? null : value.getApplicationContext());
    }
    public static Context context() {
        return context.get();
    }
}
