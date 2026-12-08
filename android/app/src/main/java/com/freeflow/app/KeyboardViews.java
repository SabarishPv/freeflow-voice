package com.freeflow.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Custom-drawn keyboard widgets (cheaper and smaller than images or animation libraries). */
final class KeyboardViews {

    /** Big round mic button: idle → recording (pulsing halo driven by mic level) → busy (spinner). */
    static final class MicButton extends View {
        static final int IDLE = 0, RECORDING = 1, BUSY = 2;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final Drawable mic, stop;
        private int state = IDLE;
        private float level, shown;
        private final int accent, rec, busyColor;
        private long t0 = System.currentTimeMillis();

        MicButton(Context c, int accent, int rec, int busyColor) {
            super(c);
            this.accent = accent; this.rec = rec; this.busyColor = busyColor;
            mic = c.getDrawable(R.drawable.ic_mic).mutate();
            stop = c.getDrawable(R.drawable.ic_stop).mutate();
            mic.setTint(0xFFFFFFFF);
            stop.setTint(0xFFFFFFFF);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(0xFFFFFFFF);
            setContentDescription("Dictate");
        }

        void setState(int s) { state = s; t0 = System.currentTimeMillis(); invalidate(); }
        int state() { return state; }
        void setLevel(float l) { level = l; if (state == RECORDING) invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.78f;
            int color = state == RECORDING ? rec : state == BUSY ? busyColor : accent;

            if (state == RECORDING) {
                shown += (level - shown) * 0.35f;
                float breathe = (float) (0.5 + 0.5 * Math.sin((System.currentTimeMillis() - t0) / 260.0));
                float hr = r * (1.06f + 0.22f * Math.max(shown, breathe * 0.25f));
                halo.setColor((color & 0x00FFFFFF) | 0x33000000);
                c.drawCircle(cx, cy, hr, halo);
                postInvalidateOnAnimation();
            }
            fill.setColor(color);
            c.drawCircle(cx, cy, r, fill);

            if (state == BUSY) {
                float sw = r * 0.12f;
                arc.setStrokeWidth(sw);
                float ar = r * 0.48f;
                oval.set(cx - ar, cy - ar, cx + ar, cy + ar);
                float rot = ((System.currentTimeMillis() - t0) % 900) / 900f * 360f;
                c.drawArc(oval, rot, 270, false, arc);
                postInvalidateOnAnimation();
            } else {
                Drawable d = state == RECORDING ? stop : mic;
                int s = Math.round(r * 0.9f);
                d.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f), Math.round(cy + s / 2f));
                d.draw(c);
            }
        }
    }

    /** Scrolling bar waveform of recent mic levels. */
    static final class WaveView extends View {
        private static final int N = 36;
        private final float[] levels = new float[N];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private int head;

        WaveView(Context c, int color) { super(c); p.setColor(color); }

        void push(float l) { levels[head] = l; head = (head + 1) % N; invalidate(); }
        void clear() { java.util.Arrays.fill(levels, 0); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float slot = w / N, bw = slot * 0.5f, mid = h / 2f;
            for (int i = 0; i < N; i++) {
                float l = levels[(head + i) % N];
                float fade = 0.35f + 0.65f * (i / (float) (N - 1));
                float bh = Math.max(bw, h * Math.min(1f, l) * 0.95f);
                p.setAlpha(Math.round(255 * fade));
                float x = i * slot + (slot - bw) / 2f;
                bar.set(x, mid - bh / 2f, x + bw, mid + bh / 2f);
                c.drawRoundRect(bar, bw / 2f, bw / 2f, p);
            }
        }
    }
}
