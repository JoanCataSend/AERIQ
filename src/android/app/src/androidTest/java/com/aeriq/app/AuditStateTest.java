package com.aeriq.app;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.aeriq.app.ui.*;
import org.junit.Test;
import static org.junit.Assert.*;
/** Regression checks use local Views and never mutate server accounts or sensor data. */
public class AuditStateTest {
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         draftsAreIsolatedAndSecretsNeverEnterSavedState() -->
    //
    // ----------------------------------------------------------------
    @Test public void draftsAreIsolatedAndSecretsNeverEnterSavedState() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            Views ui = new Views(context); ScreenState state = new ScreenState();
            LinearLayout form = ui.column();
            EditText email = ui.field(form, "Correo", "", InputType.TYPE_CLASS_TEXT);
            EditText password = ui.field(form, "Clave", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            state.bind("7:LOGIN", form); email.setText("draft@example.invalid"); password.setText("secret");
            LinearLayout rebuilt = ui.column(); EditText restored = ui.field(rebuilt, "Correo", "", InputType.TYPE_CLASS_TEXT);
            state.bind("7:LOGIN", rebuilt); assertEquals("draft@example.invalid", restored.getText().toString());
            LinearLayout another = ui.column(); EditText other = ui.field(another, "Correo", "", InputType.TYPE_CLASS_TEXT);
            state.bind("8:LOGIN", another); assertEquals("", other.getText().toString());
            Bundle saved = new Bundle(); state.save(saved); Bundle drafts = saved.getBundle("drafts");
            assertFalse(drafts.containsKey("7:LOGIN/field:Clave"));
            assertEquals("draft@example.invalid", drafts.getString("7:LOGIN/field:Correo"));
            String first = state.requestId("7:NOTICE", "content");
            assertEquals(first, state.requestId("7:NOTICE", "content"));
            assertNotEquals(first, state.requestId("7:NOTICE", "changed"));
            state.clear("7:LOGIN"); assertFalse(state.dirty("7:LOGIN"));
        });
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         loginDraftSurvivesActivityRecreation() -->
    //     <--
    // 0 | Exception
    //
    // ----------------------------------------------------------------
    @Test public void loginDraftSurvivesActivityRecreation() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(2500);
            scenario.onActivity(activity -> {
                activity.go(MainActivity.Screen.LOGIN);
                ScreenState.visit(activity.findViewById(R.id.content), v -> {
                    if ("field:Correo electrónico".equals(v.getTag())) ((EditText)v).setText("retained@example.invalid");
                });
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                final boolean[] found = {false};
                ScreenState.visit(activity.findViewById(R.id.content), v -> {
                    if ("field:Correo electrónico".equals(v.getTag())) { found[0] = true; assertEquals("retained@example.invalid", ((EditText)v).getText().toString()); }
                });
                assertTrue(found[0]);
            });
        }
    }
}
