package com.aeriq.app.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import androidx.lifecycle.ViewModel;
import java.util.HashMap;
import java.util.Map;

/** UI state survives recreation; passwords and OTP never enter the saved Bundle. */
public final class ScreenState extends ViewModel {
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, String> baseline = new HashMap<>();
    private final java.util.Set<String> sensitive = new java.util.HashSet<>();
    public final Bundle map = new Bundle();
    public final java.util.Set<String> sending = new java.util.HashSet<>();
    public final Map<String, String> messages = new HashMap<>();
    public final com.aeriq.app.data.AssistantChat assistant = new com.aeriq.app.data.AssistantChat();

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + screen: Text, root: Vista
    //     -->
    //         bind() -->
    //
    // ----------------------------------------------------------------
    public void bind(String screen, View root) { visit(root, view -> {
        if (view instanceof EditText && view.getTag() instanceof String) {
            EditText input = (EditText) view;
            String key = screen + "/" + view.getTag();
            baseline.putIfAbsent(key, input.getText().toString());
            boolean secret = (input.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0
                || !input.isSaveEnabled();
            if (secret) sensitive.add(key);
            if (values.containsKey(key)) input.setText(values.get(key));
            input.addTextChangedListener(new TextWatcher() {
                // ----------------------------------------------------------------
                //
                // + s: Text, start: Z, count: N, after: Z
                //     -->
                //         beforeTextChanged() --x
                //
                // ----------------------------------------------------------------
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                // ----------------------------------------------------------------
                //
                // + s: Text, start: Z, before: Z, count: N
                //     -->
                //         onTextChanged() --x
                //
                // ----------------------------------------------------------------
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                // ----------------------------------------------------------------
                //
                // + text: Editable
                //     -->
                //         afterTextChanged() -->
                //
                // ----------------------------------------------------------------
                public void afterTextChanged(Editable text) { values.put(key, text.toString()); }
            });
        } else if (view instanceof RadioGroup && view.getTag() instanceof String) {
            RadioGroup group = (RadioGroup) view;
            String key = screen + "/" + view.getTag();
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (String.valueOf(child.getTag()).equals(values.get(key))) group.check(child.getId());
            }
            group.setOnCheckedChangeListener((g, id) -> {
                View chosen = group.findViewById(id);
                if (chosen != null) values.put(key, String.valueOf(chosen.getTag()));
            });
        }
    }); }

    // ----------------------------------------------------------------
    //
    // + screen: Text
    //     -->
    //         dirty() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean dirty(String screen) {
        for (String key : values.keySet()) if (key.startsWith(screen + "/") && !values.get(key).equals(baseline.getOrDefault(key, ""))) return true;
        return false;
    }
    // ----------------------------------------------------------------
    //
    // + screen: Text
    //     -->
    //         clear() -->
    //
    // ----------------------------------------------------------------
    public void clear(String screen) { baseline.keySet().removeIf(key -> key.startsWith(screen + "/")); values.keySet().removeIf(key -> key.startsWith(screen + "/")); messages.remove(screen); }
    // ----------------------------------------------------------------
    //
    // + screen: Text, payload: Text
    //     -->
    //         requestId() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String requestId(String screen, String payload) {
        String key = "request:" + screen;
        if (!payload.equals(map.getString(key + ":payload"))) {
            map.putString(key + ":payload", payload); map.putString(key, java.util.UUID.randomUUID().toString());
        }
        return map.getString(key);
    }
    // ----------------------------------------------------------------
    //
    // + screen: Text
    //     -->
    //         requestConfirmed() -->
    //
    // ----------------------------------------------------------------
    public void requestConfirmed(String screen) { map.remove("request:" + screen); map.remove("request:" + screen + ":payload"); }
    // ----------------------------------------------------------------
    //
    // +
    //         clearAll() -->
    //
    // ----------------------------------------------------------------
    public void clearAll() { values.clear(); baseline.clear(); sensitive.clear(); messages.clear(); sending.clear(); map.clear(); assistant.clear(); }
    // ----------------------------------------------------------------
    //
    // + bundle: Datos
    //     -->
    //         restore() <--
    //
    // ----------------------------------------------------------------
    public void restore(Bundle bundle) {
        if (bundle == null) return;
        Bundle drafts = bundle.getBundle("drafts");
        if (drafts != null) for (String key : drafts.keySet()) values.putIfAbsent(key, drafts.getString(key, ""));
        Bundle savedMap = bundle.getBundle("map_state");
        if (savedMap != null && map.isEmpty()) map.putAll(savedMap);
    }
    // ----------------------------------------------------------------
    //
    // + bundle: Datos
    //     -->
    //         save() <--
    //
    // ----------------------------------------------------------------
    public void save(Bundle bundle) {
        Bundle drafts = new Bundle();
        for (String key : values.keySet()) if (!sensitive.contains(key)) drafts.putString(key, values.get(key));
        bundle.putBundle("drafts", drafts); bundle.putBundle("map_state", map);
    }
    // ----------------------------------------------------------------
    //
    // + view: Vista
    //     -->
    //         visit() --x
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    public static void visit(View view, java.util.function.Consumer<View> action) {
        action.accept(view);
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
            visit(((ViewGroup) view).getChildAt(i), action);
    }
    // ----------------------------------------------------------------
    //
    // +
    //         onCleared() <--
    //
    // ----------------------------------------------------------------
    @Override protected void onCleared() { clearAll(); }
}
