package com.aeriq.app.ui;

import android.widget.LinearLayout;
import com.aeriq.app.MainActivity;
import static com.aeriq.app.ui.Views.*;

/** Factual data-flow information, available before authentication. */
public final class PrivacyScreen {
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // + activity: MainActivity, ui: Views, body: Vista
    //     -->
    //         show() --x
    //
    // ----------------------------------------------------------------
    public static void show(MainActivity activity, Views ui, LinearLayout body) {
        section(ui, body, "Tus datos y tu control",
            "Puedes consultar el mapa público sin cuenta y sin dar acceso a Bluetooth ni ubicación.");
        section(ui, body, "Al medir con tu organización",
            "La app recibe ozono, temperatura del módulo, diagnóstico e identificador del sensor. Si autorizas ubicación, "
            + "adjunta posición, precisión y hora a las lecturas. El administrador de tu campaña decide su publicación en el mapa público. "
            + "La temperatura del módulo no es una medición calibrada de temperatura ambiental.");
        section(ui, body, "Qué queda en este móvil",
            "Las lecturas pendientes se guardan protegidas en el almacenamiento privado, separadas por cuenta, hasta que el servidor "
            + "las confirma o decides eliminarlas. Las confirmadas salen de la cola local. Los borradores no secretos pueden recuperarse "
            + "al recrear la pantalla; cerrar sesión limpia esos borradores. Las contraseñas y códigos no se guardan en el estado de pantalla.");
        section(ui, body, "Mapa y búsqueda de direcciones",
            "El mapa solicita teselas a OpenStreetMap. Las búsquedas pueden enviarse a Photon (Komoot) o al geocodificador del dispositivo. "
            + "No escribas información privada en el buscador. Al usar Tu ubicación, el proveedor puede recibir coordenadas para identificar el lugar.");
        section(ui, body, "Detener y retirar permisos",
            "Puedes parar la captura desde Mi sensor o desde la notificación de Android. Puedes retirar ubicación y Bluetooth en Ajustes. "
            + "Retirar un permiso impide nuevas capturas que lo necesiten; no elimina datos ya enviados. Android o el fabricante pueden interrumpir "
            + "una captura y forzar el cierre detiene la app.");
        section(ui, body, "Datos enviados y ejercicio de derechos",
            "Contacta con la organización que te ha dado la cuenta para conocer el responsable del tratamiento, la base jurídica, "
            + "los destinatarios y el plazo de conservación de tu campaña, y para solicitar acceso, rectificación o supresión. "
            + "Esta pantalla describe el funcionamiento técnico; la política aplicable debe proporcionarla el responsable de tu campaña.");
        ui.outline(body, "Contactar con AERIQ", activity::contactSupport);
        if (activity.signedIn()) {
            ui.outline(body, "Revisar lecturas pendientes", activity::showPendingReadings);
            ui.outline(body, "Eliminar lecturas pendientes de este móvil", activity::confirmClearPending);
        }
        ui.note(body, "Los archivos que exportas se guardan en el destino que eliges. Su protección y eliminación se gestionan desde ese destino.");
    }
    // ----------------------------------------------------------------
    //
    // - ui: Views, parent: Vista, title: Text, text: Text
    //     -->
    //         section() --x
    //
    // ----------------------------------------------------------------
    private static void section(Views ui, LinearLayout parent, String title, String text) {
        LinearLayout card = ui.card(parent);
        android.widget.TextView heading = ui.text(title, 19, true, INK); ui.heading(heading); ui.add(card, heading);
        ui.label(card, text, 15, false, MUTED);
    }
}
