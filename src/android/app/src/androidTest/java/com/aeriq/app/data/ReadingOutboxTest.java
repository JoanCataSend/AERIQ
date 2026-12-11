package com.aeriq.app.data;
/*
 * Fichero: ReadingOutboxTest.java
 * Autor: Codigo Norte
 * Descripción: Prueba instrumentada de la cola de lecturas pendientes (SQLite real del dispositivo).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public final class ReadingOutboxTest {
    // ----------------------------------------------------------------
    //
    // +
    //         persistsAcrossReopenAndKeepsAccountsIsolated() <--
    //
    // ----------------------------------------------------------------
    @Test public void persistsAcrossReopenAndKeepsAccountsIsolated() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "test-outbox-" + UUID.randomUUID() + ".db";
        ReadingOutbox queue = new ReadingOutbox(context, name);
        try {
            queue.add(7, "event-a", "{\"eventId\":\"event-a\",\"assignmentId\":12}");
            queue.add(8, "event-b", "{\"eventId\":\"event-b\"}");
            queue.close();
            queue = new ReadingOutbox(context, name);
            assertEquals(1, queue.next(7).size());
            assertEquals("event-a", queue.next(7).get(0).event);
            assertTrue(queue.next(7).get(0).payload.contains("\"assignmentId\":12"));
            queue.acknowledge(8, "event-a");
            assertEquals(1, queue.count(7, false));
            queue.block(7, "event-a", "HTTP 409: asignación retirada");
            assertTrue(queue.next(7).isEmpty());
            assertEquals(1, queue.count(7, true));
            assertEquals(1, queue.next(8).size());
            queue.retry(8);
            assertEquals(1, queue.count(7, true));
            queue.retry(7);
            assertEquals("event-a", queue.next(7).get(0).event);
            queue.acknowledge(7, "event-a");
            assertTrue(queue.next(7).isEmpty());
            assertEquals(1, queue.count(8, false));
        } finally { queue.close(); context.deleteDatabase(name); }
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe la base de datos local
    // +
    //         migratesPlaintextWithoutLosingPendingOrBlockedRows() -->
    //
    // ----------------------------------------------------------------
    @Test public void migratesPlaintextWithoutLosingPendingOrBlockedRows() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "test-migration-" + UUID.randomUUID() + ".db";
        android.database.sqlite.SQLiteDatabase old = context.openOrCreateDatabase(name, 0, null);
        old.execSQL("CREATE TABLE outbox(event TEXT PRIMARY KEY,owner INTEGER NOT NULL,payload TEXT NOT NULL,blocked INTEGER NOT NULL DEFAULT 0,error TEXT NOT NULL DEFAULT '')");
        old.execSQL("CREATE INDEX owner_pending ON outbox(owner,blocked)");
        old.execSQL("INSERT INTO outbox VALUES('pending',7,'{\"latitude\":39.1}',0,'')");
        old.execSQL("INSERT INTO outbox VALUES('blocked',8,'{\"latitude\":39.2}',1,'assignment removed')");
        old.setVersion(1); old.close();
        try (ReadingOutbox queue = new ReadingOutbox(context, name)) {
            assertEquals("{\"latitude\":39.1}", queue.next(7).get(0).payload);
            assertEquals(1, queue.count(8, true));
            try (android.database.Cursor c = queue.getReadableDatabase().rawQuery("SELECT payload FROM outbox", null)) {
                while (c.moveToNext()) { assertTrue(c.getString(0).startsWith("v2:")); assertFalse(c.getString(0).contains("latitude")); }
            }
            queue.clear(7); assertEquals(0, queue.count(7, false)); assertEquals(1, queue.count(8, true));
        } finally { context.deleteDatabase(name); }
    }
}
