package com.aeriq.app.data;
/*
 * Fichero: AeriqAuthManager.java
 * Autor: Codigo Norte
 * Descripción: Cliente de cuentas de la app: inicio de sesión, perfil, recuperación y cierre de sesión contra mobile-auth.php.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class AeriqAuthManager implements AutoCloseable {
    public static final class User {
        public static final String PERMISSION_COLLECT = "mediciones.registrar";
        public static final String PERMISSION_TEAM = "equipo.gestionar";
        public static final String PERMISSION_CAMPAIGNS = "campanas.gestionar";
        public static final String PERMISSION_REPORTS = "informes.ver";
        public final long id;
        public final String name, last, email, phone, role, roleName, organization, campaign;
        public final Set<String> permissions;
        public final boolean mustChangePassword;
        private final boolean permissionsFromServer;
        // ----------------------------------------------------------------
        //
        // + data: Datos
        //     -->
        //         User() -->
        //     <--
        // 0 | JSONException
        //
        // ----------------------------------------------------------------
        User(JSONObject data) throws JSONException {
            id = data.getLong("id");
            name = data.optString("name");
            last = data.optString("last");
            email = data.getString("email");
            phone = data.optString("phone");
            role = data.optString("role", "visitante");
            roleName = data.optString("roleName", role);
            JSONArray granted = data.optJSONArray("permissions");
            Set<String> list = new HashSet<>();
            if (granted != null) for (int i = 0; i < granted.length(); i++) list.add(granted.optString(i));
            permissions = Collections.unmodifiableSet(list);
            permissionsFromServer = granted != null;
            organization = data.optString("organization");
            campaign = data.isNull("campaign") ? "" : data.optString("campaign");
            mustChangePassword = data.optBoolean("mustChangePassword");
        }

        // ----------------------------------------------------------------
        //
        // +
        //         fullName() --x
        //     <--
        // Text
        //
        // ----------------------------------------------------------------
        public String fullName() { return (name + " " + last).trim(); }

        // ----------------------------------------------------------------
        //
        // +
        //         collects() <--
        //     <--
        // B
        //
        // ----------------------------------------------------------------
        public boolean collects() { return can(PERMISSION_COLLECT); }

        // ----------------------------------------------------------------
        //
        // +
        //         manages() <--
        //     <--
        // B
        //
        // ----------------------------------------------------------------
        public boolean manages() { return can(PERMISSION_TEAM) || can(PERMISSION_CAMPAIGNS); }

        // ----------------------------------------------------------------
        //
        // + permission: Text
        //     -->
        //         can() <--
        //     <--
        // B
        //
        // ----------------------------------------------------------------
        public boolean can(String permission) { return can(permissionsFromServer, permissions, role, permission); }

        // ----------------------------------------------------------------
        //
        // + from_server: B, granted: Set[ Text ], role: Text, permission: Text
        //     -->
        //         can() --x
        //     <--
        // B
        //
        // ----------------------------------------------------------------
        static boolean can(boolean fromServer, Set<String> granted, String role, String permission) {
            if (fromServer) return granted.contains(permission);
            return false; // Incomplete identity contracts must not grant capabilities.
        }
    }

    public static final class Result {
        public final boolean success;
        public final String message;

        // ----------------------------------------------------------------
        //
        // + success: B, message: Text
        //     -->
        //         Result() -->
        //
        // ----------------------------------------------------------------
        public Result(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    private final AeriqTokenStore store;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closed;
    public volatile User user;
    public boolean busy;
    public String pendingEmail = "";

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         AeriqAuthManager() -->
    //
    // ----------------------------------------------------------------
    public AeriqAuthManager(Context context) { store = new AeriqTokenStore(context.getApplicationContext()); }

    // ----------------------------------------------------------------
    //
    // +
    //         sessionToken() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String sessionToken() { return store.read(); }
    // ----------------------------------------------------------------
    //
    // +
    //         savedUserId() <--
    //     <--
    // N
    //
    // ----------------------------------------------------------------
    public long savedUserId() { return store.ownerUserId(); }
    // ----------------------------------------------------------------
    //
    // +
    //         getLastEmail() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String getLastEmail() { return store.getLastEmail(); }
    // ----------------------------------------------------------------
    //
    // +
    //         hasSavedToken() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean hasSavedToken() { return store.read() != null; }

    // ----------------------------------------------------------------
    //
    // +
    //         restore() <--
    //     <--
    // Result
    //
    // ----------------------------------------------------------------
    public void restore(Consumer<Result> done) {
        String token = store.read();
        if (token == null) {
            done.accept(new Result(false, ""));
            return;
        }
        execute("session", null, true, done);
    }

    // ----------------------------------------------------------------
    //
    // + action: Text, fields: [ Datos ]
    //     -->
    //         submit() -->
    //     <--
    // Result
    //
    // ----------------------------------------------------------------
    public void submit(String action, Consumer<Result> done, Object... fields) {
        boolean authorized = "profile".equals(action) || "change-password".equals(action);
        for (int i = 0; i < fields.length; i += 2) {
            if ("email".equals(fields[i]) && fields[i + 1] != null) {
                pendingEmail = fields[i + 1].toString().trim().toLowerCase(Locale.ROOT);
                fields[i + 1] = pendingEmail;
            }
        }
        execute(action, JsonHttp.object(fields), authorized, done);
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores, escribe archivos
    // - action: Text, body: Datos, authorized: B
    //     -->
    //         execute() -->
    //     <--
    // Result
    //
    // ----------------------------------------------------------------
    private void execute(String action, JSONObject body, boolean authorized, Consumer<Result> done) {
        if (busy || closed) return;
        busy = true;
        worker.execute(() -> {
            User returnedUser = null;
            boolean invalidSession = false;
            Result result;
            try {
                JsonHttp.Response response = JsonHttp.request(ApiRoutes.AUTH + "?action=" + action,
                    body, authorized ? store.read() : null);
                if (response.ok()) {
                    JSONObject userJson = response.json.optJSONObject("user");
                    if (userJson != null) returnedUser = new User(userJson);
                    String token = response.json.optString("token");
                    if (!token.isEmpty()) store.write(token, returnedUser == null ? 0L : returnedUser.id);
                    else if ("session".equals(action) && returnedUser != null) store.associateOwner(returnedUser.id);
                    result = new Result(true, response.json.optString("message", "Operación completada"));
                } else {
                    invalidSession = authorized && (response.status == 401 || "session".equals(action));
                    if (invalidSession) store.clear();
                    result = new Result(false, response.message());
                }
            } catch (Exception error) {
                result = new Result(false, "No se pudo conectar con AERIQ: " + error.getMessage());
            }
            User received = returnedUser;
            boolean clearUser = invalidSession;
            Result outcome = result;
            main.post(() -> {
                if (closed) return;
                busy = false;
                if (clearUser) user = null;
                if (received != null) {
                    user = received;
                    store.saveLastEmail(received.email);
                }
                done.accept(outcome);
            });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // + password: Text
    //     -->
    //         issueBiometric() -->
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public void issueBiometric(String password, Consumer<String> done) {
        final String session = store.read(); final long owner = savedUserId();
        worker.execute(() -> {
            String result;
            try {
                JsonHttp.Response r = JsonHttp.request(ApiRoutes.AUTH + "?action=biometric-enroll", JsonHttp.object("password", password), session);
                result = r.ok() ? r.json.optString("credentialToken") : "ERROR:" + r.message();
            } catch (Exception e) { result = "ERROR:No se pudo conectar. Inténtalo de nuevo."; }
            String value = result;
            main.post(() -> { if (!closed && owner == savedUserId()) done.accept(value); });
        });
    }
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // + hash: Text
    //     -->
    //         revokeBiometric() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public void revokeBiometric(String hash, Consumer<Boolean> done) {
        final String session = store.read();
        worker.execute(() -> {
            boolean ok = false;
            try { ok = JsonHttp.request(ApiRoutes.AUTH + "?action=biometric-revoke", JsonHttp.object("credentialHash", hash), session).ok(); }
            catch (Exception ignored) { }
            boolean result = ok; main.post(() -> { if (!closed) done.accept(result); });
        });
    }
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores, escribe archivos
    // + credential: Text, owner: Z
    //     -->
    //         unlockBiometric() -->
    //     <--
    // Result | IllegalStateException
    //
    // ----------------------------------------------------------------
    public void unlockBiometric(String credential, long owner, Consumer<Result> done) {
        if (busy || closed) return;
        busy = true;
        worker.execute(() -> {
            Result result; User restored = null;
            try {
                JsonHttp.Response r = JsonHttp.request(ApiRoutes.AUTH + "?action=biometric-login", new JSONObject(), credential);
                if (!r.ok()) result = new Result(false, r.message());
                else {
                    restored = new User(r.json.getJSONObject("user"));
                    if (restored.id != owner) throw new IllegalStateException("La cuenta vinculada no coincide.");
                    store.write(r.json.getString("token"), owner);
                    result = new Result(true, "Sesión iniciada");
                }
            } catch (Exception e) { restored = null; result = new Result(false, "No se pudo validar el acceso biométrico. Usa tu correo o reinténtalo con conexión."); }
            Result outcome = result; User account = restored;
            main.post(() -> { busy = false; if (account != null) { user = account; store.saveLastEmail(account.email); } done.accept(outcome); });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // +
    //         logout() -->
    //
    // ----------------------------------------------------------------
    public void logout() {
        if (busy || closed) return;
        String token = store.read();
        store.clear();
        user = null;
        pendingEmail = "";
        if (token != null) worker.execute(() -> {
            try { JsonHttp.request(ApiRoutes.AUTH + "?action=logout", new JSONObject(), token); }
            catch (Exception ignored) { /* La sesión local ya se ha cerrado. */ }
        });
    }

    // ----------------------------------------------------------------
    //
    // +
    //         clearLocalSession() -->
    //
    // ----------------------------------------------------------------
    public void clearLocalSession() {
        store.clear();
        user = null;
        pendingEmail = store.getLastEmail();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         close() -->
    //
    // ----------------------------------------------------------------
    @Override public void close() {
        closed = true;
        worker.shutdown();
    }
}
