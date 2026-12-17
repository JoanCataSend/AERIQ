package com.aeriq.app.data;
/*
 * Fichero: ReadingOutbox.java
 * Autor: Codigo Norte
 * Descripción: Cola SQLite de lecturas pendientes de envío, con reintentos y bloqueo de las rechazadas.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

public final class ReadingOutbox extends SQLiteOpenHelper {
    public static final class Entry {
        public final String event, payload;
        // ----------------------------------------------------------------
        //
        // + event: Text, payload: Text
        //     -->
        //         Entry() -->
        //
        // ----------------------------------------------------------------
        Entry(String event, String payload) { this.event = event; this.payload = payload; }
    }

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         ReadingOutbox() -->
    //
    // ----------------------------------------------------------------
    public ReadingOutbox(Context context) { this(context, "aeriq-pending-readings.db"); }

    // ----------------------------------------------------------------
    //
    // + context: Contexto, name: Text
    //     -->
    //         ReadingOutbox() -->
    //
    // ----------------------------------------------------------------
    ReadingOutbox(Context context, String name) { super(context, name, null, 2); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + db: SQLiteDatabase
    //     -->
    //         onCreate() --x
    //
    // ----------------------------------------------------------------
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE outbox (event TEXT PRIMARY KEY, owner INTEGER NOT NULL, payload TEXT NOT NULL, blocked INTEGER NOT NULL DEFAULT 0, error TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX owner_pending ON outbox(owner,blocked)");
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + db: SQLiteDatabase, old_version: Z, new_version: Z
    //     -->
    //         onUpgrade() --x
    //
    // ----------------------------------------------------------------
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0");
            try (Cursor cursor = db.rawQuery("SELECT event,payload FROM outbox", null)) {
                while (cursor.moveToNext()) {
                    ContentValues row = new ContentValues();
                    row.put("payload", PayloadCipher.seal(cursor.getString(1)));
                    row.put("created_at", System.currentTimeMillis());
                    db.update("outbox", row, "event=?", new String[]{cursor.getString(0)});
                }
            }
        }
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z, event: Text, payload: Text
    //     -->
    //         add() -->
    //
    // ----------------------------------------------------------------
    public void add(long owner, String event, String payload) {
        ContentValues row = new ContentValues();
        row.put("owner", owner); row.put("event", event); row.put("payload", PayloadCipher.seal(payload)); row.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insertOrThrow("outbox", null, row);
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z
    //     -->
    //         next() -->
    //     <--
    // [ Entry ]
    //
    // ----------------------------------------------------------------
    public List<Entry> next(long owner) {
        List<Entry> rows = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT event,payload FROM outbox WHERE owner=? AND blocked=0 ORDER BY rowid LIMIT 20", new String[]{Long.toString(owner)})) {
            while (c.moveToNext()) {
                try { rows.add(new Entry(c.getString(0), PayloadCipher.open(c.getString(1)))); }
                catch (IllegalStateException error) { block(owner, c.getString(0), error.getMessage()); }
            }
        }
        return rows;
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z, event: Text
    //     -->
    //         acknowledge() -->
    //
    // ----------------------------------------------------------------
    public void acknowledge(long owner, String event) {
        getWritableDatabase().delete("outbox", "owner=? AND event=?", new String[]{Long.toString(owner),event});
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z, event: Text, error: Text
    //     -->
    //         block() -->
    //
    // ----------------------------------------------------------------
    public void block(long owner, String event, String error) {
        ContentValues row = new ContentValues(); row.put("blocked", 1); row.put("error", error);
        getWritableDatabase().update("outbox", row, "owner=? AND event=?", new String[]{Long.toString(owner),event});
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z
    //     -->
    //         retry() -->
    //
    // ----------------------------------------------------------------
    public void retry(long owner) {
        ContentValues row = new ContentValues(); row.put("blocked", 0); row.put("error", "");
        getWritableDatabase().update("outbox", row, "owner=?", new String[]{Long.toString(owner)});
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z, blocked: B
    //     -->
    //         count() -->
    //     <--
    // N
    //
    // ----------------------------------------------------------------
    public int count(long owner, boolean blocked) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM outbox WHERE owner=? AND blocked=?", new String[]{Long.toString(owner),blocked ? "1" : "0"})) {
            c.moveToFirst(); return c.getInt(0);
        }
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z
    //     -->
    //         clear() -->
    //
    // ----------------------------------------------------------------
    public void clear(long owner) { getWritableDatabase().delete("outbox", "owner=?", new String[]{String.valueOf(owner)}); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // + owner: Z
    //     -->
    //         summary() -->
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String summary(long owner) {
        StringBuilder text = new StringBuilder(count(owner, false) + " pendientes · " + count(owner, true) + " requieren revisión");
        try (Cursor c = getReadableDatabase().rawQuery("SELECT error FROM outbox WHERE owner=? AND blocked=1 LIMIT 8", new String[]{String.valueOf(owner)})) {
            while (c.moveToNext()) text.append("\n• ").append(c.getString(0));
        }
        return text.toString();
    }

}
