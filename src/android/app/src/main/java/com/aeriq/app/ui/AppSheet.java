package com.aeriq.app.ui;
/*
 * Fichero: AppSheet.java
 * Autor: Codigo Norte
 * Descripción: Archivo fuente de src/android/app/src/main/java/com/aeriq/app/ui.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

import static com.aeriq.app.ui.Views.*;

/**
 * Hoja inferior con el aspecto de la app (esquinas de 28 dp, asa, tarjetas y botones en cápsula) en lugar del
 * cuadro de diálogo de Android. Se cierra arrastrándola hacia abajo, tocando fuera o con el botón atrás.
 */
final class AppSheet {
    final LinearLayout content;
    private final Dialog dialog;
    private final Views ui;
    private final LinearLayout sheet, actions;
    private float downY;
    private final android.os.Handler liveHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable liveUpdate;
    private final Runnable liveTick = new Runnable() { public void run() {
        if (!dialog.isShowing()) return;
        if (liveUpdate != null) liveUpdate.run(); liveHandler.postDelayed(this, 1000);
    }};
    void live(Runnable update) { liveUpdate = update; }

  /**
   * Diseño lógico: activity: Text, ui: Text, title: Text, subtitle: Text --> AppSheet() --> Text
   * Descripción: Procesa app sheet y devuelve el resultado correspondiente.
   */
    AppSheet(Activity activity, Views ui, String title, String subtitle) {
        this.ui = ui;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        sheet = ui.column();
        GradientDrawable background = new GradientDrawable();
        background.setColor(WHITE);
        float corner = ui.dp(36);
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        sheet.setBackground(background);
        sheet.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(20));

