package com.freeflow.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Tiny design system: colours (light/dark), type scale and reusable components. No libraries. */
final class Ui {
    final Context c;
    final boolean dark;
    final int bg, surface, surface2, text, muted, border, accent, accentSoft, onAccent, success, successSoft, danger, warn, warnSoft;

    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    Ui(Context c) {
        this.c = c;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            bg = 0xFF0B0D12; surface = 0xFF151821; surface2 = 0xFF1D212C; text = 0xFFF1F5F9; muted = 0xFF94A3B8;
            border = 0xFF262B36; accent = 0xFF8B8BFF; accentSoft = 0xFF22254A; onAccent = 0xFF0B0D12;
            success = 0xFF34D399; successSoft = 0xFF0F2E25; danger = 0xFFF87171; warn = 0xFFFBBF24; warnSoft = 0xFF332A10;
        } else {
            bg = 0xFFF6F7FB; surface = 0xFFFFFFFF; surface2 = 0xFFF1F3F8; text = 0xFF0F172A; muted = 0xFF64748B;
            border = 0xFFE6E8EF; accent = 0xFF5B5BF0; accentSoft = 0xFFEEEEFF; onAccent = 0xFFFFFFFF;
            success = 0xFF16A34A; successSoft = 0xFFE7F7EE; danger = 0xFFDC2626; warn = 0xFFB45309; warnSoft = 0xFFFFF4DC;
        }
    }

    int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    // ---------- text ----------
    TextView text(CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setLineSpacing(0, 1.15f);
        return t;
    }
    TextView display(String s) { TextView t = text(s, 30, text, BOLD); t.setLetterSpacing(-0.02f); return t; }
    TextView title(String s) { return text(s, 20, text, BOLD); }
    TextView heading(String s) { return text(s, 16, text, MEDIUM); }
    TextView body(CharSequence s) { return text(s, 15, text, Typeface.DEFAULT); }
    TextView secondary(CharSequence s) { return text(s, 14, muted, Typeface.DEFAULT); }
    TextView caption(CharSequence s) { return text(s, 12.5f, muted, Typeface.DEFAULT); }
    TextView overline(String s) {
        TextView t = text(s.toUpperCase(), 12, muted, MEDIUM);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        return t;
    }

    // ---------- shapes ----------
    GradientDrawable shape(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
    GradientDrawable shape(int color, float radiusDp, int stroke) {
        GradientDrawable g = shape(color, radiusDp);
        g.setStroke(dp(1), stroke);
        return g;
    }
    GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }
    Drawable ripple(Drawable content, float radiusDp) {
        int rc = dark ? 0x33FFFFFF : 0x1A0F172A;
        return new RippleDrawable(ColorStateList.valueOf(rc), content, shape(0xFFFFFFFF, radiusDp));
    }
    void clickable(View v, float radiusDp, View.OnClickListener l) {
        Drawable bgd = v.getBackground();
        v.setBackground(ripple(bgd != null ? bgd : shape(0x00000000, radiusDp), radiusDp));
        v.setOnClickListener(l);
        v.setClickable(true);
    }

    // ---------- icons ----------
    ImageView icon(int res, int color, int sizeDp) {
        ImageView i = new ImageView(c);
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        i.setImageDrawable(d);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return i;
    }
    /** Icon inside a soft rounded square. */
    FrameLayout badge(int res, int fg, int bgColor, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(shape(bgColor, sizeDp * 0.32f));
        ImageView i = icon(res, fg, Math.round(sizeDp * 0.5f));
        f.addView(i, new FrameLayout.LayoutParams(dp(sizeDp * 0.5f), dp(sizeDp * 0.5f), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return f;
    }

    // ---------- containers ----------
    LinearLayout vbox() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout hbox() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    LinearLayout card() {
        LinearLayout l = vbox();
        l.setBackground(shape(surface, 20, border));
        l.setPadding(dp(18), dp(18), dp(18), dp(18));
        return l;
    }
    /** Card with no inner padding, for lists of rows. */
    LinearLayout listCard() {
        LinearLayout l = vbox();
        l.setBackground(shape(surface, 20, border));
        l.setPadding(0, dp(4), 0, dp(4));
        l.setClipToOutline(true);
        return l;
    }
    View divider(int insetStartDp) {
        View v = new View(c);
        v.setBackgroundColor(border);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.8f)));
        lp.setMarginStart(dp(insetStartDp));
        v.setLayoutParams(lp);
        return v;
    }
    View space(int dpH) { View v = new View(c); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(dpH))); return v; }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    LinearLayout.LayoutParams lpMargins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }
    static LinearLayout.LayoutParams weight(float w) { return new LinearLayout.LayoutParams(0, -2, w); }

    // ---------- buttons ----------
    TextView primaryButton(String label, View.OnClickListener l) {
        TextView b = text(label, 16, onAccent, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(54));
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setBackground(shape(accent, 16));
        clickable(b, 16, l);
        return b;
    }
    TextView tonalButton(String label, View.OnClickListener l) {
        TextView b = text(label, 15, accent, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(shape(accentSoft, 14));
        clickable(b, 14, l);
        return b;
    }
    TextView textButton(String label, int color, View.OnClickListener l) {
        TextView b = text(label, 15, color, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setPadding(dp(14), 0, dp(14), 0);
        clickable(b, 12, l);
        return b;
    }
    ImageView iconButton(int res, int color, View.OnClickListener l) {
        ImageView i = icon(res, color, 20);
        i.setPadding(dp(10), dp(10), dp(10), dp(10));
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        i.setBackground(ripple(shape(0x00000000, 20), 20));
        i.setOnClickListener(l);
        return i;
    }
    TextView chip(String label, int fg, int bgColor) {
        TextView t = text(label, 12.5f, fg, MEDIUM);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(shape(bgColor, 100));
        return t;
    }

    // ---------- inputs ----------
    EditText field(String hint, String value, boolean multiLine) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(text);
        e.setHintTextColor(muted);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setBackground(shape(surface2, 14, border));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (multiLine) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(3);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        return e;
    }

    Switch toggle(boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(c);
        s.setChecked(on);
        s.setOnCheckedChangeListener(l);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{accent, dark ? 0xFF94A3B8 : 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(states, new int[]{(accent & 0x00FFFFFF) | 0x66000000, dark ? 0xFF334155 : 0xFFCBD5E1}));
        return s;
    }

    /** A settings-style row: icon · title/subtitle · trailing view (or chevron). */
    LinearLayout row(int iconRes, String title, CharSequence subtitle, View trailing, View.OnClickListener l) {
        LinearLayout r = hbox();
        r.setPadding(dp(16), dp(12), dp(12), dp(12));
        r.setMinimumHeight(dp(64));
        if (iconRes != 0) {
            FrameLayout b = badge(iconRes, accent, accentSoft, 38);
            ((LinearLayout.LayoutParams) b.getLayoutParams()).setMarginEnd(dp(14));
            r.addView(b);
        }
        LinearLayout texts = vbox();
        texts.addView(text(title, 15.5f, text, MEDIUM));
        if (subtitle != null && subtitle.length() > 0) {
            TextView s = caption(subtitle);
            s.setMaxLines(2);
            s.setEllipsize(TextUtils.TruncateAt.END);
            s.setPadding(0, dp(2), 0, 0);
            texts.addView(s);
        }
        r.addView(texts, weight(1));
        if (trailing != null) r.addView(trailing);
        else if (l != null) r.addView(icon(R.drawable.ic_chevron, muted, 20));
        if (l != null) clickable(r, 0, l);
        return r;
    }

    void matchWidth(View v) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p == null) v.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        else p.width = -1;
    }
}
