package com.aeriq.app;

import android.graphics.Bitmap;
import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.aeriq.app.data.AeriqAuthManager;
import org.json.JSONObject;
import org.junit.Test;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Local visual review fixture; does not create accounts or send readings. */
public class AuditVisualTest {
    // ----------------------------------------------------------------
    //
    // +
    //         clearFixtureAccount() --x
    //     <--
    // After public void
    //
    // ----------------------------------------------------------------
    @org.junit.After public void clearFixtureAccount() {
        CaptureRuntime.get(InstrumentationRegistry.getInstrumentation().getTargetContext()).auth.user = null;
    }
    // ----------------------------------------------------------------
    //
    // # effects: escribe archivos
    // - name: Text
    //     -->
    //         shot() --x
    //     <--
    // 0 | Exception
    //
    // ----------------------------------------------------------------
    private static void shot(String name) throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Bitmap bitmap = instrumentation.getUiAutomation().takeScreenshot();
        try (FileOutputStream stream = new FileOutputStream(new File(instrumentation.getTargetContext()
            .getExternalFilesDir(null), "review-" + name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        bitmap.recycle();
    }
    // ----------------------------------------------------------------
    //
    // - instance: Datos, name: Text, value: Datos
    //     -->
    //         set() --x
    //     <--
    // 0 | Exception
    //
    // ----------------------------------------------------------------
    private static void set(Object instance, String name, Object value) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(instance, value);
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas, escribe archivos
    // +
    //         captureScreens() -->
    //     <--
    // 0 | Exception | RuntimeException
    //
    // ----------------------------------------------------------------
    @Test public void captureScreens() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("aeriq_ajustes", Context.MODE_PRIVATE).edit()
            .putBoolean("tour_foco_visto", true).commit();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(2500);
            for (MainActivity.Screen screen : new MainActivity.Screen[]{
                MainActivity.Screen.LOGIN, MainActivity.Screen.FORGOT, MainActivity.Screen.LEARN,
                MainActivity.Screen.SENSOR, MainActivity.Screen.LINK, MainActivity.Screen.HISTORY,
                MainActivity.Screen.CONFIG, MainActivity.Screen.COMPARE, MainActivity.Screen.ACCOUNT,
                MainActivity.Screen.NOTICES, MainActivity.Screen.NOTICE, MainActivity.Screen.PANEL, MainActivity.Screen.ASSIGN, MainActivity.Screen.SERVICES,
                MainActivity.Screen.RESET, MainActivity.Screen.EDIT_PROFILE, MainActivity.Screen.CHANGE_PASSWORD,
                MainActivity.Screen.NOTICE_NEW, MainActivity.Screen.PRIVACY, MainActivity.Screen.MAP}) {
                scenario.onActivity(activity -> {
                    try {
                        Field f = MainActivity.class.getDeclaredField("auth");
                        f.setAccessible(true);
                        AeriqAuthManager auth = (AeriqAuthManager) f.get(activity);
                        var constructor = AeriqAuthManager.User.class.getDeclaredConstructor(JSONObject.class);
                        constructor.setAccessible(true);
                        auth.user = screen.ordinal() <= MainActivity.Screen.RESET.ordinal() ? null : constructor.newInstance(
                            new JSONObject("{\"id\":999999,\"name\":\"Marina\",\"last\":\"García\",\"email\":\"visual@example.invalid\",\"role\":\"operador\",\"roleName\":\"Operador\",\"organization\":\"AERIQ\",\"permissions\":[\"mediciones.registrar\",\"equipo.gestionar\",\"campanas.gestionar\"]}"));
                        var inboxConstructor = com.aeriq.app.data.Notices.Inbox.class.getDeclaredConstructor(JSONObject.class);
                        inboxConstructor.setAccessible(true);
                        set(activity, "noticeInbox", inboxConstructor.newInstance(new JSONObject("{\"notices\":[],\"contacts\":[{\"id\":999998,\"nombre\":\"Equipo de prueba\",\"rol\":\"Administrador\"}]}")));
                        var conversationConstructor = com.aeriq.app.data.Notices.Conversation.class.getDeclaredConstructor(JSONObject.class);
                        conversationConstructor.setAccessible(true);
                        set(activity, "noticeId", 999997L);
                        set(activity, "noticeConversation", conversationConstructor.newInstance(new JSONObject("{\"notice\":{\"id\":999997,\"asunto\":\"Revisión de la ruta\",\"estado\":\"abierto\",\"estado_nombre\":\"Abierto\",\"con_nombre\":\"Equipo de prueba\",\"con_rol\":\"Administrador\"},\"messages\":[{\"autor\":\"Equipo de prueba\",\"texto\":\"Confirma el estado del sensor antes de salir.\",\"mio\":false}]}")));
                        set(activity, "restoring", false);
                        set(activity, "current", screen);
                        activity.renderCurrent();
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                Thread.sleep(700);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                File out = new File(context.getExternalFilesDir(null), "review-" + screen.name() + ".png");
                try (FileOutputStream stream = new FileOutputStream(out)) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream); }
                bitmap.recycle();
                if (screen == MainActivity.Screen.ACCOUNT) {
                    scenario.onActivity(activity -> ((android.widget.ScrollView) activity.findViewById(R.id.scroll))
                        .fullScroll(android.view.View.FOCUS_DOWN));
                    Thread.sleep(500);
                    androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText("Cerrar sesión"))
                        .check((view, error) -> {
                            if (error != null) throw error;
                            android.graphics.Rect target = new android.graphics.Rect(), bar = new android.graphics.Rect();
                            view.getGlobalVisibleRect(target);
                            view.getRootView().findViewById(R.id.navigation).getGlobalVisibleRect(bar);
                            org.junit.Assert.assertTrue("El último control debe quedar libre de la barra", target.bottom < bar.top);
                        });
                }
                if (screen == MainActivity.Screen.NOTICE_NEW) {
                    androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withHint("Escribe el mensaje…"))
                        .perform(androidx.test.espresso.action.ViewActions.scrollTo(), androidx.test.espresso.action.ViewActions.click());
                    Thread.sleep(800);
                    Bitmap keyboard = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                    try (FileOutputStream stream = new FileOutputStream(new File(context.getExternalFilesDir(null), "review-KEYBOARD.png"))) {
                        keyboard.compress(Bitmap.CompressFormat.PNG, 100, stream);
                    }
                    keyboard.recycle();
                    androidx.test.espresso.Espresso.closeSoftKeyboard();
                }
            }
        }
    }
}
