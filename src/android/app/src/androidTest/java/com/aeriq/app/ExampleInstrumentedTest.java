package com.aeriq.app;
/*
 * Fichero: ExampleInstrumentedTest.java
 * Autor: Codigo Norte
 * Descripción: Prueba instrumentada mínima: comprueba el paquete de la app en un dispositivo.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;

@RunWith(AndroidJUnit4.class)
public final class ExampleInstrumentedTest {
    // ----------------------------------------------------------------
    //
    // +
    //         applicationId() <--
    //
    // ----------------------------------------------------------------
    @Test public void applicationId() {
        assertEquals("com.aeriq.app", InstrumentationRegistry.getInstrumentation()
            .getTargetContext().getPackageName());
    }

    // ----------------------------------------------------------------
    //
    // +
    //         opensPublicMapAndKeepsAccountBehindLogin() <--
    //     <--
    // 0 | RuntimeException
    //
    // ----------------------------------------------------------------
    @Test public void opensPublicMapAndKeepsAccountBehindLogin() {

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            try { Thread.sleep(2500); } catch (InterruptedException e) { throw new RuntimeException(e); }
            onView(withText("Iniciar sesión")).check(matches(isDisplayed()));
            onView(withText("Crear cuenta")).check(doesNotExist());
            onView(withContentDescription("Mostrar u ocultar contraseña")).perform(click());
            onView(withContentDescription("Ocultar contraseña")).perform(click());
            onView(withContentDescription("Mostrar contraseña")).perform(click());
            onView(withText("Ver mapa")).perform(scrollTo(), click());
            onView(withText("Mapa de ozono")).check(matches(isDisplayed()));
            onView(isAssignableFrom(org.osmdroid.views.MapView.class)).check((view, error) -> {
                if (error != null) throw error;
                android.graphics.Rect map = new android.graphics.Rect(), bar = new android.graphics.Rect();
                view.getGlobalVisibleRect(map);
                view.getRootView().findViewById(R.id.navigation).getGlobalVisibleRect(bar);
                assertTrue("El mapa debe continuar detrás de la barra flotante", map.contains(bar));
            });
            onView(withText("Aprende")).perform(click());
            scenario.onActivity(activity -> {
                android.widget.LinearLayout content = activity.findViewById(R.id.content);
                android.view.View last = content.getChildAt(content.getChildCount() - 1);
                last.requestRectangleOnScreen(new android.graphics.Rect(0, 0, last.getWidth(), last.getHeight()), true);
                android.graphics.Rect text = new android.graphics.Rect(), bar = new android.graphics.Rect();
                last.getGlobalVisibleRect(text);
                activity.findViewById(R.id.navigation).getGlobalVisibleRect(bar);
                assertTrue("El final del contenido debe poder leerse por encima de la barra", text.bottom < bar.top);
            });
            onView(withText("Cuenta")).perform(click());
            onView(withText("Iniciar sesión")).check(matches(isDisplayed()));
        }
    }
}
