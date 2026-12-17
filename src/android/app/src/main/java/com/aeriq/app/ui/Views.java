/*
 * Fichero: Views.java
 * Autor: Codigo Norte
 * Descripción: Utilidades para construir vistas (textos, botones, tarjetas, medidas en dp).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
package com.aeriq.app.ui;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

public final class Views {
    public static final int BACKGROUND = 0xfff5f8f6, WHITE = 0xffffffff, BLACK = 0xff000000, INK = 0xff172b25;
    public static final int GREEN = 0xff0e6b5e, DARK = 0xff1c2522, MUTED = 0xff5e6b66;
    public static final int SOFT = 0xffe7f2ec, LINE = 0xffe5ece7, RED = 0xffc8433d;
    public static final int BANNER_BG = 0xffe8f3ef;
    private final Context context;
    private final Typeface regular, medium, bold;

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         Views() -->
    //
    // ----------------------------------------------------------------
    public Views(Context context) {
        this.context = context;
        regular = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_regular);
        medium = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_medium);
        bold = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_bold);
    }

    // ----------------------------------------------------------------
    //
    // + strong: B
    //     -->
    //         font() <--
    //     <--
    // Typeface
    //
    // ----------------------------------------------------------------
    public Typeface font(boolean strong) { return strong ? bold : regular; }

    // ----------------------------------------------------------------
    //
    // + view: Vista
    //     -->
    //         heading() <--
    //
    // ----------------------------------------------------------------
    public void heading(TextView view) {
        view.setTypeface(bold);
        androidx.core.view.ViewCompat.setAccessibilityHeading(view, true);
        view.setLetterSpacing(0);
        view.setLineSpacing(0, 1f);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + view: Vista, radius: Z
    //     -->
    //         surface() -->
    //
    // ----------------------------------------------------------------
    public void surface(View view, int radius) {
        view.setBackground(shape(WHITE, radius, LINE));
        view.setElevation(dp(1));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            view.setOutlineAmbientShadowColor(0xff174a38);
            view.setOutlineSpotShadowColor(0xff174a38);
        }
    }
    // ----------------------------------------------------------------
    //
    // + value: R
    //     -->
    //         dp() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    public int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    // ----------------------------------------------------------------
    //
    // + color: Z, radius: Z, border: Z
    //     -->
    //         shape() <--
    //     <--
    // GradientDrawable
    //
    // ----------------------------------------------------------------
    public GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        if (border != 0) background.setStroke(dp(1), border);
        return background;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         column() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         row() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, view: Vista
    //     -->
    //         add() -->
    //
    // ----------------------------------------------------------------
    public void add(LinearLayout parent, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(16);
        parent.addView(view, params);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, view: Vista
    //     -->
    //         weighted() --x
    //
    // ----------------------------------------------------------------
    public void weighted(LinearLayout parent, View view) {
        parent.addView(view, new LinearLayout.LayoutParams(0, -2, 1));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + value: Text, size: N, bold: B, color: Z
    //     -->
    //         text() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public TextView text(String value, int size, boolean bold, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(bold ? this.bold : regular);
        text.setLetterSpacing(0);
        return text;
    }

    // ----------------------------------------------------------------
    //
    // + parent: Vista, value: Text, size: N, bold: B, color: Z
    //     -->
    //         label() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public TextView label(LinearLayout parent, String value, int size, boolean bold, int color) {
        TextView text = text(value, size, bold, color);
        add(parent, text);
        return text;
    }

    // ----------------------------------------------------------------
    //
    // + parent: Vista, value: Text
    //     -->
    //         note() <--
    //
    // ----------------------------------------------------------------
    public void note(LinearLayout parent, String value) { label(parent, value, 13, false, MUTED); }

    // ----------------------------------------------------------------
    //
    // + parent: Vista
    //     -->
    //         card() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        surface(card, 30);
        card.setPadding(dp(20), dp(20), dp(20), dp(16));
        add(parent, card);
        return card;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, bg: Z
    //     -->
    //         banner() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout banner(LinearLayout parent, int bg) {
        LinearLayout card = column();
        card.setBackground(shape(bg, 26, 0));
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        add(parent, card);
        return card;
    }

    // ----------------------------------------------------------------
    //
    // + label: Text, background: Z, foreground: Z
    //     -->
    //         action() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public Button action(String label, int background, int foreground, Runnable click) {
        return action(label, background, foreground, 28, click);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + label: Text, background: Z, foreground: Z, radius: Z
    //     -->
    //         action() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public Button action(String label, int background, int foreground, int radius, Runnable click) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(foreground);
        button.setTypeface(medium);
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
            new int[]{MUTED, foreground}));
        button.setMinimumHeight(dp(54));
        button.setPadding(dp(18), dp(12), dp(18), dp(12));
        button.setStateListAnimator(null);
        button.setElevation(0);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(LINE, radius, 0));
        states.addState(new int[]{}, shape(background, radius, background == WHITE ? LINE : 0));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e6b5e), states, null));
        button.setOnClickListener(view -> click.run());
        return button;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + button: Vista, background: Z
    //     -->
    //         pill() -->
    //
    // ----------------------------------------------------------------
    public void pill(Button button, int background) {
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e6b5e),
            shape(background, 26, 0), null));
    }

    // ----------------------------------------------------------------
    //
    // + parent: Vista, label: Text
    //     -->
    //         button() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public Button button(LinearLayout parent, String label, Runnable click) {
        Button button = action(label, GREEN, WHITE, click);
        add(parent, button);
        return button;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, label: Text, icon_res: Z, background: Z, foreground: Z
    //     -->
    //         buttonWithIcon() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public Button buttonWithIcon(LinearLayout parent, String label, int iconRes, int background, int foreground, Runnable click) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(foreground);
        button.setTypeface(medium);
        button.setMinimumHeight(dp(54));
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e6b5e),
            shape(background, 28, background == WHITE ? LINE : 0), null));
        if (iconRes != 0) {
            android.graphics.drawable.Drawable icon = context.getDrawable(iconRes);
            if (icon != null) {
                icon = icon.mutate();
                icon.setBounds(0, 0, dp(22), dp(22));
                if (foreground == WHITE) {
                    icon.setTint(WHITE);
                }
                button.setCompoundDrawables(icon, null, null, null);
                button.setCompoundDrawablePadding(dp(10));
            }
        }
        button.setOnClickListener(view -> click.run());
        add(parent, button);
        return button;
    }

    // ----------------------------------------------------------------
    //
    // + label: Text, icon_res: Z
    //     -->
    //         socialButton() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout socialButton(String label, int iconRes, Runnable click) {
        return socialButton(label, iconRes, WHITE, INK, 28, click);
    }

    // ----------------------------------------------------------------
    //
    // + label: Text, icon_res: Z, background: Z, foreground: Z
    //     -->
    //         socialButton() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout socialButton(String label, int iconRes, int background, int foreground, Runnable click) {
        return socialButton(label, iconRes, background, foreground, 28, click);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + label: Text, icon_res: Z, background: Z, foreground: Z, radius: Z
    //     -->
    //         socialButton() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public LinearLayout socialButton(String label, int iconRes, int background, int foreground, int radius, Runnable click) {
        LinearLayout button = row();
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(48));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x15000000),
            shape(background, radius, background == WHITE ? LINE : 0), null));
        button.setClickable(true);
        button.setFocusable(true);
        if (iconRes != 0) {
            ImageView icon = new ImageView(context);
            icon.setImageResource(iconRes);
            if (foreground == WHITE) icon.setColorFilter(WHITE);
            LinearLayout.LayoutParams icParams = new LinearLayout.LayoutParams(dp(20), dp(20));
            icParams.rightMargin = dp(8);
            button.addView(icon, icParams);
        }
        TextView text = text(label, 14, true, foreground);
        button.addView(text);
        button.setOnClickListener(view -> click.run());
        return button;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, text: Text
    //     -->
    //         dividerWithText() -->
    //
    // ----------------------------------------------------------------
    public void dividerWithText(LinearLayout parent, String text) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(2);
        params.bottomMargin = dp(14);
        row.setLayoutParams(params);

        View leftLine = new View(context);
        leftLine.setBackgroundColor(LINE);
        row.addView(leftLine, new LinearLayout.LayoutParams(0, dp(1), 1));

        TextView label = text(text, 12, false, MUTED);
        label.setPadding(dp(12), 0, dp(12), 0);
        label.setGravity(Gravity.CENTER);
        row.addView(label);

        View rightLine = new View(context);
        rightLine.setBackgroundColor(LINE);
        row.addView(rightLine, new LinearLayout.LayoutParams(0, dp(1), 1));

        parent.addView(row);
    }

    // ----------------------------------------------------------------
    //
    // + parent: Vista, label: Text
    //     -->
    //         outline() <--
    //
    // ----------------------------------------------------------------
    public void outline(LinearLayout parent, String label, Runnable click) {
        add(parent, action(label, WHITE, INK, click));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, label: Text
    //     -->
    //         link() -->
    //
    // ----------------------------------------------------------------
    public void link(LinearLayout parent, String label, Runnable click) {
        TextView link = text(label, 13, true, GREEN);
        link.setPadding(0, dp(8), 0, dp(8));
        link.setMinHeight(dp(48));
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setFocusable(true);
        link.setOnClickListener(view -> click.run());
        add(parent, link);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, label: Text, value: Text, type: Z
    //     -->
    //         field() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public EditText field(LinearLayout parent, String label, String value, int type) {
        TextView caption = text(label, 14, true, INK);
        caption.setPadding(0, 0, 0, dp(10));
        parent.addView(caption);
        LinearLayout row = row();
        row.setBackground(shape(BACKGROUND, 18, 0xff82988e));
        EditText input = new EditText(context);
        input.setId(View.generateViewId());
        input.setTag("field:" + label);
        input.setSingleLine(true);
        input.setInputType(type);
        input.setTypeface(regular);
        input.setTextSize(16);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setText(value);
        input.setHint(label);
        input.setPadding(dp(16), dp(13), dp(16), dp(13));
        input.setBackground(null);
        input.setOnFocusChangeListener((view, focused) ->
            row.setBackground(shape(focused ? WHITE : BACKGROUND, 18, focused ? GREEN : 0xff82988e)));
        input.setMinimumHeight(dp(50));
        caption.setLabelFor(input.getId());
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            int variation = type & InputType.TYPE_MASK_VARIATION;
            if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) input.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);
            else if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD) input.setAutofillHints(label.contains("Nueva") ? "newPassword" : View.AUTOFILL_HINT_PASSWORD);
            else if (label.contains("Teléfono")) input.setAutofillHints(View.AUTOFILL_HINT_PHONE);
            else if (label.equals("Nombre")) input.setAutofillHints(View.AUTOFILL_HINT_NAME);
        }
        weighted(row, input);
        if ((type & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
            input.setSaveEnabled(false);
            input.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
            ImageView toggle = new ImageView(context);
            toggle.setImageResource(com.aeriq.app.R.drawable.ic_eye);
            toggle.setContentDescription("Mostrar u ocultar contraseña");
            toggle.setPadding(dp(10), dp(10), dp(10), dp(10));
            toggle.setBackground(new RippleDrawable(ColorStateList.valueOf(0x150e6b5e), null, null));
            toggle.setFocusable(true);
            toggle.setClickable(true);
            LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(dp(48), dp(48));
            toggleParams.rightMargin = dp(4);
            toggle.setOnClickListener(view -> {
                boolean hidden = input.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod;
                input.setTransformationMethod(hidden ? null : android.text.method.PasswordTransformationMethod.getInstance());
                input.setSelection(input.length());
                toggle.setImageResource(hidden ? com.aeriq.app.R.drawable.ic_eye_off : com.aeriq.app.R.drawable.ic_eye);
                toggle.setContentDescription(hidden ? "Ocultar contraseña" : "Mostrar contraseña");
            });
            row.addView(toggle, toggleParams);
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(16);
        parent.addView(row, rowParams);
        return input;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, labels: [ Text ], initial: Z, selected: IntConsumer
    //     -->
    //         segments() -->
    //
    // ----------------------------------------------------------------
    public void segments(LinearLayout parent, String[] labels, int initial,
                         java.util.function.IntConsumer selected) {
        LinearLayout strip = row();
        strip.setPadding(dp(4), dp(4), dp(4), dp(4));
        strip.setBackground(shape(SOFT, 26, 0));
        TextView[] items = new TextView[labels.length];
        for (int index = 0; index < labels.length; index++) {
            final int option = index;
            TextView item = text(labels[index], 12, true, MUTED);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(8), dp(6), dp(8));
            item.setMinimumHeight(dp(48));
            item.setFocusable(true);
            items[index] = item;
            weighted(strip, item);
            item.setOnClickListener(view -> {
                selectSegment(items, option);
                selected.accept(option);
            });
        }
        selectSegment(items, initial);
        add(parent, strip);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - items: [ Vista ], active: Z
    //     -->
    //         selectSegment() -->
    //
    // ----------------------------------------------------------------
    private void selectSegment(TextView[] items, int active) {
        for (int i = 0; i < items.length; i++) {
            items[i].setSelected(i == active);
            items[i].setTextColor(i == active ? GREEN : MUTED);
            items[i].setBackground(i == active ? shape(WHITE, 22, 0) : null);
        }
    }

    // ----------------------------------------------------------------
    //
    // + parent: Vista, label: Text, value: Text
    //     -->
    //         info() <--
    //
    // ----------------------------------------------------------------
    public void info(LinearLayout parent, String label, String value) {
        LinearLayout line = row();
        weighted(line, text(label, 13, false, MUTED));
        weighted(line, text(value, 13, true, INK));
        add(parent, line);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + parent: Vista, icon: Z, title: Text, color: Z
    //     -->
    //         menu() -->
    //
    // ----------------------------------------------------------------
    public void menu(LinearLayout parent, int icon, String title, int color, Runnable click) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(60));
        ImageView picture = image(icon, 40, 40);
        picture.setBackground(shape(SOFT, 12, 0));
        picture.setPadding(dp(10), dp(10), dp(10), dp(10));
        item.addView(picture, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView label = text(title, 14, true, color);
        label.setPadding(dp(12), 0, dp(8), 0);
        weighted(item, label);
        item.addView(image(com.aeriq.app.R.drawable.ic_chevron, 18, 18),
            new LinearLayout.LayoutParams(dp(18), dp(18)));
        item.setFocusable(true);
        item.setOnClickListener(view -> click.run());
        parent.addView(item, new LinearLayout.LayoutParams(-1, -2));
        View divider = new View(context);
        divider.setBackgroundColor(LINE);
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + checked: B
    //     -->
    //         toggle() -->
    //     <--
    // Switch
    //
    // ----------------------------------------------------------------
    public Switch toggle(boolean checked) {
        Switch toggle = new Switch(context);
        int[][] states = {{android.R.attr.state_checked}, {}};
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(15));
        track.setSize(dp(52), dp(30));
        track.setColor(new ColorStateList(states, new int[]{GREEN, 0xffcfd8d4}));
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setSize(dp(30), dp(30));
        thumb.setColor(WHITE);
        thumb.setStroke(dp(4), 0x00000000);
        toggle.setTrackDrawable(track);
        toggle.setThumbDrawable(thumb);
        toggle.setShowText(false);
        toggle.setChecked(checked);
        return toggle;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + resource: Z, radius: Z
    //     -->
    //         photo() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public ImageView photo(int resource, int radius) {
        ImageView image = new ImageView(context);
        image.setImageResource(resource);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(shape(0xffeef1f0, radius, 0));
        image.setClipToOutline(true);
        return image;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + resource: Z, width: Z, height: Z
    //     -->
    //         image() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public ImageView image(int resource, int width, int height) {
        ImageView image = new ImageView(context);
        image.setImageResource(resource);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setLayoutParams(new ViewGroup.LayoutParams(dp(width), dp(height)));
        return image;
    }
}
