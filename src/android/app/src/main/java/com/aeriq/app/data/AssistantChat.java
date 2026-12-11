package com.aeriq.app.data;
/*
 * Fichero: AssistantChat.java
 * Autor: Codigo Norte
 * Descripción: Conversación con el asistente (assistant.php). Ver doc/asistente.md.
 * Fecha: 2026-12-09
 * Copyright (c) 2026 Codigo Norte
 */
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;

/** Vive en ScreenState: se conserva al ir y volver del mapa, y se vacía al cambiar de cuenta o cerrar la app. */
public final class AssistantChat {
    public static final int MAX_LENGTH = 500;
    // La primera respuesta puede tardar mientras se carga el modelo.
    private static final int TIMEOUT_MS = 300000;

    public static final class Message {
        public final boolean mine;
        public final String text;

        // ----------------------------------------------------------------
        //
        // + mine: B, text: Text
        //     -->
        //         Message() -->
        //
        // Un mensaje de la persona (mine) o del asistente.
        //
        // ----------------------------------------------------------------
        Message(boolean mine, String text) { this.mine = mine; this.text = text; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    public final List<Message> messages = new ArrayList<>();
    public boolean busy;
    /** Error de la última pregunta, o null. */
    public String error;
    private Runnable listener;
    private long owner;
    // Cambia al vaciar la conversación: una respuesta que llega tarde se descarta.
    private int session;

    // ----------------------------------------------------------------
    //
    // +
    //         listen() -->
    //
    // Avisa a la pantalla abierta cuando cambia la conversación.
    //
    // ----------------------------------------------------------------
    public void listen(Runnable listener) { this.listener = listener; }

    // ----------------------------------------------------------------
    //
    // + account: N
    //     -->
    //         claim() -->
    //
    // Vacía la conversación si era de otra cuenta (0 = sin cuenta).
    //
    // ----------------------------------------------------------------
    public void claim(long account) {
        if (owner == account) return;
        clear();
        owner = account;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         clear() -->
    //
    // Empieza una conversación nueva.
    //
    // ----------------------------------------------------------------
    public void clear() {
        session++;
        messages.clear();
        busy = false;
        error = null;
    }

    // ----------------------------------------------------------------
    //
    // + text: Text, token: Text
    //     -->
    //         ask() -->
    //     <--
    // B
    //
    // Envía una pregunta nueva. Falso si está vacía o ya hay otra en curso.
    //
    // ----------------------------------------------------------------
    public boolean ask(String text, String token) {
        String question = text.trim();
        if (busy || question.isEmpty()) return false;
        messages.add(new Message(true, question));
        send(token);
        return true;
    }

    // ----------------------------------------------------------------
    //
    // + token: Text
    //     -->
    //         retry() <--
    //
    // Reenvía tal cual la última pregunta, que ha fallado.
    //
    // ----------------------------------------------------------------
    public void retry(String token) {
        if (!busy && error != null) send(token);
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // - token: Text
    //     -->
    //         send() -->
    //
    // Pide respuesta a la última pregunta con los 6 mensajes anteriores como contexto.
    //
    // ----------------------------------------------------------------
    private void send(String token) {
        busy = true;
        error = null;
        int last = messages.size() - 1, mine = session;
        JSONArray history = new JSONArray();
        for (Message message : messages.subList(Math.max(0, last - 6), last)) {
            history.put(JsonHttp.object("role", message.mine ? "user" : "assistant",
                "content", message.text.substring(0, Math.min(MAX_LENGTH, message.text.length()))));
        }
        org.json.JSONObject body = JsonHttp.object("message", messages.get(last).text, "conversationHistory", history);
        // Las cuentas son de Plesk: con el asistente del portátil se pregunta como visitante.
        String credential = ApiRoutes.ASSISTANT_IS_LOCAL ? null : token;
        new Thread(() -> {
            String reply = null, failure = null;
            try {
                JsonHttp.Response response = JsonHttp.request(ApiRoutes.ASSISTANT, body, credential, TIMEOUT_MS);
                if (response.ok()) reply = response.json.getString("reply");
                else failure = response.message();
            } catch (SocketTimeoutException slow) {
                failure = "El asistente está tardando demasiado.";
            } catch (IOException offline) {
                // Con causa JSON ha contestado el servidor, pero sin asistente (por ejemplo, un 404).
                failure = offline.getCause() instanceof JSONException ? "El asistente todavía no está disponible."
                    : "No se ha podido conectar con el asistente.";
            } catch (Exception invalid) {
                failure = "El asistente ha tenido un problema.";
            }
            String text = reply, problem = failure;
            main.post(() -> {
                if (mine != session) return;
                busy = false;
                error = problem;
                if (text != null) messages.add(new Message(false, text));
                if (listener != null) listener.run();
            });
        }, "aeriq-asistente").start();
        if (listener != null) listener.run();
    }
}
