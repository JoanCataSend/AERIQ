package com.aeriq.app.ui;
/*
 * Fichero: AssistantScreen.java
 * Autor: Codigo Norte
 * Descripción: Chat con el asistente. Se abre desde el mapa y se vuelve a él.
 * Fecha: 2026-12-09
 * Copyright (c) 2026 Codigo Norte
 */
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.aeriq.app.MainActivity;
import com.aeriq.app.data.AssistantChat;
import java.util.function.Supplier;
import static com.aeriq.app.ui.Views.*;

public final class AssistantScreen {
    private static final String[] IDEAS = {"¿Cómo está el aire en la playa de Gandia?", "¿Qué calles de Gandia debería evitar?",
        "¿Cómo ha estado el campus esta semana?", "¿En qué zonas hay mediciones?"};
    private final MainActivity activity;
    private final Views ui;
    private final AssistantChat chat;
    private final Supplier<String> token;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final Button send;

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + activity: MainActivity, ui: Views, stage: Vista, chat: AssistantChat
    //     -->
    //         AssistantScreen() -->
    //     <--
    // Text
    //
    // Monta la conversación, con el campo de texto siempre abajo.
    //
    // ----------------------------------------------------------------
    public AssistantScreen(MainActivity activity, Views ui, FrameLayout stage, AssistantChat chat, Supplier<String> token) {
        this.activity = activity;
        this.ui = ui;
        this.chat = chat;
        this.token = token;
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(10));
        int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels, ui.dp(760));
        stage.addView(page, new FrameLayout.LayoutParams(width, -1, Gravity.CENTER_HORIZONTAL));

        list = ui.column();
        list.setPadding(0, ui.dp(12), 0, ui.dp(12));
        scroll = new ScrollView(activity);
        scroll.addView(list);
        // Al abrir el teclado se sigue viendo el último mensaje.
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> { if (b - t < ob - ot) toEnd(); });
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout form = ui.row();
        form.setGravity(Gravity.BOTTOM);
        EditText input = new EditText(activity);
        input.setTag("question");
        input.setHint("Escribe tu pregunta");
        input.setTypeface(ui.font(false));
        input.setTextSize(16);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setBackground(ui.shape(WHITE, 24, LINE));
        input.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        input.setMinHeight(ui.dp(50));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        // Una pregunta larga ocupa varias líneas, pero Intro envía.
        input.setHorizontallyScrolling(false);
        input.setMaxLines(4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(AssistantChat.MAX_LENGTH)});
        Runnable submit = () -> { if (chat.ask(input.getText().toString(), token.get())) input.setText(""); };
        input.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) submit.run();
            return action == EditorInfo.IME_ACTION_SEND;
        });
        form.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        send = ui.action("Enviar", GREEN, WHITE, 25, submit);
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(-2, -2);
        sendParams.leftMargin = ui.dp(8);
        form.addView(send, sendParams);
        page.addView(form, new LinearLayout.LayoutParams(-1, -2));
        TextView note = ui.text("Solo ozono, en los puntos medidos. Es orientativo y no sustituye a las estaciones oficiales.", 12, false, MUTED);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, ui.dp(8), 0, 0);
        page.addView(note, new LinearLayout.LayoutParams(-1, -2));

        activity.bindDraft("ASSISTANT", page);
        chat.listen(this::show);
        show();
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         show() -->
    //
    // Pinta la conversación, la espera y el error con «Reintentar».
    //
    // ----------------------------------------------------------------
    private void show() {
        list.removeAllViews();
        send.setEnabled(!chat.busy);
        if (chat.messages.isEmpty()) { intro(); return; }
        TextView last = null;
        for (AssistantChat.Message message : chat.messages) last = bubble(message.text, message.mine, message.mine ? DARK : WHITE, message.mine ? WHITE : INK);
        if (chat.busy) last = bubble("Consultando… La primera respuesta puede tardar un poco.", false, WHITE, MUTED);
        if (chat.error != null) {
            last = bubble(chat.error, false, 0xfffdeceb, INK);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            list.addView(ui.action("Reintentar", SOFT, GREEN, 25, () -> chat.retry(token.get())), params);
        }
        if (last != null) last.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        toEnd();
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         intro() -->
    //
    // Saludo con preguntas de ejemplo, mientras no hay mensajes.
    //
    // ----------------------------------------------------------------
    private void intro() {
        TextView title = ui.text("¿Qué aire quieres consultar?", 26, true, INK);
        ui.heading(title);
        title.setPadding(0, ui.dp(20), 0, ui.dp(6));
        list.addView(title);
        TextView help = ui.text("Pregúntame por una zona, una calle o unos días.", 16, false, MUTED);
        help.setPadding(0, 0, 0, ui.dp(20));
        list.addView(help);
        for (String idea : IDEAS) {
            TextView option = ui.text(idea, 15, false, INK);
            option.setBackground(ui.shape(WHITE, 20, LINE));
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setMinHeight(ui.dp(52));
            option.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
            option.setOnClickListener(view -> chat.ask(idea, token.get()));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = ui.dp(8);
            list.addView(option, params);
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - value: Text, mine: B, background: Z, color: Z
    //     -->
    //         bubble() -->
    //     <--
    // Vista
    //
    // Añade un mensaje: los de la persona a la derecha y los del asistente a la izquierda.
    //
    // ----------------------------------------------------------------
    private TextView bubble(String value, boolean mine, int background, int color) {
        TextView text = ui.text(value, 16, false, color);
        text.setBackground(ui.shape(background, 22, 0));
        text.setPadding(ui.dp(16), ui.dp(11), ui.dp(16), ui.dp(11));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.gravity = mine ? Gravity.END : Gravity.START;
        params.setMargins(mine ? ui.dp(40) : 0, 0, mine ? 0 : ui.dp(40), ui.dp(10));
        list.addView(text, params);
        return text;
    }

    // ----------------------------------------------------------------
    //
    // -
    //         toEnd() <--
    //
    // Baja hasta el último mensaje.
    //
    // ----------------------------------------------------------------
    private void toEnd() {
        if (!chat.messages.isEmpty()) scroll.post(() -> scroll.scrollTo(0, list.getHeight()));
    }
}