        // Asa y cabecera: se arrastran para cerrar.
        LinearLayout head = ui.column();
        View handle = new View(activity);
        handle.setBackground(ui.shape(0xffd5dcd9, 3, 0));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = ui.dp(16);
        head.addView(handle, handleParams);
        TextView heading = ui.text(title, 24, true, INK);
        ui.heading(heading);
        head.addView(heading);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = ui.text(subtitle, 14, false, MUTED);
            sub.setPadding(0, ui.dp(4), 0, 0);
            head.addView(sub);
        }
        head.setPadding(0, 0, 0, ui.dp(16));
        head.setOnTouchListener(this::drag);
        Button dismiss = ui.action("Cerrar", WHITE, INK, dialog::dismiss);
        dismiss.setContentDescription("Cerrar " + title);
        head.addView(dismiss, new LinearLayout.LayoutParams(-1, -2));
        sheet.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = ui.column();
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        actions = ui.column();
        actions.setPadding(0, ui.dp(16), 0, 0);
        actions.setVisibility(View.GONE);
        sheet.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        // La hoja ocupa como mucho el 85 % de la pantalla; si el contenido es más largo, se desplaza.
        FrameLayout holder = new FrameLayout(activity) {
            /**
             * Diseño lógico: (int widthSpec, int heightSpec) --> onMeasure()
             * Descripción: Describe la operación realizada y su resultado.
             */
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.85f);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        holder.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        dialog.setContentView(holder);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.BOTTOM);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.35f);
            window.setWindowAnimations(Motion.duration(activity, 1) == 0 ? 0 : android.R.style.Animation_InputMethod);
        }
    }

    /**
     * Diseño lógico: label: Text --> section()
     * Descripción: Procesa section y devuelve el resultado correspondiente..
     */
    void section(String label) {
        TextView text = ui.text(label, 13, true, MUTED);
        text.setPadding(ui.dp(4), content.getChildCount() == 0 ? 0 : ui.dp(18), 0, ui.dp(8));
        content.addView(text);
    }

    /**
     * Diseño lógico: group() --> Text
     * Descripción: Procesa group y devuelve el resultado correspondiente.
     */
    LinearLayout group() {
        LinearLayout group = ui.column();
        group.setBackground(ui.shape(BACKGROUND, 26, 0));
        group.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        content.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    /**
     * Fila con texto y un interruptor de la app; tocar la fila entera también lo cambia. Admite un interruptor ya
     * creado, para que conserve su estado y sus avisos entre una apertura y otra.
     */
    /**
     * Diseño lógico: group: Text, label: Text, hint: Text, toggle: Text --> toggle() --> Text
     * Descripción: Procesa toggle y devuelve el resultado correspondiente.
     */
    Switch toggle(LinearLayout group, String label, String hint, Switch toggle) {
        if (toggle.getParent() != null) ((ViewGroup) toggle.getParent()).removeView(toggle);
        divider(group);
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(56));
        row.setPadding(0, ui.dp(8), 0, ui.dp(8));
        LinearLayout texts = ui.column();
        texts.addView(ui.text(label, 15, true, INK));
        if (hint != null) texts.addView(ui.text(hint, 12, false, MUTED));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        toggle.setContentDescription(label);
        row.addView(toggle);
        row.setOnClickListener(view -> toggle.toggle());
        group.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return toggle;
    }

    /**
     * Diseño lógico: group: Text, icon: Z, label: Text, value: Text, tint: Z --> info() --> Text
     * Descripción: Procesa info y devuelve el resultado correspondiente.
     */
    TextView info(LinearLayout group, int icon, String label, String value, int tint) {
        divider(group);
        LinearLayout row = ui.row();
        row.setGravity(Gravity.TOP);
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        ImageView picture = ui.image(icon, 36, 36);
        picture.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        picture.setColorFilter(tint);
        picture.setBackground(ui.shape(WHITE, 18, 0));
        row.addView(picture, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(12), 0, 0, 0);
        texts.addView(ui.text(label, 12, true, MUTED));
        TextView text = ui.text(value, 15, false, INK);
        text.setPadding(0, ui.dp(2), 0, 0);
        text.setLineSpacing(ui.dp(2), 1);
        texts.addView(text);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        group.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return text;
    }

    /**
     * Diseño lógico: group: Text --> divider()
     * Descripción: Procesa divider y devuelve el resultado correspondiente..
     */
    private void divider(LinearLayout group) {
        if (group.getChildCount() == 0) return;
        View line = new View(group.getContext());
        line.setBackgroundColor(0xffe1e8e5);
        group.addView(line, new LinearLayout.LayoutParams(-1, 1));
    }

    /**
     * Diseño lógico: label: Text, click: Text --> primary()
     * Descripción: Procesa primary y devuelve el resultado correspondiente..
     */
    void primary(String label, Runnable click) { action(label, GREEN, WHITE, click); }

    /**
     * Diseño lógico: label: Text, click: Text --> secondary()
     * Descripción: Procesa secondary y devuelve el resultado correspondiente..
     */
    void secondary(String label, Runnable click) { action(label, WHITE, INK, click); }

    /**
     * Diseño lógico: label: Text, background: Z, foreground: Z, click: Text --> action()
     * Descripción: Procesa action y devuelve el resultado correspondiente..
     */
    private void action(String label, int background, int foreground, Runnable click) {
        if (actions.getChildCount() > 0) actions.addView(new View(actions.getContext()), new LinearLayout.LayoutParams(1, ui.dp(8)));
        TextView button = ui.text(label, 15, true, foreground);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(ui.dp(54));
        button.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e6b5e),
            ui.shape(background, 26, background == WHITE ? 0xffd5dcd9 : 0), null));
        button.setFocusable(true);
        button.setOnClickListener(view -> {
            if (!label.startsWith("Reintentar")) dialog.dismiss();
            if (click != null) click.run();
        });
        actions.addView(button, new LinearLayout.LayoutParams(-1, -2));
        actions.setVisibility(View.VISIBLE);
    }

    /**
     * Diseño lógico: show()
     * Descripción: Procesa show y devuelve el resultado correspondiente..
     */
    void show() { dialog.setOnDismissListener(ignored -> liveHandler.removeCallbacks(liveTick)); dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -2);
        liveTick.run(); }

    /**
     * Diseño lógico: view: Text, event: Text --> drag() --> B
     * Descripción: Procesa drag y devuelve el resultado correspondiente.
     */
    private boolean drag(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = event.getRawY();
                sheet.animate().cancel();
                return true;
            case MotionEvent.ACTION_MOVE:
                sheet.setTranslationY(Math.max(0, event.getRawY() - downY));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float moved = sheet.getTranslationY();
                long time = Math.max(1, event.getEventTime() - event.getDownTime());
                if (moved > sheet.getHeight() / 3f || (moved > ui.dp(24) && moved / time > 0.6f)) {
                    sheet.animate().translationY(sheet.getHeight()).setDuration(Motion.duration(view.getContext(), 160)).withEndAction(dialog::dismiss).start();
                } else {
                    sheet.animate().translationY(0).setDuration(Motion.duration(view.getContext(), 200))
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                }
                return true;
            }
            default:
                return false;
        }
    }
}
