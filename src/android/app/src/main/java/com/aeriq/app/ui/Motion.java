package com.aeriq.app.ui;
import android.content.Context;
import android.provider.Settings;
/** Respect the platform animation preference, including API 24. */
public final class Motion {
    // ----------------------------------------------------------------
    //
    // -
    //         Motion() -->
    //
    // ----------------------------------------------------------------
    private Motion() {}
    // ----------------------------------------------------------------
    //
    // + context: Contexto, millis: N
    //     -->
    //         duration() --x
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    public static long duration(Context context, long millis) {
        return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ? 0L : millis;
    }
}
