package com.freeflow.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FreeFlow voice keyboard.
 *  • Tap the mic → speak → tap again → cleaned text is typed into any app.
 *  • ✨ Edit: select text, tap ✨, then speak an instruction ("make it more polite").
 * Audio lives only in memory for one dictation and is wiped right after the request.
 */
public class FlowKeyboard extends InputMethodService {
    private static final int BG = 0xFF111827, KEY = 0xFF1F2937, ACCENT = 0xFF6366F1, REC = 0xFFEF4444;

    private final Recorder recorder = new Recorder();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;

    private TextView status, mic, edit;
    private boolean commandArmed, busy;
    private long startedAt;

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
    }

    @Override public View onCreateInputView() {
        Context c = this;
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int pad = dp(8);
        root.setPadding(pad, pad, pad, pad);

        status = new TextView(c);
        status.setTextColor(0xFF9CA3AF);
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, dp(6));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView sw = key("🌐", v -> switchKeyboard());
        sw.setOnLongClickListener(v -> { imm().showInputMethodPicker(); return true; });
        edit = key("✨", v -> toggleCommand());
        mic = key("🎙", v -> onMic());
        mic.setTextSize(30);
        TextView back = key("⌫", null);
        repeatOnHold(back, this::backspace);
        row.addView(sw, weight(1));
        row.addView(edit, weight(1));
        row.addView(mic, weight(2.4f, dp(76)));
        row.addView(back, weight(1));
        root.addView(row);

        LinearLayout row2 = new LinearLayout(c);
        row2.setPadding(0, dp(6), 0, 0);
        TextView comma = key(",", v -> commit(","));
        TextView space = key("space", v -> commit(" "));
        TextView dot = key(".", v -> commit("."));
        TextView enter = key("⏎", v -> enter());
        row2.addView(comma, weight(1));
        row2.addView(space, weight(4));
        row2.addView(dot, weight(1));
        row2.addView(enter, weight(1.4f));
        root.addView(row2);

        refresh();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        commandArmed = false;
        refresh();
    }

    @Override public void onFinishInputView(boolean finishing) {
        // Keyboard hidden mid-recording → discard the audio.
        if (recorder.isRecording()) { byte[] b = recorder.stop(); Arrays.fill(b, (byte) 0); }
        super.onFinishInputView(finishing);
    }

    @Override public void onDestroy() {
        if (recorder.isRecording()) recorder.stop();
        worker.shutdownNow();
        super.onDestroy();
    }

    // ---------------- dictation ----------------

    private void onMic() {
        if (busy) return;
        if (recorder.isRecording()) { finishRecording(); return; }
        if (store.apiKey().isEmpty()) { setStatus("Open the FreeFlow app and add your Groq key"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            setStatus("Open the FreeFlow app to allow the microphone");
            return;
        }
        if (!recorder.start(level -> main.post(() -> {
            if (mic != null) { float s = 1f + level * 0.25f; mic.setScaleX(s); mic.setScaleY(s); }
        }))) {
            setStatus("Microphone unavailable");
            return;
        }
        startedAt = System.currentTimeMillis();
        mic.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        refresh();
    }

    private void finishRecording() {
        final byte[] pcm = recorder.stop();
        mic.setScaleX(1); mic.setScaleY(1);
        final double seconds = (System.currentTimeMillis() - startedAt) / 1000.0;
        if (pcm.length < Recorder.RATE * 2 * 0.3) { Arrays.fill(pcm, (byte) 0); refresh(); return; }

        InputConnection ic = getCurrentInputConnection();
        final CharSequence selected = ic == null ? null : ic.getSelectedText(0);
        final CharSequence before = ic == null ? null : ic.getTextBeforeCursor(400, 0);
        final boolean command = commandArmed && !TextUtils.isEmpty(selected);
        final String pkg = getCurrentInputEditorInfo() == null ? null : getCurrentInputEditorInfo().packageName;

        busy = true;
        commandArmed = false;
        setStatus(command ? "Editing…" : "Transcribing…");
        refreshButtons();

        worker.execute(() -> {
            String result = null, error = null;
            byte[] wav = Recorder.toWav(pcm);
            Arrays.fill(pcm, (byte) 0);
            try {
                String key = store.apiKey();
                String raw = Groq.transcribe(key, store.sttModel(), wav, store.language(),
                        TextUtils.join(", ", store.dictionary()));
                Arrays.fill(wav, (byte) 0);
                wav = null;
                result = command ? Groq.chat(key, store.llmModel(), TextFormatter.COMMAND_SYSTEM,
                        "Instruction: " + raw + "\n\nText:\n" + selected) : format(raw, pkg, before);
            } catch (Exception e) {
                error = e.getMessage();
            } finally {
                if (wav != null) Arrays.fill(wav, (byte) 0);
            }
            final String out = result, err = error;
            main.post(() -> deliver(out, err, command, pkg, before, seconds));
        });
    }

    private String format(String raw, String pkg, CharSequence before) {
        String ruled = TextFormatter.ruleBased(raw, store.dictionary(), store.snippets());
        if (ruled.isEmpty() || TextFormatter.exactSnippet(raw, store.snippets()) != null) return ruled;
        if (!store.aiCleanup() || "verbatim".equals(store.style())) return ruled;
        try {
            String style = TextFormatter.styleFor(pkg, store.style());
            String cleaned = Groq.chat(store.apiKey(), store.llmModel(),
                    TextFormatter.cleanupSystemPrompt(style, store.dictionary()),
                    TextFormatter.cleanupUserPrompt(ruled, pkg, before));
            return cleaned.isEmpty() ? ruled : cleaned;
        } catch (Exception e) {
            return ruled; // LLM down → still type the rule-cleaned text
        }
    }

    private void deliver(String text, String error, boolean command, String pkg, CharSequence before, double seconds) {
        busy = false;
        if (error != null) { setStatus("⚠ " + error); refreshButtons(); return; }
        if (TextUtils.isEmpty(text)) { setStatus("Didn't catch that"); refreshButtons(); return; }
        String out = text;
        if (!command && before != null && before.length() > 0) {
            char last = before.charAt(before.length() - 1);
            if (!Character.isWhitespace(last) && "([{\"'".indexOf(last) < 0) out = " " + out;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(out, 1);
        store.addHistory(text, pkg, seconds);
        refresh();
    }

    // ---------------- keys ----------------

    private void toggleCommand() {
        InputConnection ic = getCurrentInputConnection();
        CharSequence sel = ic == null ? null : ic.getSelectedText(0);
        if (TextUtils.isEmpty(sel)) { setStatus("Select some text first, then tap ✨"); return; }
        commandArmed = !commandArmed;
        refresh();
    }

    private void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(s, 1);
    }

    private void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (!TextUtils.isEmpty(sel)) ic.commitText("", 1);
        else ic.deleteSurroundingText(1, 0);
    }

    private void enter() {
        EditorInfo info = getCurrentInputEditorInfo();
        int action = info == null ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean multiLine = info != null && (info.inputType & EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (!multiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            getCurrentInputConnection().performEditorAction(action);
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
    }

    private void switchKeyboard() {
        if (Build.VERSION.SDK_INT >= 28) {
            if (!switchToPreviousInputMethod()) imm().showInputMethodPicker();
        } else {
            imm().showInputMethodPicker();
        }
    }

    private InputMethodManager imm() { return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); }

    // ---------------- UI helpers ----------------

    private void refresh() {
        if (status == null) return;
        if (recorder.isRecording()) setStatus(commandArmed ? "Listening for your edit… tap to finish" : "Listening… tap to finish");
        else if (commandArmed) setStatus("✨ Speak an instruction for the selected text");
        else if (store.apiKey().isEmpty()) setStatus("Open the FreeFlow app and add your Groq key");
        else setStatus("Tap the mic and speak");
        refreshButtons();
    }

    private void refreshButtons() {
        if (mic == null) return;
        bg(mic, recorder.isRecording() ? REC : (busy ? 0xFF374151 : ACCENT));
        mic.setText(busy ? "…" : (recorder.isRecording() ? "■" : "🎙"));
        bg(edit, commandArmed ? ACCENT : KEY);
    }

    private void setStatus(String s) { if (status != null) status.setText(s); }

    private TextView key(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(50));
        bg(t, KEY);
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void repeatOnHold(View v, Runnable action) {
        final Runnable[] loop = new Runnable[1];
        loop[0] = () -> { action.run(); main.postDelayed(loop[0], 60); };
        v.setOnTouchListener((view, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                action.run();
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                main.postDelayed(loop[0], 400);
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                main.removeCallbacks(loop[0]);
            }
            return true;
        });
    }

    private void bg(View v, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(12));
        v.setBackground(g);
    }

    private LinearLayout.LayoutParams weight(float w) { return weight(w, dp(50)); }

    private LinearLayout.LayoutParams weight(float w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, w);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
