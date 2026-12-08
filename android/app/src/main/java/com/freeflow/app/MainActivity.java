package com.freeflow.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.Executors;

/** Setup + settings + text history. Built in code (no layouts, no AndroidX) to stay small. */
public class MainActivity extends Activity {
    private Store store;
    private LinearLayout root, historyBox;
    private TextView setupStatus;
    private final Handler main = new Handler(Looper.getMainLooper());

    private static final String[] STYLES = {"auto", "formal", "casual", "neutral", "verbatim"};
    private static final String[] LANGS = {"auto", "en", "ta", "hi", "te", "ml", "kn", "bn", "mr", "es", "fr", "de", "pt", "ja", "ko", "zh", "ar"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        ScrollView sv = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(18);
        root.setPadding(p, p, p, p * 2);
        sv.addView(root);
        setContentView(sv);
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        updateSetupStatus();
        renderHistory();
    }

    private void build() {
        TextView title = text("FreeFlow", 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);
        root.addView(text("Free voice typing for every app. Audio is kept in memory only for the current dictation and deleted right after. History keeps text only.", 14));

        // ---- Setup ----
        header("1 · Setup");
        setupStatus = text("", 14);
        root.addView(setupStatus);
        root.addView(button("Allow microphone", v -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1)));
        root.addView(button("Enable FreeFlow keyboard", v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        root.addView(button("Switch to FreeFlow keyboard", v ->
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()));

        // ---- Groq ----
        header("2 · Groq API key");
        EditText key = edit("gsk_…", store.apiKey(), false);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(key);
        TextView keyStatus = text("", 13);
        LinearLayout row = hrow();
        row.addView(button("Save", v -> {
            store.setApiKey(key.getText().toString().trim());
            keyStatus.setText("Saved (encrypted on this device)");
            updateSetupStatus();
        }));
        row.addView(button("Test", v -> {
            String k = key.getText().toString().trim();
            keyStatus.setText("Testing…");
            Executors.newSingleThreadExecutor().execute(() -> {
                String msg;
                try { List<String> m = Groq.models(k); msg = "✅ Key works (" + m.size() + " models)"; }
                catch (Exception e) { msg = "❌ " + e.getMessage(); }
                final String fm = msg;
                main.post(() -> keyStatus.setText(fm));
            });
        }));
        root.addView(row);
        root.addView(keyStatus);
        root.addView(text("Free key: console.groq.com/keys", 13));

        // ---- Options ----
        header("3 · Options");
        CheckBox ai = new CheckBox(this);
        ai.setText("AI cleanup (remove fillers, fix punctuation, match the app's tone)");
        ai.setChecked(store.aiCleanup());
        ai.setOnCheckedChangeListener((b, c) -> store.put("ai", c));
        root.addView(ai);
        CheckBox hist = new CheckBox(this);
        hist.setText("Keep text history");
        hist.setChecked(store.keepHistory());
        hist.setOnCheckedChangeListener((b, c) -> store.put("hist", c));
        root.addView(hist);
        root.addView(label("Style"));
        root.addView(spinner(STYLES, store.style(), v -> store.put("style", v)));
        root.addView(label("Language"));
        root.addView(spinner(LANGS, store.language(), v -> store.put("lang", v)));
        root.addView(label("Speech model"));
        EditText stt = edit("whisper-large-v3-turbo", store.sttModel(), false);
        root.addView(stt);
        root.addView(label("Cleanup model"));
        EditText llm = edit("llama-3.3-70b-versatile", store.llmModel(), false);
        root.addView(llm);
        root.addView(label("Dictionary (one word per line)"));
        EditText dict = edit("Kubernetes\nSabarish", store.dictionaryRaw(), true);
        root.addView(dict);
        root.addView(label("Snippets (trigger = expansion, one per line)"));
        EditText snip = edit("my email = me@example.com", store.snippetsRaw(), true);
        root.addView(snip);
        root.addView(button("Save options", v -> {
            store.put("stt", nonEmpty(stt, "whisper-large-v3-turbo"));
            store.put("llm", nonEmpty(llm, "llama-3.3-70b-versatile"));
            store.put("dict", dict.getText().toString());
            store.put("snip", snip.getText().toString());
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        }));

        // ---- Try it ----
        header("Try it here");
        root.addView(edit("Tap here, switch to FreeFlow Voice and speak…", "", true));

        // ---- History ----
        header("History");
        root.addView(button("Clear history", v -> { store.clearHistory(); renderHistory(); }));
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(historyBox);
    }

    private void updateSetupStatus() {
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean enabled = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) if (i.getPackageName().equals(getPackageName())) enabled = true;
        boolean key = !store.apiKey().isEmpty();
        setupStatus.setText((mic ? "✅" : "⬜") + " Microphone   " + (enabled ? "✅" : "⬜") + " Keyboard enabled   "
                + (key ? "✅" : "⬜") + " Groq key");
    }

    private void renderHistory() {
        if (historyBox == null) return;
        historyBox.removeAllViews();
        JSONArray h = store.history();
        if (h.length() == 0) { historyBox.addView(text("Nothing yet.", 14)); return; }
        for (int i = 0; i < Math.min(h.length(), 200); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o == null) continue;
            final int idx = i;
            final String t = o.optString("text");
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(0, dp(10), 0, dp(10));
            TextView body = text(t, 15);
            body.setTextIsSelectable(true);
            item.addView(body);
            String meta = DateUtils.getRelativeTimeSpanString(o.optLong("t")) + " · " + o.optString("app");
            item.addView(text(meta, 12));
            LinearLayout r = hrow();
            r.addView(button("Copy", v -> {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("FreeFlow", t));
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
            }));
            r.addView(button("Delete", v -> { store.deleteHistory(idx); renderHistory(); }));
            item.addView(r);
            historyBox.addView(item);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) { updateSetupStatus(); }

    // ---------------- tiny view helpers ----------------
    private interface OnPick { void pick(String v); }

    private Spinner spinner(String[] items, String current, OnPick onPick) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        for (int i = 0; i < items.length; i++) if (items[i].equals(current)) s.setSelection(i);
        s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { onPick.pick(items[pos]); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        return s;
    }

    private String nonEmpty(EditText e, String def) {
        String s = e.getText().toString().trim();
        return s.isEmpty() ? def : s;
    }

    private void header(String s) {
        TextView t = text(s, 18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(22), 0, dp(6));
        root.addView(t);
    }

    private TextView label(String s) {
        TextView t = text(s, 13);
        t.setPadding(0, dp(10), 0, 0);
        return t;
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private EditText edit(String hint, String value, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        if (multi) { e.setMinLines(3); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE); }
        else e.setSingleLine(true);
        return e;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout hrow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
