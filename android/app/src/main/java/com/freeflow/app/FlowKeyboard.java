package com.freeflow.app;

import android.annotation.SuppressLint;
import android.graphics.Insets;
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
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FreeFlow Voice keyboard.
 *  • Tap the mic → speak → tap again → cleaned text is typed into any app.
 *  • Select text, tap ✨, speak an instruction → the selection is rewritten.
 * Audio lives only in memory for one dictation and is wiped right after the request.
 */
public class FlowKeyboard extends InputMethodService {
    private static final int REC = 0xFFEF4444;

    private final Recorder recorder = new Recorder();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private Ui ui;

    private int kbBg, keyBg, keyFg;
    private TextView status;
    private KeyboardViews.MicButton mic;
    private KeyboardViews.WaveView wave;
    private FrameLayout sparkle;
    private ImageView sparkleIcon;
    private boolean commandArmed, busy;
    private long startedAt;
    private boolean statusIsError;

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
    }

    @Override public View onCreateInputView() {
        ui = new Ui(this);
        kbBg = ui.dark ? 0xFF111318 : 0xFFE9EBF1;
        keyBg = ui.dark ? 0xFF2A2E38 : 0xFFFFFFFF;
        keyFg = ui.dark ? 0xFFE5E7EB : 0xFF1F2937;

        LinearLayout root = ui.vbox();
        root.setBackgroundColor(kbBg);
        root.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(8));
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int bottom = Build.VERSION.SDK_INT >= 30
                    ? ins.getInsets(WindowInsets.Type.navigationBars()).bottom
                    : ins.getSystemWindowInsetBottom();
            v.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(8) + bottom);
            return ins;
        });

        // Status line / waveform (same slot)
        FrameLayout top = new FrameLayout(this);
        status = ui.text("", 13.5f, ui.muted, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(status, new FrameLayout.LayoutParams(-1, -1));
        wave = new KeyboardViews.WaveView(this, ui.dark ? 0xFFFCA5A5 : REC);
        wave.setVisibility(View.GONE);
        top.addView(wave, new FrameLayout.LayoutParams(ui.dp(180), -1, Gravity.CENTER));
        root.addView(top, new LinearLayout.LayoutParams(-1, ui.dp(26)));

        // Main row: 🌐 ✨  [ MIC ]  ⌫ ⏎
        LinearLayout row = ui.hbox();
        row.setPadding(0, ui.dp(8), 0, ui.dp(8));
        FrameLayout globe = iconKey(R.drawable.ic_globe, v -> switchKeyboard());
        globe.setOnLongClickListener(v -> { imm().showInputMethodPicker(); return true; });
        globe.setContentDescription("Switch keyboard");
        sparkle = iconKey(R.drawable.ic_sparkle, v -> toggleCommand());
        sparkle.setContentDescription("Edit selection by voice");
        sparkleIcon = (ImageView) sparkle.getChildAt(0);
        FrameLayout back = iconKey(R.drawable.ic_backspace, null);
        back.setContentDescription("Delete");
        repeatOnHold(back, this::backspace);
        FrameLayout enter = iconKey(R.drawable.ic_enter, v -> enter());
        enter.setContentDescription("Enter");

        mic = new KeyboardViews.MicButton(this, ui.accent == 0xFF8B8BFF ? 0xFF6D6DF5 : ui.accent, REC, 0xFF64748B);
        mic.setOnClickListener(v -> onMic());

        row.addView(globe, keyLp(1, 52));
        row.addView(sparkle, keyLp(1, 52));
        row.addView(mic, new LinearLayout.LayoutParams(0, ui.dp(84), 1.6f));
        row.addView(back, keyLp(1, 52));
        row.addView(enter, keyLp(1, 52));
        root.addView(row);

        // Bottom row: , [space] . ?
        LinearLayout row2 = ui.hbox();
        row2.addView(charKey(",", ","), keyLp(1, 46));
        TextView space = charKey("FreeFlow", " ");
        space.setTextColor(ui.muted);
        space.setTextSize(13);
        row2.addView(space, keyLp(4.2f, 46));
        row2.addView(charKey(".", "."), keyLp(1, 46));
        row2.addView(charKey("?", "?"), keyLp(1, 46));
        root.addView(row2);

        refresh();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        commandArmed = false;
        statusIsError = false;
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
        if (store.apiKey().isEmpty()) { error("Add your Groq key in the FreeFlow app"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            error("Allow the microphone in the FreeFlow app");
            return;
        }
        if (!recorder.start(level -> main.post(() -> { mic.setLevel(level); wave.push(level); }))) {
            error("Microphone unavailable");
            return;
        }
        startedAt = System.currentTimeMillis();
        statusIsError = false;
        mic.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        refresh();
    }

    private void finishRecording() {
        final byte[] pcm = recorder.stop();
        mic.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        final double seconds = (System.currentTimeMillis() - startedAt) / 1000.0;
        if (pcm.length < Recorder.RATE * 2 * 0.3) { Arrays.fill(pcm, (byte) 0); refresh(); return; }

        InputConnection ic = getCurrentInputConnection();
        final CharSequence selected = ic == null ? null : ic.getSelectedText(0);
        final CharSequence before = ic == null ? null : ic.getTextBeforeCursor(400, 0);
        final boolean command = commandArmed && !TextUtils.isEmpty(selected);
        final String pkg = getCurrentInputEditorInfo() == null ? null : getCurrentInputEditorInfo().packageName;

        busy = true;
        commandArmed = false;
        refresh();
        setStatus(command ? "Rewriting…" : "Transcribing…", ui.muted);

        worker.execute(() -> {
            String result = null, err = null;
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
                err = e.getMessage();
            } finally {
                if (wav != null) Arrays.fill(wav, (byte) 0);
            }
            final String out = result, error = err;
            main.post(() -> deliver(out, error, command, pkg, before, seconds));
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

    private void deliver(String text, String err, boolean command, String pkg, CharSequence before, double seconds) {
        busy = false;
        if (err != null) { error(err); return; }
        if (TextUtils.isEmpty(text)) { error("Didn't catch that — try again"); return; }
        String out = text;
        if (!command && before != null && before.length() > 0) {
            char last = before.charAt(before.length() - 1);
            if (!Character.isWhitespace(last) && "([{\"'".indexOf(last) < 0) out = " " + out;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(out, 1);
        store.addHistory(text, pkg, seconds);
        statusIsError = false;
        refresh();
    }

    // ---------------- keys ----------------

    private void toggleCommand() {
        InputConnection ic = getCurrentInputConnection();
        CharSequence sel = ic == null ? null : ic.getSelectedText(0);
        if (TextUtils.isEmpty(sel)) { error("Select some text first, then tap ✨"); return; }
        commandArmed = !commandArmed;
        statusIsError = false;
        refresh();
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
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int action = info == null ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean multiLine = info != null && (info.inputType & EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (!multiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            ic.performEditorAction(action);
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

    // ---------------- state → UI ----------------

    private void refresh() {
        if (mic == null) return;
        boolean rec = recorder.isRecording();
        mic.setState(busy ? KeyboardViews.MicButton.BUSY : rec ? KeyboardViews.MicButton.RECORDING : KeyboardViews.MicButton.IDLE);
        wave.setVisibility(rec ? View.VISIBLE : View.GONE);
        status.setVisibility(rec ? View.INVISIBLE : View.VISIBLE);
        if (!rec) wave.clear();

        sparkle.setBackground(keyShape(commandArmed ? ui.accent : keyBg));
        sparkleIcon.getDrawable().setTint(commandArmed ? 0xFFFFFFFF : keyFg);

        if (statusIsError || busy) return;
        if (commandArmed) setStatus("✨ Tap the mic and say how to change the selection", ui.accent);
        else if (store.apiKey().isEmpty()) setStatus("Open FreeFlow to add your Groq key", ui.muted);
        else setStatus("Tap to speak", ui.muted);
    }

    private void error(String msg) {
        statusIsError = true;
        refresh();
        setStatus(msg, ui.danger);
        main.removeCallbacks(clearError);
        main.postDelayed(clearError, 4000);
    }

    private final Runnable clearError = () -> { statusIsError = false; refresh(); };

    private void setStatus(String s, int color) {
        if (status == null) return;
        status.setText(s);
        status.setTextColor(color);
    }

    // ---------------- key widgets ----------------

    private GradientDrawable keyShape(int color) {
        GradientDrawable g = ui.shape(color, 12);
        return g;
    }

    private FrameLayout iconKey(int icon, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(keyShape(keyBg));
        f.setElevation(ui.dark ? 0 : ui.dp(1));
        ImageView i = ui.icon(icon, keyFg, 22);
        f.addView(i, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
        if (l != null) {
            f.setForeground(ui.ripple(null, 12));
            f.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); l.onClick(v); });
        }
        return f;
    }

    private TextView charKey(String label, String commit) {
        TextView t = ui.text(label, 20, keyFg, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setBackground(keyShape(keyBg));
        t.setElevation(ui.dark ? 0 : ui.dp(1));
        t.setForeground(ui.ripple(null, 12));
        t.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(commit, 1);
        });
        return t;
    }

    private LinearLayout.LayoutParams keyLp(float weight, int heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(heightDp), weight);
        lp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        return lp;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void repeatOnHold(View v, Runnable action) {
        final Runnable[] loop = new Runnable[1];
        loop[0] = () -> { action.run(); main.postDelayed(loop[0], 60); };
        v.setOnTouchListener((view, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                action.run();
                view.setPressed(true);
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                main.postDelayed(loop[0], 400);
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                view.setPressed(false);
                main.removeCallbacks(loop[0]);
            }
            return true;
        });
    }
}
