package com.aeriq.app.data;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Private atomic cache, encrypted at application level. A failed write preserves the previous snapshot. */
public final class LocalJsonCache {
    // ----------------------------------------------------------------
    //
    // # effects: escribe archivos
    // + context: Contexto, key: Text, data: Datos
    //     -->
    //         write() --x
    //
    // ----------------------------------------------------------------
    public static void write(Context context, String key, JSONObject data) {
        AtomicFile file = new AtomicFile(new File(context.getFilesDir(), "cache-" + key + ".json"));
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(PayloadCipher.seal(data.toString()).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (Exception error) { if (stream != null) file.failWrite(stream); }
    }
    // ----------------------------------------------------------------
    //
    // + context: Contexto, key: Text
    //     -->
    //         read() --x
    //     <--
    // Datos
    //
    // ----------------------------------------------------------------
    public static JSONObject read(Context context, String key) {
        File path = new File(context.getFilesDir(), "cache-" + key + ".json");
        if (!path.exists() || path.length() > 12_000_000) return null;
        try { return new JSONObject(PayloadCipher.open(new String(new AtomicFile(path).readFully(), StandardCharsets.UTF_8))); }
        catch (Exception error) { return null; }
    }
}
