package com.aeriq.app.data;
/*
 * Fichero: AeriqFieldClient.java
 * Autor: Codigo Norte
 * Descripción: Cliente de field.php: asignación del sensor, historial y envío idempotente de lecturas.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.location.Location;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.aeriq.app.ble.LiveMeasurement;
import org.json.*;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;

public final class AeriqFieldClient implements AutoCloseable {
    private final Supplier<String> token;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean syncing = new AtomicBoolean();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final Supplier<Long> owner;
    private final ReadingOutbox outbox;
    private final Context context;
    public volatile boolean historyTruncated;
    public volatile long historyFetchedAt;
    private volatile boolean closed;

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         AeriqFieldClient() -->
    //     <--
    // Text | Z
    //
    // ----------------------------------------------------------------
    public AeriqFieldClient(Context context, Supplier<String> token, Supplier<Long> owner) {
        this.context = context.getApplicationContext();
        this.token = token; this.owner = owner;
        outbox = new ReadingOutbox(context.getApplicationContext());
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red
    // - credential: Text, action: Text, body: Datos
    //     -->
    //         request() <--
    //     <--
    // Datos | Exception | IllegalStateException | IllegalStateException
    //
    // Envía una solicitud al servicio y devuelve la respuesta validada.
    //
    // ----------------------------------------------------------------
    private JSONObject request(String credential, String action, JSONObject body) throws Exception {
        if (!credential.equals(token.get())) throw new IllegalStateException("La sesión ha cambiado");
        String endpoint = ApiRoutes.FIELD + (action.isEmpty() ? "" : "?action=" + action);
        JsonHttp.Response response = JsonHttp.request(endpoint, body, credential);
        if (!response.ok()) throw new IllegalStateException(response.message());
        return response.json;
    }

    private interface Decoder<T> { T decode(JSONObject row) throws JSONException; }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // - action: Text, key: Text, decoder: Decoder
    //     -->
    //         list() <--
    //
    // ----------------------------------------------------------------
    private <T> void list(String action, String key, Decoder<T> decoder, BiConsumer<List<T>, String> done) {
        String credential = token.get();
        if (credential == null) {
            done.accept(Collections.emptyList(), "Inicia sesión");
            return;
        }
        worker.execute(() -> {
            List<T> rows = new ArrayList<>();
            String error = null;
            try {
                JSONArray data = request(credential, action, null).getJSONArray(key);
                for (int i = 0; i < data.length(); i++) rows.add(decoder.decode(data.getJSONObject(i)));
            } catch (Exception failure) { error = failure.getMessage(); }
            String message = error;
            main.post(() -> {
                if (!closed && credential.equals(token.get())) done.accept(rows, message);
            });
        });
    }

    // ----------------------------------------------------------------
    //
    // +
    //         assignments() <--
    //
    // ----------------------------------------------------------------
    public void assignments(BiConsumer<List<OrbAssignment>, String> done) {
        list("", "assignments", OrbAssignment::new, done);
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // +
    //         campaignComparison() -->
    //
    // T73: comparación de zonas con los datos de la campaña del admin (mobile-team.php?action=compare).
    // Síncrono: lo llama la pantalla «Comparar zonas» desde su propio hilo de trabajo.
    //
    // ----------------------------------------------------------------
    public JSONObject campaignComparison(int hours) throws Exception {
        String credential = token.get();
        if (credential == null) throw new IllegalStateException("Inicia sesión");
        JsonHttp.Response response = JsonHttp.request(ApiRoutes.TEAM + "?action=compare&period=" + hours, null, credential);
        if (!response.ok()) throw new IllegalStateException(response.message());
        return response.json;
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // +
    //         summary() -->
    //
    // T72: resumen de actividad del portador (field.php?action=summary). null si no se ha podido leer.
    //
    // ----------------------------------------------------------------
    public void summary(BiConsumer<ActivitySummary, String> done) {
        String credential = token.get();
        if (credential == null) { done.accept(null, "Inicia sesión"); return; }
        worker.execute(() -> {
            ActivitySummary value = null; String error = null;
            try { value = ActivitySummary.fromJson(request(credential, "summary", null).getJSONObject("summary")); }
            catch (Exception failure) { error = failure.getMessage(); }
            ActivitySummary result = value; String message = error;
            main.post(() -> { if (!closed && credential.equals(token.get())) done.accept(result, message); });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores, escribe archivos
    // +
    //         history() -->
    //
    // ----------------------------------------------------------------
    public void history(BiConsumer<List<StoredReading>, String> done) {
        String credential = token.get(); long account = owner.get();
        if (credential == null || account == 0) { done.accept(Collections.emptyList(), "Inicia sesión"); return; }
        worker.execute(() -> {
            List<StoredReading> rows = new ArrayList<>(); org.json.JSONArray raw = new org.json.JSONArray();
            String failure = null; boolean more = false; long cursor = 0;
            try {
                do {
                    JSONObject page = request(credential, "history&paged=1" + (cursor > 0 ? "&before=" + cursor : ""), null);
                    JSONArray data = page.getJSONArray("readings");
                    for (int i = 0; i < data.length(); i++) { raw.put(data.getJSONObject(i)); rows.add(StoredReading.fromJson(data.getJSONObject(i))); }
                    more = page.optBoolean("hasMore", !page.has("hasMore") && data.length() >= 1000);
                    long next = page.optLong("nextBefore", 0);
                    if (next <= 0 || next == cursor) break;
                    cursor = next;
                } while (more && rows.size() < 10_000);
                historyTruncated = more; historyFetchedAt = System.currentTimeMillis();
                LocalJsonCache.write(context, "history-" + account, JsonHttp.object("readings", raw, "at", historyFetchedAt, "truncated", more));
            } catch (Exception error) {
                JSONObject cache = LocalJsonCache.read(context, "history-" + account);
                if (rows.isEmpty() && cache != null) try {
                    JSONArray data = cache.getJSONArray("readings");
                    for (int i = 0; i < data.length(); i++) rows.add(StoredReading.fromJson(data.getJSONObject(i)));
                    historyFetchedAt = cache.getLong("at"); historyTruncated = cache.optBoolean("truncated");
                } catch (JSONException ignored) {}
                historyTruncated = true;
                failure = rows.isEmpty() ? "No se pudo consultar el historial y no hay copia local. Reintenta con conexión." : "Sin conexión. Muestra guardada el " + new java.text.SimpleDateFormat("d/M HH:mm", Locale.getDefault()).format(new Date(historyFetchedAt))
                    + ". No representa datos en directo.";
            }
            String resultError = failure;
            main.post(() -> { if (!closed && credential.equals(token.get()) && account == owner.get()) done.accept(rows, resultError); });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // + reading: LiveMeasurement, assignment: OrbAssignment, location: Location
    //     -->
    //         upload() -->
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public void upload(LiveMeasurement reading, OrbAssignment assignment, Location location, Consumer<String> done) {
        String credential = token.get();
        long account = owner.get();
        if (credential == null || account == 0) {
            done.accept("No guardado: inicia sesión");
            return;
        }
        if (assignment.simulated) {
            done.accept("No guardado: selecciona un sensor real");
            return;
        }
        // Persistir no espera a la red: un timeout HTTP no retrasa la captura BLE.
        writer.execute(() -> {
            try {
                SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
                date.setTimeZone(TimeZone.getTimeZone("UTC"));
                String event = UUID.randomUUID().toString();
                JSONObject body = JsonHttp.object("eventId", event, "deviceId", assignment.id,
                    "campaignId", assignment.campaignId, "assignmentId", assignment.assignmentId,
                    "unit", reading.reading.unit(), "address", reading.address, "type", reading.reading.typeId,
                    "value", reading.reading.value, "capturedAt", date.format(new Date(reading.receivedAtMillis)),
                    "counter", reading.reading.counter, "rssi", reading.rssi);
                if (location != null) {
                    body.put("latitude", location.getLatitude());
                    body.put("longitude", location.getLongitude());
                    body.put("accuracy", location.getAccuracy());
                }
                outbox.add(account, event, body.toString());
                pendingCount = outbox.count(account, false);
                main.post(() -> {
                    if (!closed && credential.equals(token.get()) && account == owner.get()) {
                        done.accept("Lectura guardada en el móvil; sincronizando…");
                        flushPending(done);
                    }
                });
            } catch (Exception error) {
                postStatus(credential, account, "Error al guardar en el móvil: " + error.getMessage(), done);
            }
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // +
    //         team() <--
    //     <--
    // 0 | IllegalStateException
    //
    // ----------------------------------------------------------------
    public void team(BiConsumer<CampaignTeam, String> done) {
        String credential = token.get();
        if (credential == null) { done.accept(CampaignTeam.empty(), "Inicia sesión"); return; }
        worker.execute(() -> {
            CampaignTeam team = CampaignTeam.empty();
            String error = null;
            try {
                JsonHttp.Response response = JsonHttp.request(ApiRoutes.TEAM, null, credential);
                if (!response.ok()) throw new IllegalStateException(response.message());
                team = new CampaignTeam(response.json);
            } catch (Exception failure) { error = failure.getMessage(); }
            CampaignTeam result = team;
            String message = error;
            main.post(() -> { if (!closed && credential.equals(token.get())) done.accept(result, message); });
        });
    }

    // ------------------------------------------------------------ Avisos (HU36, mobile-avisos.php)

    private interface Parser<T> { T parse(JSONObject data) throws JSONException; }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // - action: Text, body: Datos, parser: Parser, fallback: T
    //     -->
    //         notices() <--
    //     <--
    // 0 | IllegalStateException
    //
    // ----------------------------------------------------------------
    private <T> void notices(String action, JSONObject body, Parser<T> parser, T fallback, BiConsumer<T, String> done) {
        String credential = token.get();
        if (credential == null) { done.accept(fallback, "Inicia sesión"); return; }
        worker.execute(() -> {
            T result = fallback;
            String error = null;
            try {
                JsonHttp.Response response = JsonHttp.request(ApiRoutes.NOTICES + "?action=" + action, body, credential);
                if (!response.ok()) throw new IllegalStateException(response.message());
                result = parser.parse(response.json);
            } catch (Exception failure) { error = failure.getMessage(); }
            T value = result;
            String message = error;
            main.post(() -> { if (!closed && credential.equals(token.get())) done.accept(value, message); });
        });
    }

    // ----------------------------------------------------------------
    //
    // +
    //         notices() <--
    //
    // ----------------------------------------------------------------
    public void notices(BiConsumer<Notices.Inbox, String> done) {
        notices("notices", null, Notices::inbox, Notices.Inbox.empty(), done);
    }

    // ----------------------------------------------------------------
    //
    // + id: N
    //     -->
    //         notice() <--
    //
    // ----------------------------------------------------------------
    public void notice(long id, BiConsumer<Notices.Conversation, String> done) {
        notices("notice&id=" + id, null, Notices::conversation, null, done);
    }

    // ----------------------------------------------------------------
    //
    // + to: Z, subject: Text, text: Text, request_id: Text
    //     -->
    //         createNotice() <--
    //
    // ----------------------------------------------------------------
    public void createNotice(long to, String subject, String text, String requestId, BiConsumer<String, String> done) {
        notices("notice-create", JsonHttp.object("to", to, "subject", subject, "message", text, "requestId", requestId),
            data -> data.optString("message", "Mensaje enviado."), null, done);
    }

    // ----------------------------------------------------------------
    //
    // + id: N, text: Text, request_id: Text
    //     -->
    //         replyNotice() <--
    //
    // ----------------------------------------------------------------
    public void replyNotice(long id, String text, String requestId, BiConsumer<String, String> done) {
        notices("notice-reply", JsonHttp.object("id", id, "message", text, "requestId", requestId),
            data -> data.optString("message", "Respuesta enviada."), null, done);
    }

    // ----------------------------------------------------------------
    //
    // + id: N
    //     -->
    //         closeNotice() <--
    //
    // ----------------------------------------------------------------
    public void closeNotice(long id, BiConsumer<String, String> done) {
        notices("notice-close", JsonHttp.object("id", id),
            data -> data.optString("message", "Conversación cerrada."), null, done);
    }

    /**
     * Admin de campaña: registra el sensor (deviceId null) o lo reasigna, siempre a un operador de su campaña.
     * El servidor aplica las reglas del panel web: un sensor por operador y la asignación anterior se cierra.
     */
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // + device_id: Z, name: Text, address: Text, worker_id: N, simulated: B
    //     -->
    //         assignOrb() <--
    //     <--
    // Text | IllegalStateException
    //
    // ----------------------------------------------------------------
    public void assignOrb(Long deviceId, String name, String address, long workerId, boolean simulated, Consumer<String> done) {
        String credential = token.get();
        if (credential == null) { done.accept("Inicia sesión"); return; }
        worker.execute(() -> {
            String error = null;
            try {
                JSONObject body = JsonHttp.object("name", name, "address", address, "worker", workerId,
                    "active", true, "simulated", simulated);
                if (deviceId != null) body.put("id", deviceId);
                JsonHttp.Response response = JsonHttp.request(ApiRoutes.TEAM, body, credential);
                if (!response.ok()) throw new IllegalStateException(response.message());
            } catch (Exception failure) { error = failure.getMessage(); }
            String message = error;
            main.post(() -> { if (!closed && credential.equals(token.get())) done.accept(message); });
        });
    }

    // ----------------------------------------------------------------
    //
    // - credential: Text, account: N, status: Text
    //     -->
    //         postStatus() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private void postStatus(String credential, long account, String status, Consumer<String> done) {
        main.post(() -> {
            if (!closed && credential.equals(token.get()) && account == owner.get()) done.accept(status);
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // +
    //         flushPending() -->
    //     <--
    // Text | IOException
    //
    // ----------------------------------------------------------------
    public void flushPending(Consumer<String> done) {
        String credential = token.get();
        long account = owner.get();
        if (closed || credential == null || account == 0 || !syncing.compareAndSet(false, true)) return;
        if (countsOwner != account) { countsOwner = account; pendingCount = 0; blockedCount = 0; confirmedAt = 0; }
        sender.execute(() -> {
            int saved = 0, discarded = 0;
            String error = "";
            try {
                for (ReadingOutbox.Entry entry : outbox.next(account)) {
                    if (closed || !credential.equals(token.get()) || account != owner.get()) break;
                    try {
                        JsonHttp.Response response = JsonHttp.request(ApiRoutes.FIELD, new JSONObject(entry.payload), credential);
                        if (!credential.equals(token.get()) || account != owner.get()) break;
                        if (!response.ok()) {
                            error = "HTTP " + response.status + ": " + response.message();
                            // No bloquear toda la cola por una asignación borrada/revocada.
                            if (response.status == 403 || response.status == 409 || response.status == 422) {
                                outbox.block(account, entry.event, error);
                                continue;
                            }
                            break;
                        }
                        if (!entry.event.equals(response.json.optString("eventId"))) throw new IOException("Confirmación del servidor incorrecta");
                        outbox.acknowledge(account, entry.event);
                        ++saved;
                        confirmedAt = System.currentTimeMillis();
                        // HU35: el servidor la guarda, pero como no válida (fuera de rango o anómala).
                        if (!response.json.optBoolean("valid", true)) ++discarded;
                    } catch (Exception failure) { error = failure.getMessage(); break; }
                }
                int remaining = outbox.count(account, false), blocked = outbox.count(account, true);
                pendingCount = remaining; blockedCount = blocked;
                String status = (saved > 0 ? "Servidor: " + saved + " lecturas confirmadas"
                    + (discarded > 0 ? " (" + discarded + " descartadas por estar fuera de rango o ser anómalas)" : "") + ". " : "")
                    + remaining + " pendientes · " + blocked + " requieren revisión";
                if (!error.isEmpty()) status += ". " + error;
                if (remaining == 0 && blocked == 0 && saved == 0) return;
                postStatus(credential, account, status, done);
            } catch (Exception failure) {
                postStatus(credential, account, "Error de sincronización: " + failure.getMessage(), done);
            } finally { syncing.set(false); }
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // +
    //         retryPending() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public void retryPending(Consumer<String> done) {
        long account = owner.get();
        if (closed || account == 0) return;
        writer.execute(() -> {
            outbox.retry(account);
            main.post(() -> { if (!closed && account == owner.get()) flushPending(done); });
        });
    }

    public volatile int pendingCount, blockedCount;
    public volatile long confirmedAt;
    private long countsOwner;
    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // +
    //         pendingSummary() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public void pendingSummary(Consumer<String> done) {
        long account = owner.get();
        writer.execute(() -> {
            String summary = account == 0 ? "Inicia sesión con la cuenta propietaria." : outbox.summary(account);
            main.post(() -> { if (!closed && account == owner.get()) done.accept(summary); });
        });
    }
    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // +
    //         clearPending() -->
    //
    // ----------------------------------------------------------------
    public void clearPending(Runnable done) {
        long account = owner.get();
        if (account == 0) return;
        writer.execute(() -> { outbox.clear(account); pendingCount = 0; blockedCount = 0;
            main.post(() -> { if (!closed && account == owner.get()) done.run(); }); });
    }
    // ----------------------------------------------------------------
    //
    // +
    //         close() -->
    //
    // ----------------------------------------------------------------
    @Override public void close() {
        closed = true;
        worker.shutdownNow();
        // Las escrituras ya recibidas se completan incluso si se destruye la Activity.
        writer.shutdown();
        sender.shutdown();
        CompletableFuture.runAsync(() -> {
            try {
                if (writer.awaitTermination(60, TimeUnit.SECONDS) && sender.awaitTermination(60, TimeUnit.SECONDS)) outbox.close();
            } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
    }
}
