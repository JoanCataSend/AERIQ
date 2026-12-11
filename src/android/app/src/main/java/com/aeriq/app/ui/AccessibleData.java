package com.aeriq.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import java.util.List;

/** Native virtualized list: every observation is readable without a chart or map gesture. */
public final class AccessibleData {
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + activity: Pantalla, title: Text, rows: [ Text ]
    //     -->
    //         show() --x
    //
    // ----------------------------------------------------------------
    public static void show(Activity activity, String title, List<String> rows) {
        if (rows.isEmpty()) {
            new AlertDialog.Builder(activity).setTitle(title).setMessage("No hay valores disponibles en este periodo.")
                .setPositiveButton("Cerrar", null).show(); return;
        }
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(activity,
            android.R.layout.simple_list_item_1, rows);
        new AlertDialog.Builder(activity).setTitle(title).setAdapter(adapter, (dialog, index) ->
            new AlertDialog.Builder(activity).setTitle("Detalle de la observación").setMessage(rows.get(index))
                .setPositiveButton("Cerrar", null).show())
            .setNegativeButton("Cerrar", null).show();
    }
}
