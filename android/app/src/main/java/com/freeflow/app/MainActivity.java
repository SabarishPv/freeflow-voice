package com.freeflow.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

/** FreeFlow companion app: onboarding, home, dictionary, history and settings. Built in code, no libraries. */
public class MainActivity extends Activity {
    private Ui ui;
    private Store store;
    private final Handler main = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private boolean inMain;
    private int tab;
    private int insetBottom;
    private View bottomBar, onboardingScroll;
    private boolean dictSnippets;      // Dictionary tab: false = words, true = snippets
    private String historyQuery = "";
    private String testStatus;
    private boolean focusTry;

    private static final String[] TAB_TITLES = {"FreeFlow", "Dictionary", "History", "Settings"};
    private static final int[] TAB_ICONS = {R.drawable.ic_home, R.drawable.ic_book, R.drawable.ic_history, R.drawable.ic_settings};
    private static final String[] TAB_LABELS = {"Home", "Dictionary", "History", "Settings"};

    private static final String[] STYLE_KEYS = {"auto", "formal", "casual", "neutral", "verbatim"};
    private static final String[] STYLE_LABELS = {"Auto — match the app", "Formal", "Casual", "Neutral", "Verbatim — minimal edits"};
    private static final String[] LANG_KEYS = {"auto", "en", "ta", "hi", "te", "ml", "kn", "bn", "mr", "es", "fr", "de", "pt", "ja", "ko", "zh", "ar"};
    private static final String[] LANG_LABELS = {"Auto-detect", "English", "Tamil", "Hindi", "Telugu", "Malayalam", "Kannada", "Bengali",
            "Marathi", "Spanish", "French", "German", "Portuguese", "Japanese", "Korean", "Chinese", "Arabic"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        store = new Store(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(ui.bg);
        setContentView(root);
        setupWindow(); // must run after setContentView: the insets controller needs the decor view
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int l, t, r, bt;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = ins.getInsets(WindowInsets.Type.ime());
                l = s.left; t = s.top; r = s.right; bt = Math.max(s.bottom, ime.bottom);
            } else {
                l = ins.getSystemWindowInsetLeft(); t = ins.getSystemWindowInsetTop();
                r = ins.getSystemWindowInsetRight(); bt = ins.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, 0);
            insetBottom = bt;
            applyBottomInset();
            return ins;
        });

        boolean debuggable = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        Intent in = getIntent();
        if (debuggable && in.getBooleanExtra("demo", false)) seedDemo();
        if (debuggable && in.hasExtra("tab")) { tab = in.getIntExtra("tab", 0); focusTry = in.getBooleanExtra("focusTry", false); showMain(); }
        else if (store.onboarded()) showMain();
        else showOnboarding();
    }

    @Override protected void onResume() {
        super.onResume();
        if (inMain) renderMain(); else showOnboarding();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) { onResume(); }

    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(0x00000000);
        w.setNavigationBarColor(0x00000000);
        if (Build.VERSION.SDK_INT >= 29) { w.setNavigationBarContrastEnforced(false); }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(ui.dark ? 0 : mask, mask);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!ui.dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void applyBottomInset() {
        if (bottomBar != null) bottomBar.setPadding(0, ui.dp(8), 0, ui.dp(8) + insetBottom);
        if (onboardingScroll != null) onboardingScroll.setPadding(0, 0, 0, insetBottom);
    }

    // =====================================================================================
    // Onboarding
    // =====================================================================================

    private boolean micOk() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    private boolean keyboardOk() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) if (i.getPackageName().equals(getPackageName())) return true;
        return false;
    }
    private boolean keyOk() { return !store.apiKey().isEmpty(); }

    private void showOnboarding() {
        inMain = false;
        bottomBar = null;
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        onboardingScroll = sv;
        LinearLayout col = ui.vbox();
        col.setPadding(ui.dp(24), ui.dp(28), ui.dp(24), ui.dp(24));
        sv.addView(col);

        col.addView(logo(72));
        col.addView(ui.space(28));
        col.addView(ui.display("Voice typing,\nfree and private."));
        col.addView(ui.space(10));
        TextView sub = ui.secondary("Speak naturally in any app. FreeFlow turns your voice into clean, polished text.");
        sub.setTextSize(16);
        col.addView(sub);
        col.addView(ui.space(28));

        col.addView(step(1, "Allow microphone", "Used only while you're dictating.", micOk(), "Allow",
                v -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1)));
        col.addView(ui.space(12));
        col.addView(step(2, "Turn on the keyboard", "Enable FreeFlow Voice so it works in every app.", keyboardOk(), "Enable",
                v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        col.addView(ui.space(12));
        col.addView(step(3, "Add your Groq key", "Free at console.groq.com — powers transcription.", keyOk(), "Add key",
                v -> editApiKey(this::showOnboarding)));

        View filler = new View(this);
        col.addView(filler, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(ui.space(28));

        boolean ready = micOk() && keyboardOk() && keyOk();
        TextView go = ui.primaryButton("Get started", v -> {
            if (!(micOk() && keyboardOk() && keyOk())) { toast("Finish the steps above first"); return; }
            store.put("onboarded", true);
            showMain();
        });
        go.setAlpha(ready ? 1f : 0.45f);
        col.addView(go, new LinearLayout.LayoutParams(-1, -2));
        TextView skip = ui.textButton("Skip for now", ui.muted, v -> { store.put("onboarded", true); showMain(); });
        col.addView(skip, ui.lpMargins(-1, -2, 0, 6, 0, 0));

        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        applyBottomInset();
    }

    private View step(int n, String title, String desc, boolean done, String action, View.OnClickListener l) {
        LinearLayout card = ui.card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));

        FrameLayout dot = new FrameLayout(this);
        dot.setBackground(ui.circle(done ? ui.successSoft : ui.accentSoft));
        if (done) {
            ImageView ic = ui.icon(R.drawable.ic_check, ui.success, 18);
            dot.addView(ic, new FrameLayout.LayoutParams(ui.dp(18), ui.dp(18), Gravity.CENTER));
        } else {
            TextView num = ui.text(String.valueOf(n), 15, ui.accent, Ui.BOLD);
            num.setGravity(Gravity.CENTER);
            dot.addView(num, new FrameLayout.LayoutParams(-1, -1));
        }
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        dlp.setMarginEnd(ui.dp(14));
        card.addView(dot, dlp);

        LinearLayout texts = ui.vbox();
        texts.addView(ui.heading(title));
        TextView d = ui.caption(desc);
        d.setPadding(0, ui.dp(2), 0, 0);
        texts.addView(d);
        card.addView(texts, Ui.weight(1));

        if (done) card.addView(ui.chip("Done", ui.success, ui.successSoft));
        else {
            TextView b = ui.tonalButton(action, l);
            b.setMinHeight(ui.dp(38));
            b.setTextSize(14);
            card.addView(b);
        }
        return card;
    }

    private View logo(int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF6D5BFF, 0xFF4338CA});
        g.setCornerRadius(ui.dp(sizeDp * 0.3f));
        f.setBackground(g);
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.ic_launcher_fg);
        f.addView(i, new FrameLayout.LayoutParams(-1, -1));
        f.setElevation(ui.dp(6));
        f.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        f.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp)));
        return f;
    }

    // =====================================================================================
    // Main shell: header + content + bottom navigation
    // =====================================================================================

    private void showMain() {
        inMain = true;
        onboardingScroll = null;
        renderMain();
    }

    private void renderMain() {
        root.removeAllViews();
        LinearLayout shell = ui.vbox();

        // Header
        LinearLayout header = ui.hbox();
        header.setPadding(ui.dp(20), ui.dp(14), ui.dp(12), ui.dp(6));
        if (tab == 0) {
            View lg = logo(34);
            ((LinearLayout.LayoutParams) lg.getLayoutParams()).setMarginEnd(ui.dp(12));
            header.addView(lg);
        }
        TextView t = ui.text(TAB_TITLES[tab], 26, ui.text, Ui.BOLD);
        t.setLetterSpacing(-0.02f);
        header.addView(t, Ui.weight(1));
        if (tab == 2 && store.history().length() > 0) {
            header.addView(ui.iconButton(R.drawable.ic_delete, ui.muted, v -> confirmClearHistory()));
        }
        shell.addView(header);

        // Content
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        LinearLayout content = ui.vbox();
        content.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(28));
        sv.addView(content);
        switch (tab) {
            case 0: buildHome(content); break;
            case 1: buildDictionary(content); break;
            case 2: buildHistory(content); break;
            default: buildSettings(content); break;
        }
        shell.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        // Bottom navigation
        LinearLayout nav = ui.hbox();
        nav.setBackgroundColor(ui.surface);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            boolean sel = i == tab;
            LinearLayout item = ui.vbox();
            item.setGravity(Gravity.CENTER);
            FrameLayout pill = new FrameLayout(this);
            if (sel) pill.setBackground(ui.shape(ui.accentSoft, 100));
            ImageView ic = ui.icon(TAB_ICONS[i], sel ? ui.accent : ui.muted, 22);
            pill.addView(ic, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
            item.addView(pill, new LinearLayout.LayoutParams(ui.dp(60), ui.dp(32)));
            TextView lbl = ui.text(TAB_LABELS[i], 12, sel ? ui.text : ui.muted, sel ? Ui.MEDIUM : android.graphics.Typeface.DEFAULT);
            lbl.setPadding(0, ui.dp(4), 0, 0);
            lbl.setGravity(Gravity.CENTER);
            item.addView(lbl, new LinearLayout.LayoutParams(-2, -2));
            item.setOnClickListener(v -> { if (tab != idx) { tab = idx; renderMain(); } });
            nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        }
        View topLine = new View(this);
        topLine.setBackgroundColor(ui.border);
        shell.addView(topLine, new LinearLayout.LayoutParams(-1, Math.max(1, ui.dp(0.8f))));
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        bottomBar = nav;

        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));
        applyBottomInset();
    }

    // =====================================================================================
    // Home
    // =====================================================================================

    private void buildHome(LinearLayout c) {
        boolean ready = micOk() && keyboardOk() && keyOk();

        // Hero status card
        LinearLayout hero = ui.vbox();
        hero.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                ready ? new int[]{0xFF6D5BFF, 0xFF4338CA} : new int[]{0xFFF59E0B, 0xFFD97706});
        g.setCornerRadius(ui.dp(24));
        hero.setBackground(g);
        LinearLayout statusRow = ui.hbox();
        View dot = new View(this);
        dot.setBackground(ui.circle(ready ? 0xFF86EFAC : 0xFFFFFFFF));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ui.dp(8), ui.dp(8));
        dlp.setMarginEnd(ui.dp(8));
        statusRow.addView(dot, dlp);
        statusRow.addView(ui.text(ready ? "Ready" : "Setup needed", 13, 0xE6FFFFFF, Ui.MEDIUM));
        hero.addView(statusRow);
        hero.addView(ui.space(10));
        hero.addView(ui.text(ready ? "Talk instead of type." : "Almost there.", 24, 0xFFFFFFFF, Ui.BOLD));
        hero.addView(ui.space(6));
        hero.addView(ui.text(ready ? "Switch to FreeFlow Voice in any app, tap the mic and speak."
                : missingSetupText(), 14.5f, 0xD9FFFFFF, android.graphics.Typeface.DEFAULT));
        hero.addView(ui.space(16));
        TextView heroBtn = ui.text(ready ? "Choose keyboard" : "Finish setup", 15, ready ? 0xFF4338CA : 0xFFB45309, Ui.MEDIUM);
        heroBtn.setGravity(Gravity.CENTER);
        heroBtn.setPadding(ui.dp(18), ui.dp(11), ui.dp(18), ui.dp(11));
        heroBtn.setBackground(ui.shape(0xFFFFFFFF, 100));
        ui.clickable(heroBtn, 100, v -> {
            if (ready) imm().showInputMethodPicker(); else showOnboarding();
        });
        hero.addView(heroBtn, new LinearLayout.LayoutParams(-2, -2));
        c.addView(hero);

        // Stats
        c.addView(ui.overline("Your stats"));
        long words = store.statWords();
        double savedMin = Math.max(0, words / 40.0 - store.statSeconds() / 60.0); // typing ≈ 40 wpm
        LinearLayout stats = ui.hbox();
        stats.addView(stat(fmt(words), "Words"), weightGap(1, 0));
        stats.addView(stat(fmt(store.statSessions()), "Dictations"), weightGap(1, 10));
        stats.addView(stat(savedMin < 10 ? String.format(Locale.US, "%.1f", savedMin) : fmt(Math.round(savedMin)), "Min saved"), weightGap(1, 10));
        c.addView(stats);

        // Try it
        c.addView(ui.overline("Try it"));
        LinearLayout tryCard = ui.card();
        EditText tryField = ui.field("Tap here, switch to FreeFlow Voice and speak…", "", true);
        tryCard.addView(tryField, new LinearLayout.LayoutParams(-1, -2));
        c.addView(tryCard);
        if (focusTry) {
            focusTry = false;
            tryField.post(() -> { tryField.requestFocus(); imm().showSoftInput(tryField, 0); });
        }

        // How it works
        c.addView(ui.overline("How it works"));
        LinearLayout how = ui.listCard();
        how.addView(ui.row(R.drawable.ic_mic, "Tap to talk", "Tap the mic, speak naturally, tap again. Clean text appears.", null, null));
        how.addView(ui.divider(68));
        how.addView(ui.row(R.drawable.ic_sparkle, "Edit by voice", "Select text, tap ✨ and say what to change.", null, null));
        how.addView(ui.divider(68));
        how.addView(ui.row(R.drawable.ic_book, "Dictionary & snippets", "Teach names, jargon and voice shortcuts.", null,
                v -> { tab = 1; renderMain(); }));
        how.addView(ui.divider(68));
        how.addView(ui.row(R.drawable.ic_shield, "Private by design", "Audio stays in memory and is deleted right after each dictation.", null, null));
        c.addView(how);
    }

    private String missingSetupText() {
        List<String> m = new ArrayList<>();
        if (!micOk()) m.add("microphone access");
        if (!keyboardOk()) m.add("the keyboard");
        if (!keyOk()) m.add("your Groq key");
        return "Still needed: " + TextUtils.join(", ", m) + ".";
    }

    private View stat(String value, String label) {
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(16), ui.dp(14), ui.dp(16));
        TextView v = ui.text(value, 22, ui.text, Ui.BOLD);
        v.setLetterSpacing(-0.02f);
        card.addView(v);
        card.addView(ui.caption(label));
        return card;
    }

    private LinearLayout.LayoutParams weightGap(float w, int startDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, w);
        p.setMarginStart(ui.dp(startDp));
        return p;
    }

    private static String fmt(long n) {
        if (n >= 1_000_000) return String.format(Locale.US, "%.1fM", n / 1e6);
        if (n >= 10_000) return String.format(Locale.US, "%.1fK", n / 1e3);
        return String.format(Locale.US, "%,d", n);
    }

    // =====================================================================================
    // Dictionary
    // =====================================================================================

    private void buildDictionary(LinearLayout c) {
        // Segmented control
        LinearLayout seg = ui.hbox();
        seg.setBackground(ui.shape(ui.surface2, 14, ui.border));
        seg.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        seg.addView(segment("Words", !dictSnippets, v -> { dictSnippets = false; renderMain(); }), new LinearLayout.LayoutParams(0, ui.dp(40), 1));
        seg.addView(segment("Snippets", dictSnippets, v -> { dictSnippets = true; renderMain(); }), new LinearLayout.LayoutParams(0, ui.dp(40), 1));
        c.addView(seg);

        TextView desc = ui.secondary(dictSnippets
                ? "Say a trigger phrase and FreeFlow types the full text — great for emails, addresses and links."
                : "Names, brands and jargon FreeFlow should always spell correctly.");
        desc.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(14));
        c.addView(desc);

        TextView add = ui.tonalButton(dictSnippets ? "+  Add snippet" : "+  Add word", v -> {
            if (dictSnippets) editSnippet(null); else editWord(null);
        });
        c.addView(add, new LinearLayout.LayoutParams(-1, -2));
        c.addView(ui.space(14));

        if (dictSnippets) {
            Map<String, String> sn = store.snippets();
            if (sn.isEmpty()) { c.addView(empty(R.drawable.ic_bolt, "No snippets yet", "Try “my email” → your email address.")); return; }
            LinearLayout list = ui.listCard();
            int i = 0;
            for (Map.Entry<String, String> e : sn.entrySet()) {
                if (i++ > 0) list.addView(ui.divider(16));
                final String k = e.getKey();
                list.addView(ui.row(0, "“" + k + "”", e.getValue(),
                        ui.iconButton(R.drawable.ic_delete, ui.muted, v -> {
                            Map<String, String> m = new LinkedHashMap<>(store.snippets()); m.remove(k); store.setSnippets(m); renderMain();
                        }), v -> editSnippet(k)));
            }
            c.addView(list);
        } else {
            List<String> words = store.dictionary();
            if (words.isEmpty()) { c.addView(empty(R.drawable.ic_book, "Your dictionary is empty", "Add names and terms you use often.")); return; }
            LinearLayout list = ui.listCard();
            for (int i = 0; i < words.size(); i++) {
                if (i > 0) list.addView(ui.divider(16));
                final String w = words.get(i);
                list.addView(ui.row(0, w, null, ui.iconButton(R.drawable.ic_delete, ui.muted, v -> {
                    List<String> l = new ArrayList<>(store.dictionary()); l.remove(w); store.setDictionary(l); renderMain();
                }), v -> editWord(w)));
            }
            c.addView(list);
        }
    }

    private View segment(String label, boolean selected, View.OnClickListener l) {
        TextView t = ui.text(label, 14.5f, selected ? ui.text : ui.muted, selected ? Ui.MEDIUM : android.graphics.Typeface.DEFAULT);
        t.setGravity(Gravity.CENTER);
        if (selected) { t.setBackground(ui.shape(ui.surface, 11)); t.setElevation(ui.dp(1)); }
        t.setOnClickListener(l);
        return t;
    }

    private View empty(int icon, String title, String sub) {
        LinearLayout e = ui.vbox();
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.setPadding(ui.dp(24), ui.dp(40), ui.dp(24), ui.dp(40));
        e.addView(ui.badge(icon, ui.accent, ui.accentSoft, 56));
        TextView t = ui.heading(title);
        t.setPadding(0, ui.dp(16), 0, ui.dp(4));
        t.setGravity(Gravity.CENTER);
        e.addView(t);
        TextView s = ui.secondary(sub);
        s.setGravity(Gravity.CENTER);
        e.addView(s);
        return e;
    }

    private void editWord(String existing) {
        EditText f = ui.field("e.g. Kubernetes", existing == null ? "" : existing, false);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        dialog(existing == null ? "Add word" : "Edit word", "Spelled exactly as you type it here.", f, () -> {
            String w = f.getText().toString().trim();
            if (w.isEmpty()) return;
            List<String> l = new ArrayList<>(store.dictionary());
            if (existing != null) l.remove(existing);
            if (!l.contains(w)) l.add(w);
            store.setDictionary(l);
            renderMain();
        });
    }

    private void editSnippet(String existingKey) {
        LinearLayout box = ui.vbox();
        EditText k = ui.field("Trigger phrase, e.g. my email", existingKey == null ? "" : existingKey, false);
        EditText v = ui.field("Text to insert", existingKey == null ? "" : store.snippets().get(existingKey), true);
        box.addView(k, new LinearLayout.LayoutParams(-1, -2));
        box.addView(ui.space(10));
        box.addView(v, new LinearLayout.LayoutParams(-1, -2));
        dialog(existingKey == null ? "Add snippet" : "Edit snippet", "Say the trigger while dictating to insert the text.", box, () -> {
            String key = k.getText().toString().trim(), val = v.getText().toString().trim();
            if (key.isEmpty() || val.isEmpty()) return;
            Map<String, String> m = new LinkedHashMap<>(store.snippets());
            if (existingKey != null) m.remove(existingKey);
            m.put(key, val);
            store.setSnippets(m);
            renderMain();
        });
    }

    // =====================================================================================
    // History
    // =====================================================================================

    private LinearLayout historyList;

    private void buildHistory(LinearLayout c) {
        JSONArray h = store.history();
        if (h.length() == 0) {
            c.addView(empty(R.drawable.ic_history, "No dictations yet",
                    store.keepHistory() ? "Your transcripts will appear here. Audio is never saved."
                            : "History is turned off in Settings."));
            return;
        }
        LinearLayout search = ui.hbox();
        search.setBackground(ui.shape(ui.surface2, 14, ui.border));
        search.setPadding(ui.dp(14), 0, ui.dp(6), 0);
        search.addView(ui.icon(R.drawable.ic_search, ui.muted, 20));
        EditText q = new EditText(this);
        q.setHint("Search transcripts");
        q.setText(historyQuery);
        q.setSingleLine(true);
        q.setBackground(null);
        q.setTextColor(ui.text);
        q.setHintTextColor(ui.muted);
        q.setTextSize(15);
        q.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), ui.dp(12));
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            public void onTextChanged(CharSequence s, int a, int b, int d) { }
            public void afterTextChanged(Editable s) { historyQuery = s.toString(); renderHistoryList(); }
        });
        search.addView(q, Ui.weight(1));
        c.addView(search);

        historyList = ui.vbox();
        c.addView(historyList);
        renderHistoryList();
    }

    private void renderHistoryList() {
        if (historyList == null) return;
        historyList.removeAllViews();
        JSONArray h = store.history();
        String q = historyQuery.trim().toLowerCase(Locale.ROOT);
        String currentDay = null;
        LinearLayout group = null;
        int shown = 0;
        for (int i = 0; i < h.length() && shown < 300; i++) {
            JSONObject o = h.optJSONObject(i);
            if (o == null) continue;
            String text = o.optString("text");
            if (!q.isEmpty() && !text.toLowerCase(Locale.ROOT).contains(q)) continue;
            long ts = o.optLong("t");
            String day = dayLabel(ts);
            if (!day.equals(currentDay)) {
                currentDay = day;
                historyList.addView(ui.overline(day));
                group = ui.listCard();
                historyList.addView(group);
            } else {
                group.addView(ui.divider(16));
            }
            group.addView(historyItem(i, o));
            shown++;
        }
        if (shown == 0) historyList.addView(empty(R.drawable.ic_search, "No matches", "Try a different word."));
    }

    private View historyItem(int index, JSONObject o) {
        final String text = o.optString("text");
        LinearLayout item = ui.vbox();
        item.setPadding(ui.dp(16), ui.dp(14), ui.dp(6), ui.dp(6));
        TextView body = ui.body(text);
        body.setMaxLines(4);
        body.setEllipsize(TextUtils.TruncateAt.END);
        body.setPadding(0, 0, ui.dp(10), 0);
        item.addView(body);
        LinearLayout meta = ui.hbox();
        String time = DateFormat.getTimeFormat(this).format(o.optLong("t"));
        String app = appLabel(o.optString("app"));
        meta.addView(ui.caption(app.isEmpty() ? time : time + "  ·  " + app), Ui.weight(1));
        meta.addView(ui.iconButton(R.drawable.ic_copy, ui.muted, v -> copy(text)));
        meta.addView(ui.iconButton(R.drawable.ic_delete, ui.muted, v -> { store.deleteHistory(index); renderMain(); }));
        item.addView(meta);
        item.setOnClickListener(v -> body.setMaxLines(body.getMaxLines() == 4 ? Integer.MAX_VALUE : 4));
        return item;
    }

    private String dayLabel(long ts) {
        if (DateUtils.isToday(ts)) return "Today";
        if (DateUtils.isToday(ts + DateUtils.DAY_IN_MILLIS)) return "Yesterday";
        Calendar c = Calendar.getInstance();
        int year = c.get(Calendar.YEAR);
        c.setTimeInMillis(ts);
        return DateFormat.format(c.get(Calendar.YEAR) == year ? "EEEE, d MMM" : "d MMM yyyy", c).toString();
    }

    private String appLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            String[] parts = pkg.split("\\.");
            String last = parts[parts.length - 1];
            return last.isEmpty() ? pkg : Character.toUpperCase(last.charAt(0)) + last.substring(1);
        }
    }

    private void confirmClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle("Clear all history?")
                .setMessage("This deletes every saved transcript on this device.")
                .setPositiveButton("Clear", (d, w) -> { store.clearHistory(); historyQuery = ""; renderMain(); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =====================================================================================
    // Settings
    // =====================================================================================

    private void buildSettings(LinearLayout c) {
        String key = store.apiKey();
        c.addView(ui.overline("Groq"));
        LinearLayout acct = ui.listCard();
        acct.addView(ui.row(R.drawable.ic_key, "API key",
                key.isEmpty() ? "Not set — required for dictation" : "Connected  ·  ••••" + key.substring(Math.max(0, key.length() - 4)),
                null, v -> editApiKey(this::renderMain)));
        acct.addView(ui.divider(68));
        acct.addView(ui.row(R.drawable.ic_bolt, "Test connection", testStatus == null ? "Check that your key works" : testStatus,
                null, v -> testKey()));
        c.addView(acct);

        c.addView(ui.overline("Dictation"));
        LinearLayout dict = ui.listCard();
        dict.addView(ui.row(R.drawable.ic_globe, "Language", label(LANG_KEYS, LANG_LABELS, store.language()), null,
                v -> choose("Language", LANG_KEYS, LANG_LABELS, store.language(), k -> { store.put("lang", k); renderMain(); })));
        dict.addView(ui.divider(68));
        dict.addView(ui.row(R.drawable.ic_mic, "Speech model", store.sttModel(), null,
                v -> editText("Speech model", "Groq Whisper model id.", store.sttModel(), "whisper-large-v3-turbo", s -> { store.put("stt", s); renderMain(); })));
        c.addView(dict);

        c.addView(ui.overline("AI cleanup"));
        LinearLayout ai = ui.listCard();
        ai.addView(ui.row(R.drawable.ic_sparkle, "Clean up text", "Remove filler words, fix punctuation and tone",
                ui.toggle(store.aiCleanup(), (b, on) -> store.put("ai", on)), null));
        ai.addView(ui.divider(68));
        ai.addView(ui.row(R.drawable.ic_tune, "Writing style", label(STYLE_KEYS, STYLE_LABELS, store.style()), null,
                v -> choose("Writing style", STYLE_KEYS, STYLE_LABELS, store.style(), k -> { store.put("style", k); renderMain(); })));
        ai.addView(ui.divider(68));
        ai.addView(ui.row(R.drawable.ic_bolt, "Cleanup model", store.llmModel(), null,
                v -> editText("Cleanup model", "Groq chat model id.", store.llmModel(), "llama-3.3-70b-versatile", s -> { store.put("llm", s); renderMain(); })));
        c.addView(ai);

        c.addView(ui.overline("Privacy"));
        LinearLayout priv = ui.listCard();
        priv.addView(ui.row(R.drawable.ic_history, "Save history", "Text only — audio is never stored",
                ui.toggle(store.keepHistory(), (b, on) -> store.put("hist", on)), null));
        priv.addView(ui.divider(68));
        priv.addView(ui.row(R.drawable.ic_delete, "Clear history", "Delete all saved transcripts", null, v -> confirmClearHistory()));
        c.addView(priv);

        c.addView(ui.overline("Keyboard"));
        LinearLayout kb = ui.listCard();
        kb.addView(ui.row(R.drawable.ic_keyboard, "Keyboard settings", keyboardOk() ? "FreeFlow Voice is enabled" : "FreeFlow Voice is not enabled",
                null, v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        kb.addView(ui.divider(68));
        kb.addView(ui.row(R.drawable.ic_globe, "Switch keyboard", "Pick the active keyboard", null, v -> imm().showInputMethodPicker()));
        c.addView(kb);

        String version = "1.0";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView foot = ui.caption("FreeFlow " + version + "  ·  Free & private  ·  Powered by Groq");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, ui.dp(28), 0, 0);
        c.addView(foot, new LinearLayout.LayoutParams(-1, -2));
    }

    private void testKey() {
        String k = store.apiKey();
        if (k.isEmpty()) { toast("Add your API key first"); return; }
        testStatus = "Testing…";
        renderMain();
        Executors.newSingleThreadExecutor().execute(() -> {
            String msg;
            try { msg = "✓ Working  ·  " + Groq.models(k).size() + " models available"; }
            catch (Exception e) { msg = "✕ " + e.getMessage(); }
            final String m = msg;
            main.post(() -> { testStatus = m; if (inMain && tab == 3) renderMain(); });
        });
    }

    // =====================================================================================
    // Dialogs
    // =====================================================================================

    private interface OnText { void done(String s); }

    private void editApiKey(Runnable after) {
        LinearLayout box = ui.vbox();
        EditText f = ui.field("gsk_…", store.apiKey(), false);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(f, new LinearLayout.LayoutParams(-1, -2));
        TextView link = ui.textButton("Get a free key at console.groq.com →", ui.accent,
                v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys"))));
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setPadding(0, 0, 0, 0);
        box.addView(link);
        dialog("Groq API key", "Stored encrypted on this device only.", box, () -> {
            store.setApiKey(f.getText().toString().trim());
            testStatus = null;
            after.run();
        });
    }

    private void editText(String title, String msg, String value, String def, OnText done) {
        EditText f = ui.field(def, value, false);
        dialog(title, msg, f, () -> {
            String s = f.getText().toString().trim();
            done.done(s.isEmpty() ? def : s);
        });
    }

    private void choose(String title, String[] keys, String[] labels, String current, OnText done) {
        int sel = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(current)) sel = i;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, sel, (d, which) -> { d.dismiss(); done.done(keys[which]); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void dialog(String title, String message, View content, Runnable onSave) {
        LinearLayout wrap = ui.vbox();
        wrap.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        wrap.addView(content, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setView(wrap)
                .setPositiveButton("Save", (x, w) -> onSave.run())
                .setNegativeButton("Cancel", null)
                .create();
        d.show();
    }

    private static String label(String[] keys, String[] labels, String key) {
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(key)) return labels[i];
        return key;
    }

    // =====================================================================================
    // Misc
    // =====================================================================================

    private InputMethodManager imm() { return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); }

    private void copy(String t) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("FreeFlow", t));
        if (Build.VERSION.SDK_INT < 33) toast("Copied");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Debug builds only: fill the app with sample data so CI can take realistic screenshots. */
    private void seedDemo() {
        store.put("onboarded", true);
        if (store.apiKey().isEmpty()) store.setApiKey("gsk_demo00000000000000000000demo");
        if (store.dictionary().isEmpty()) store.setDictionary(java.util.Arrays.asList("FreeFlow", "Kubernetes", "Sabarish", "Groq"));
        if (store.snippets().isEmpty()) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("my email", "hello@example.com");
            m.put("my address", "12 Lake View Road, Chennai 600001");
            m.put("calendar link", "https://cal.example.com/meet");
            store.setSnippets(m);
        }
        if (store.history().length() == 0) {
            store.addHistory("Can we push the design review to Thursday afternoon? I want to finish the onboarding flow first.", "com.slack", 6.2);
            store.addHistory("Hi Priya, thanks for the quick turnaround on the contract. I've reviewed it and everything looks good — let's sign this week.", "com.google.android.gm", 9.8);
            store.addHistory("Remember to buy milk, eggs and coffee on the way home.", "com.google.android.keep", 3.4);
            store.addHistory("Running 10 minutes late, start without me!", "com.whatsapp", 2.1);
        }
    }
}
