/*
 * Fichero: Views.java
 * Autor: Codigo Norte
 * Descripción: Archivo fuente de src/android/app/src/main/java/com/aeriq/app/ui.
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

    /**
     * Diseño lógico: context: Text --> Views() --> Text
     * Descripción: Procesa views y devuelve el resultado correspondiente.
     */
    public Views(Context context) {
        this.context = context;
        regular = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_regular);
        medium = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_medium);
        bold = androidx.core.content.res.ResourcesCompat.getFont(context, com.aeriq.app.R.font.hanken_bold);
    }

    public Typeface font(boolean strong) { return strong ? bold : regular; }

    public void heading(TextView view) {
        view.setTypeface(bold);
        androidx.core.view.ViewCompat.setAccessibilityHeading(view, true);
        view.setLetterSpacing(0);
        view.setLineSpacing(0, 1f);
    }

    public void surface(View view, int radius) {
        view.setBackground(shape(WHITE, radius, LINE));
        view.setElevation(dp(1));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            view.setOutlineAmbientShadowColor(0xff174a38);
            view.setOutlineSpotShadowColor(0xff174a38);
        }
    }
    /**
     * Diseño lógico: value: R --> dp() --> Z
     * Descripción: Procesa dp y devuelve el resultado correspondiente.
     */
    public int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    /**
     * Diseño lógico: color: Z, radius: Z, border: Z --> shape() --> Text
     * Descripción: Procesa shape y devuelve el resultado correspondiente.
     */
    public GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        if (border != 0) background.setStroke(dp(1), border);
        return background;
    }

    /**
     * Diseño lógico: column() --> Text
     * Descripción: Procesa column y devuelve el resultado correspondiente.
     */
    public LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    /**
     * Diseño lógico: row() --> Text
     * Descripción: Procesa row y devuelve el resultado correspondiente.
     */
    public LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    /**
     * Diseño lógico: parent: Text, view: Text --> add()
     * Descripción: Procesa add y devuelve el resultado correspondiente..
     */
    public void add(LinearLayout parent, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(16);
        parent.addView(view, params);
    }

    /**
     * Diseño lógico: parent: Text, view: Text --> weighted()
     * Descripción: Procesa weighted y devuelve el resultado correspondiente..
     */
    public void weighted(LinearLayout parent, View view) {
        parent.addView(view, new LinearLayout.LayoutParams(0, -2, 1));
    }

    /**
     * Diseño lógico: value: Text, size: Z, bold: B, color: Z --> text() --> Text
     * Descripción: Procesa text y devuelve el resultado correspondiente.
     */
    public TextView text(String value, int size, boolean bold, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(bold ? this.bold : regular);
        text.setLetterSpacing(0);
        return text;
    }

    /**
     * Diseño lógico: parent: Text, value: Text, size: Z, bold: B, color: Z --> label() --> Text
     * Descripción: Procesa label y devuelve el resultado correspondiente.
     */
    public TextView label(LinearLayout parent, String value, int size, boolean bold, int color) {
        TextView text = text(value, size, bold, color);
        add(parent, text);
        return text;
    }

    /**
     * Diseño lógico: parent: Text, value: Text --> note()
     * Descripción: Procesa note y devuelve el resultado correspondiente..
     */
    public void note(LinearLayout parent, String value) { label(parent, value, 13, false, MUTED); }

    /**
     * Diseño lógico: parent: Text --> card() --> Text
     * Descripción: Procesa card y devuelve el resultado correspondiente.
     */
    public LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        surface(card, 30);
        card.setPadding(dp(20), dp(20), dp(20), dp(16));
        add(parent, card);
        return card;
    }

    /**
     * Diseño lógico: parent: Text, bg: Z --> banner() --> Text
     * Descripción: Procesa banner y devuelve el resultado correspondiente.
     */
    public LinearLayout banner(LinearLayout parent, int bg) {
        LinearLayout card = column();
        card.setBackground(shape(bg, 26, 0));
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        add(parent, card);
        return card;
    }

    /**
     * Diseño lógico: label: Text, background: Z, foreground: Z, click: Text --> action() --> Text
     * Descripción: Procesa action y devuelve el resultado correspondiente.
     */
    public Button action(String label, int background, int foreground, Runnable click) {
        return action(label, background, foreground, 28, click);
    }

    /**
     * Diseño lógico: label: Text, background: Z, foreground: Z, radius: Z, click: Text --> action() --> Text
     * Descripción: Procesa action y devuelve el resultado correspondiente.
     */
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

    /**
     * Diseño lógico: button: Text, background: Z --> pill()
     * Descripción: Procesa pill y devuelve el resultado correspondiente..
     */
    public void pill(Button button, int background) {
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e6b5e),
            shape(background, 26, 0), null));
    }

    /**
     * Diseño lógico: parent: Text, label: Text, click: Text --> button() --> Text
     * Descripción: Procesa button y devuelve el resultado correspondiente.
     */
    public Button button(LinearLayout parent, String label, Runnable click) {
        Button button = action(label, GREEN, WHITE, click);
        add(parent, button);
        return button;
    }

    /**
     * Diseño lógico: parent: Text, label: Text, iconRes: Z, background: Z, foreground: Z, click: Text --> buttonWithIcon() --> Text
     * Descripción: Procesa button with icon y devuelve el resultado correspondiente.
     */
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

    /**
     * Diseño lógico: label: Text, iconRes: Z, click: Text --> socialButton() --> Text
     * Descripción: Procesa social button y devuelve el resultado correspondiente.
     */
    public LinearLayout socialButton(String label, int iconRes, Runnable click) {
        return socialButton(label, iconRes, WHITE, INK, 28, click);
    }

    /**
     * Diseño lógico: label: Text, iconRes: Z, background: Z, foreground: Z, click: Text --> socialButton() --> Text
     * Descripción: Procesa social button y devuelve el resultado correspondiente.
     */
    public LinearLayout socialButton(String label, int iconRes, int background, int foreground, Runnable click) {
        return socialButton(label, iconRes, background, foreground, 28, click);
    }

    /**
     * Diseño lógico: label: Text, iconRes: Z, background: Z, foreground: Z, radius: Z, click: Text --> socialButton() --> Text
     * Descripción: Procesa social button y devuelve el resultado correspondiente.
     */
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

    /**
     * Diseño lógico: parent: Text, text: Text --> dividerWithText()
     * Descripción: Procesa divider with text y devuelve el resultado correspondiente..
     */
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

    /**
     * Diseño lógico: parent: Text, label: Text, click: Text --> outline()
     * Descripción: Procesa outline y devuelve el resultado correspondiente..
     */
    public void outline(LinearLayout parent, String label, Runnable click) {
        add(parent, action(label, WHITE, INK, click));
    }

    /**
     * Diseño lógico: parent: Text, label: Text, click: Text --> link()
     * Descripción: Procesa link y devuelve el resultado correspondiente..
     */
    public void link(LinearLayout parent, String label, Runnable click) {
        TextView link = text(label, 13, true, GREEN);
        link.setPadding(0, dp(8), 0, dp(8));
        link.setMinHeight(dp(48));
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setFocusable(true);
        link.setOnClickListener(view -> click.run());
        add(parent, link);
    }

    /**
     * Diseño lógico: parent: Text, label: Text, value: Text, type: Z --> field() --> Text
     * Descripción: Procesa field y devuelve el resultado correspondiente.
     */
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

    /**
     * Diseño lógico: parent: Text, labels: Text, initial: Z, selected: Text --> segments()
     * Descripción: Procesa segments y devuelve el resultado correspondiente..
     */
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

    /**
     * Diseño lógico: items: [ Text ], active: Z --> selectSegment()
     * Descripción: Procesa select segment y devuelve el resultado correspondiente..
     */
    private void selectSegment(TextView[] items, int active) {
        for (int i = 0; i < items.length; i++) {
            items[i].setSelected(i == active);
            items[i].setTextColor(i == active ? GREEN : MUTED);
            items[i].setBackground(i == active ? shape(WHITE, 22, 0) : null);
        }
    }

    /**
     * Diseño lógico: parent: Text, label: Text, value: Text --> info()
     * Descripción: Procesa info y devuelve el resultado correspondiente..
     */
    public void info(LinearLayout parent, String label, String value) {
        LinearLayout line = row();
        weighted(line, text(label, 13, false, MUTED));
        weighted(line, text(value, 13, true, INK));
        add(parent, line);
    }

    /**
     * Diseño lógico: parent: Text, icon: Z, title: Text, color: Z, click: Text --> menu()
     * Descripción: Procesa menu y devuelve el resultado correspondiente..
     */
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

    /**
     * Diseño lógico: checked: B --> toggle() --> Text
     * Descripción: Procesa toggle y devuelve el resultado correspondiente.
     */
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

    /**
     * Diseño lógico: resource: Z, radius: Z --> photo() --> Text
     * Descripción: Procesa photo y devuelve el resultado correspondiente.
     */
    public ImageView photo(int resource, int radius) {
        ImageView image = new ImageView(context);
        image.setImageResource(resource);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(shape(0xffeef1f0, radius, 0));
        image.setClipToOutline(true);
        return image;
    }

    /**
     * Diseño lógico: resource: Z, width: Z, height: Z --> image() --> Text
     * Descripción: Procesa image y devuelve el resultado correspondiente.
     */
    public ImageView image(int resource, int width, int height) {
        ImageView image = new ImageView(context);
        image.setImageResource(resource);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setLayoutParams(new ViewGroup.LayoutParams(dp(width), dp(height)));
        return image;
    }
}
