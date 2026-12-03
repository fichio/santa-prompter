package com.salazar.prompter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/** Desenha o texto rolando e a guia de olhar. */
public class PrompterView extends View {

    public interface Listener {
        void onTap();

        void onUserScrolled();

        void onLayoutChanged();
    }

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint();
    private final Path tri = new Path();
    private SpannableString text = new SpannableString("");
    private ForegroundColorSpan readSpan;
    private StaticLayout layout;
    private float scroll;
    private int bg = 0xFF000000, fg = 0xFFFFFFFF;
    private float eyeFrac = 0.3f;
    private boolean showEye = true;
    private float marginFrac = 0.08f;
    private boolean center;
    private float spacing = 1.3f;
    private boolean dimRead = true;
    private int readUpTo = 0;
    private boolean dragging;
    private Listener listener;
    private final GestureDetector gestures;

    public PrompterView(Context c) {
        super(c);
        guidePaint.setColor(Ui.ACCENT);
        guidePaint.setStyle(Paint.Style.FILL);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                dragging = true;
                setScroll(scroll + dy);
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (listener != null) listener.onTap();
                return true;
            }
        });
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setText(String t) {
        text = new SpannableString(t == null ? "" : t);
        readSpan = null;
        readUpTo = 0;
        scroll = 0;
        rebuild(false);
    }

    void apply(Settings s) {
        paint.setTypeface(s.typeface());
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, s.textSizeSp, getResources().getDisplayMetrics()));
        fg = Settings.COLOR_FG[s.colorPreset];
        bg = Settings.COLOR_BG[s.colorPreset];
        paint.setColor(fg);
        eyeFrac = s.eyeLinePct / 100f;
        showEye = s.eyeLine;
        marginFrac = s.marginPct / 100f;
        center = s.center;
        spacing = s.lineSpacingPct / 100f;
        dimRead = s.dimRead;
        readSpan = null;
        for (ForegroundColorSpan sp : text.getSpans(0, text.length(), ForegroundColorSpan.class)) text.removeSpan(sp);
        rebuild(true);
        setReadUpTo(readUpTo);
    }

    private void rebuild(boolean keepPosition) {
        int keepChar = keepPosition && layout != null ? charAtScroll(scroll) : -1;
        if (getWidth() == 0) {
            layout = null;
            invalidate();
            return;
        }
        int w = Math.max(50, Math.round(getWidth() * (1f - 2f * marginFrac)));
        layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, w)
                .setAlignment(center ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, spacing)
                .setIncludePad(false)
                .build();
        if (keepChar >= 0) scroll = scrollForChar(keepChar);
        scroll = clamp(scroll);
        invalidate();
        if (listener != null) listener.onLayoutChanged();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuild(true);
    }

    public float getScroll() {
        return scroll;
    }

    public void setScroll(float s) {
        float c = clamp(s);
        if (c != scroll) {
            scroll = c;
            invalidate();
        }
    }

    private float clamp(float s) {
        return Math.max(0f, Math.min(getMaxScroll(), s));
    }

    public float getMaxScroll() {
        if (layout == null) return 0f;
        return Math.max(0f, layout.getHeight() - lineHeight());
    }

    public float lineHeight() {
        if (layout != null && layout.getLineCount() > 0) return layout.getLineBottom(0) - layout.getLineTop(0);
        return paint.getFontSpacing() * spacing;
    }

    public float scrollForChar(int offset) {
        if (layout == null) return 0f;
        offset = Math.max(0, Math.min(text.length(), offset));
        return layout.getLineTop(layout.getLineForOffset(offset));
    }

    public int charAtScroll(float s) {
        if (layout == null) return 0;
        int line = layout.getLineForVertical(Math.round(s + 1));
        return layout.getLineStart(line);
    }

    public int textLength() {
        return text.length();
    }

    /** Escurece o texto que já foi lido (até o caractere informado). */
    public void setReadUpTo(int offset) {
        offset = Math.max(0, Math.min(text.length(), offset));
        readUpTo = offset;
        if (!dimRead || offset == 0) {
            if (readSpan != null) {
                text.removeSpan(readSpan);
                readSpan = null;
                invalidate();
            }
            return;
        }
        if (readSpan == null) readSpan = new ForegroundColorSpan((fg & 0x00FFFFFF) | 0x59000000);
        if (text.getSpanStart(readSpan) == 0 && text.getSpanEnd(readSpan) == offset) return;
        text.setSpan(readSpan, 0, offset, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        invalidate();
    }

    public float eyeY() {
        return getHeight() * eyeFrac;
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(bg);
        float eye = eyeY();
        float lh = lineHeight();
        if (showEye) {
            bandPaint.setColor((Ui.ACCENT & 0x00FFFFFF) | 0x26000000);
            c.drawRect(0, eye - lh * 0.08f, getWidth(), eye + lh * 1.0f, bandPaint);
        }
        if (layout != null) {
            c.save();
            c.translate(getWidth() * marginFrac, eye - scroll);
            layout.draw(c);
            c.restore();
        }
        if (showEye) {
            float cy = eye + lh * 0.45f;
            float sz = Math.max(Ui.dp(getContext(), 10), Math.min(lh * 0.35f, Ui.dp(getContext(), 22)));
            float m = Ui.dp(getContext(), 2);
            tri.reset();
            tri.moveTo(m, cy - sz);
            tri.lineTo(m + sz * 1.2f, cy);
            tri.lineTo(m, cy + sz);
            tri.close();
            float r = getWidth() - m;
            tri.moveTo(r, cy - sz);
            tri.lineTo(r - sz * 1.2f, cy);
            tri.lineTo(r, cy + sz);
            tri.close();
            c.drawPath(tri, guidePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        gestures.onTouchEvent(e);
        int a = e.getActionMasked();
        if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && dragging) {
            dragging = false;
            if (listener != null) listener.onUserScrolled();
        }
        return true;
    }

    public boolean isDragging() {
        return dragging;
    }
}
