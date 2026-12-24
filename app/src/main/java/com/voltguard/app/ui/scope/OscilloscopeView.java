package com.voltguard.app.ui.scope;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.voltguard.app.R;

/**
 * Hardware-accelerated 60fps Canvas oscilloscope plotting up to 4 battery telemetry channels
 * (Power W, Current mA, Voltage V, Heating rate C/min) with pinch-zoom and touch scrub crosshair.
 *
 * <p>Strictly zero object allocations inside {@code onDraw()} and {@code Choreographer} ticks.
 */
public final class OscilloscopeView extends View {
    public interface ScrubListener {
        void onScrubChanged(boolean scrubbing);
    }

    public static final int CHANNEL_POWER = 1;
    public static final int CHANNEL_CURRENT = 1 << 1;
    public static final int CHANNEL_VOLTAGE = 1 << 2;
    public static final int CHANNEL_SLOPE = 1 << 3;

    private static final int MAX_PLOT_POINTS = 512;
    private static final float MIN_WINDOW_SEC = 15.0f;
    private static final float MAX_PINCH_WINDOW_SEC = 3600.0f;
    private static final float THERMAL_WATCH_SLOPE = 0.8f;

    // Pre-allocated Paints & geometry (zero GC in onDraw!)
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint refLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tracePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint areaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crosshairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calloutBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calloutBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calloutTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path tracePath = new Path();
    private final Path areaPath = new Path();
    private final RectF calloutRect = new RectF();
    private final StringBuilder textBuf = new StringBuilder(64);

    // Reusable primitive slice copied from ring buffer each frame.
    private final TelemetryRingBuffer.WindowSlice slice =
            new TelemetryRingBuffer.WindowSlice(MAX_PLOT_POINTS);

    // Colors resolved once from theme tokens.
    private int colorSurface;
    private int colorHairline;
    private int colorMuted;
    private int colorPrimary;
    private int colorPower;
    private int colorCurrent;
    private int colorVoltage;
    private int colorSlope;
    private int colorWarn;

    // Dimensions in px.
    private float dp;
    private float padLeft;
    private float padRight;
    private float padTop;
    private float padBottom;
    private float plotLeft;
    private float plotTop;
    private float plotRight;
    private float plotBottom;
    private float plotW;
    private float plotH;

    // State.
    private TelemetryRingBuffer buffer;
    private int activeChannels = CHANNEL_POWER | CHANNEL_CURRENT;
    /** Window span in seconds; <= 0 means full session. */
    private float windowSeconds = 120.0f;
    private boolean liveMode = true;
    private boolean scrubbing = false;
    private float scrubX = 0f;
    private long frozenAnchorNanos = 0L;
    private boolean frameLoopActive = false;
    private ScrubListener scrubListener;

    private final ScaleGestureDetector scaleDetector;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!frameLoopActive) {
                return;
            }
            invalidate();
            if (liveMode && buffer != null) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                frameLoopActive = false;
            }
        }
    };

    public OscilloscopeView(Context context) {
        this(context, null);
    }

    public OscilloscopeView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public OscilloscopeView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        dp = context.getResources().getDisplayMetrics().density;
        float textPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 10.5f, context.getResources().getDisplayMetrics());

        padLeft = 46f * dp;
        padRight = 10f * dp;
        padTop = 14f * dp;
        padBottom = 22f * dp;

        resolveColors(context);

        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(colorSurface);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(1f * dp);
        gridPaint.setColor(colorHairline);

        refLinePaint.setStyle(Paint.Style.STROKE);
        refLinePaint.setStrokeWidth(1f * dp);
        refLinePaint.setColor(colorWarn);
        refLinePaint.setPathEffect(new DashPathEffect(new float[]{4f * dp, 4f * dp}, 0f));

        axisTextPaint.setColor(colorMuted);
        axisTextPaint.setTextSize(textPx);
        axisTextPaint.setTypeface(Typeface.MONOSPACE);

        tracePaint.setStyle(Paint.Style.STROKE);
        tracePaint.setStrokeWidth(2.0f * dp);
        tracePaint.setStrokeCap(Paint.Cap.ROUND);
        tracePaint.setStrokeJoin(Paint.Join.ROUND);

        areaPaint.setStyle(Paint.Style.FILL);

        dotPaint.setStyle(Paint.Style.FILL);

        crosshairPaint.setStyle(Paint.Style.STROKE);
        crosshairPaint.setStrokeWidth(1f * dp);
        crosshairPaint.setColor(colorMuted);
        crosshairPaint.setPathEffect(new DashPathEffect(new float[]{3f * dp, 3f * dp}, 0f));

        calloutBgPaint.setStyle(Paint.Style.FILL);
        calloutBgPaint.setColor(colorSurface);

        calloutBorderPaint.setStyle(Paint.Style.STROKE);
        calloutBorderPaint.setStrokeWidth(1f * dp);
        calloutBorderPaint.setColor(colorHairline);

        calloutTextPaint.setColor(colorPrimary);
        calloutTextPaint.setTextSize(textPx);
        calloutTextPaint.setTypeface(Typeface.MONOSPACE);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float base = windowSeconds <= 0f ? 300f : windowSeconds;
                float next = base / Math.max(0.5f, Math.min(2.0f, detector.getScaleFactor()));
                windowSeconds = Math.max(MIN_WINDOW_SEC, Math.min(MAX_PINCH_WINDOW_SEC, next));
                invalidate();
                return true;
            }
        });
    }

    private void resolveColors(Context context) {
        colorSurface = ContextCompat.getColor(context, R.color.vg_surface);
        colorHairline = ContextCompat.getColor(context, R.color.vg_hairline);
        colorMuted = ContextCompat.getColor(context, R.color.vg_text_muted);
        colorPrimary = ContextCompat.getColor(context, R.color.vg_text_primary);
        colorPower = ContextCompat.getColor(context, R.color.vg_ch_power);
        colorCurrent = ContextCompat.getColor(context, R.color.vg_ch_current);
        colorVoltage = ContextCompat.getColor(context, R.color.vg_ch_voltage);
        colorSlope = ContextCompat.getColor(context, R.color.vg_ch_slope);
        colorWarn = ContextCompat.getColor(context, R.color.vg_warn);
    }

    public void attachBuffer(TelemetryRingBuffer ringBuffer) {
        this.buffer = ringBuffer;
        syncFrameLoop();
    }

    public void setScrubListener(@Nullable ScrubListener listener) {
        this.scrubListener = listener;
    }

    public void setActiveChannels(int channelMask) {
        this.activeChannels = channelMask == 0 ? CHANNEL_POWER : channelMask;
        invalidate();
    }

    public int getActiveChannels() {
        return activeChannels;
    }

    public void setWindowSeconds(float seconds) {
        this.windowSeconds = seconds;
        invalidate();
    }

    public void setLiveMode(boolean live) {
        if (this.liveMode == live) {
            return;
        }
        this.liveMode = live;
        if (live) {
            scrubbing = false;
            frozenAnchorNanos = 0L;
            if (scrubListener != null) {
                scrubListener.onScrubChanged(false);
            }
        } else if (buffer != null) {
            frozenAnchorNanos = buffer.getLatestElapsedNanos();
        }
        syncFrameLoop();
        invalidate();
    }

    public void resumeRendering() {
        syncFrameLoop();
    }

    public void pauseRendering() {
        stopFrameLoop();
    }

    private void syncFrameLoop() {
        if (isAttachedToWindow() && liveMode && buffer != null && getVisibility() == VISIBLE) {
            if (!frameLoopActive) {
                frameLoopActive = true;
                Choreographer.getInstance().postFrameCallback(frameCallback);
            }
        } else {
            stopFrameLoop();
        }
    }

    private void stopFrameLoop() {
        if (frameLoopActive) {
            frameLoopActive = false;
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncFrameLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFrameLoop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            syncFrameLoop();
        } else {
            stopFrameLoop();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        plotLeft = padLeft;
        plotTop = padTop;
        plotRight = w - padRight;
        plotBottom = h - padBottom;
        plotW = Math.max(1f, plotRight - plotLeft);
        plotH = Math.max(1f, plotBottom - plotTop);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        if (scaleDetector.isInProgress() || buffer == null || buffer.getCount() == 0) {
            return true;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (!scrubbing) {
                scrubbing = true;
                if (liveMode) {
                    liveMode = false;
                    frozenAnchorNanos = buffer.getLatestElapsedNanos();
                    stopFrameLoop();
                }
                if (scrubListener != null) {
                    scrubListener.onScrubChanged(true);
                }
            }
            scrubX = Math.max(plotLeft, Math.min(plotRight, event.getX()));
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), bgPaint);
        drawGrid(canvas);

        if (buffer == null || buffer.getCount() == 0) {
            drawEmptyHint(canvas);
            return;
        }

        long anchor = liveMode ? SystemClock.elapsedRealtimeNanos() : frozenAnchorNanos;
        int n = buffer.copyWindowInto(slice, windowSeconds, anchor);
        if (n == 0) {
            drawEmptyHint(canvas);
            return;
        }

        drawTimeLabels(canvas, slice.windowStartSec);

        // Determine leading channel for Y-axis tick labels.
        int primaryChannel = resolvePrimaryChannel();

        if ((activeChannels & CHANNEL_SLOPE) != 0) {
            drawSeries(canvas, slice.slopeCPerMin, n, colorSlope, 2.0f, false,
                    primaryChannel == CHANNEL_SLOPE, 2, true);
        }
        if ((activeChannels & CHANNEL_VOLTAGE) != 0) {
            drawSeries(canvas, slice.voltageV, n, colorVoltage, 0.4f, false,
                    primaryChannel == CHANNEL_VOLTAGE, 3, false);
        }
        if ((activeChannels & CHANNEL_CURRENT) != 0) {
            drawSeries(canvas, slice.currentMa, n, colorCurrent, 400f, false,
                    primaryChannel == CHANNEL_CURRENT, 1, false);
        }
        if ((activeChannels & CHANNEL_POWER) != 0) {
            drawSeries(canvas, slice.powerW, n, colorPower, 4.0f, true,
                    primaryChannel == CHANNEL_POWER, 0, false);
        }

        if (scrubbing) {
            drawScrubOverlay(canvas, n);
        }
    }

    private int resolvePrimaryChannel() {
        if ((activeChannels & CHANNEL_POWER) != 0) return CHANNEL_POWER;
        if ((activeChannels & CHANNEL_CURRENT) != 0) return CHANNEL_CURRENT;
        if ((activeChannels & CHANNEL_VOLTAGE) != 0) return CHANNEL_VOLTAGE;
        return CHANNEL_SLOPE;
    }

    private void drawGrid(Canvas canvas) {
        // 4 horizontal grid bands.
        for (int i = 0; i <= 4; i++) {
            float y = plotTop + (plotH * i) / 4f;
            canvas.drawLine(plotLeft, y, plotRight, y, gridPaint);
        }
        // 4 vertical time dividers.
        for (int i = 0; i <= 4; i++) {
            float x = plotLeft + (plotW * i) / 4f;
            canvas.drawLine(x, plotTop, x, plotBottom, gridPaint);
        }
    }

    private void drawEmptyHint(Canvas canvas) {
        axisTextPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(
                "Waiting for telemetry samples",
                plotLeft + plotW * 0.5f,
                plotTop + plotH * 0.52f,
                axisTextPaint);
        axisTextPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawTimeLabels(Canvas canvas, float startSec) {
        float y = getHeight() - 6f * dp;
        axisTextPaint.setTextAlign(Paint.Align.LEFT);
        appendDuration(textBuf, startSec);
        canvas.drawText(textBuf, 0, textBuf.length(), plotLeft, y, axisTextPaint);

        axisTextPaint.setTextAlign(Paint.Align.CENTER);
        appendDuration(textBuf, startSec * 0.5f);
        canvas.drawText(textBuf, 0, textBuf.length(), plotLeft + plotW * 0.5f, y, axisTextPaint);

        axisTextPaint.setTextAlign(Paint.Align.RIGHT);
        textBuf.setLength(0);
        textBuf.append(liveMode ? "now" : "paused");
        canvas.drawText(textBuf, 0, textBuf.length(), plotRight, y, axisTextPaint);
    }

    private void drawSeries(
            Canvas canvas,
            float[] values,
            int n,
            int color,
            float minSpan,
            boolean drawFill,
            boolean drawYAxis,
            int unitKind,
            boolean drawThermalWatchLine) {
        float minVal = Float.MAX_VALUE;
        float maxVal = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float v = values[i];
            if (v < minVal) minVal = v;
            if (v > maxVal) maxVal = v;
        }
        if (drawThermalWatchLine) {
            if (THERMAL_WATCH_SLOPE > maxVal) maxVal = THERMAL_WATCH_SLOPE + 0.2f;
            if (0f < minVal) minVal = 0f;
        }

        float span = maxVal - minVal;
        if (span < minSpan) {
            float mid = (maxVal + minVal) * 0.5f;
            minVal = mid - minSpan * 0.5f;
            maxVal = mid + minSpan * 0.5f;
        } else {
            float pad = span * 0.12f;
            minVal -= pad;
            maxVal += pad;
        }

        float yRange = Math.max(0.0001f, maxVal - minVal);
        float xStart = slice.windowStartSec;
        float xRange = Math.max(1f, slice.windowEndSec - xStart);

        if (drawThermalWatchLine && THERMAL_WATCH_SLOPE >= minVal && THERMAL_WATCH_SLOPE <= maxVal) {
            float ry = plotBottom - ((THERMAL_WATCH_SLOPE - minVal) / yRange) * plotH;
            canvas.drawLine(plotLeft, ry, plotRight, ry, refLinePaint);
        }

        if (drawYAxis) {
            axisTextPaint.setTextAlign(Paint.Align.RIGHT);
            for (int i = 0; i <= 2; i++) {
                float frac = i / 2f;
                float val = maxVal - frac * yRange;
                float y = plotTop + frac * plotH + 3.5f * dp;
                if (i == 0) y += 2f * dp;
                if (i == 2) y -= 3f * dp;
                appendAxisValue(textBuf, val, unitKind);
                canvas.drawText(textBuf, 0, textBuf.length(), plotLeft - 5f * dp, y, axisTextPaint);
            }
        }

        tracePath.reset();
        areaPath.reset();
        float firstX = 0f;
        float lastX = 0f;
        float lastY = 0f;

        for (int i = 0; i < n; i++) {
            float x = plotLeft + ((slice.relSeconds[i] - xStart) / xRange) * plotW;
            if (x < plotLeft) x = plotLeft;
            if (x > plotRight) x = plotRight;
            float y = plotBottom - ((values[i] - minVal) / yRange) * plotH;
            if (i == 0) {
                tracePath.moveTo(x, y);
                if (drawFill) {
                    firstX = x;
                    areaPath.moveTo(x, plotBottom);
                    areaPath.lineTo(x, y);
                }
            } else {
                tracePath.lineTo(x, y);
                if (drawFill) {
                    areaPath.lineTo(x, y);
                }
            }
            lastX = x;
            lastY = y;
        }

        if (drawFill && n > 1) {
            areaPath.lineTo(lastX, plotBottom);
            areaPath.lineTo(firstX, plotBottom);
            areaPath.close();
            areaPaint.setColor(color & 0x00FFFFFF | 0x1A000000);
            canvas.drawPath(areaPath, areaPaint);
        }

        tracePaint.setColor(color);
        tracePaint.setStrokeWidth(drawFill ? 2.2f * dp : 1.7f * dp);
        canvas.drawPath(tracePath, tracePaint);

        dotPaint.setColor(color);
        canvas.drawCircle(lastX, lastY, 3.5f * dp, dotPaint);
    }

    private void drawScrubOverlay(Canvas canvas, int n) {
        float xStart = slice.windowStartSec;
        float xRange = Math.max(1f, slice.windowEndSec - xStart);
        float targetRelSec = xStart + ((scrubX - plotLeft) / plotW) * xRange;

        int nearest = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(slice.relSeconds[i] - targetRelSec);
            if (d < bestDist) {
                bestDist = d;
                nearest = i;
            }
        }

        float cx = plotLeft + ((slice.relSeconds[nearest] - xStart) / xRange) * plotW;
        cx = Math.max(plotLeft, Math.min(plotRight, cx));
        canvas.drawLine(cx, plotTop, cx, plotBottom, crosshairPaint);

        // Allocation-free readout string.
        textBuf.setLength(0);
        appendDuration(textBuf, slice.relSeconds[nearest]);
        textBuf.append("  ");
        appendFixed1(textBuf, slice.powerW[nearest]);
        textBuf.append("W  ");
        appendInt(textBuf, Math.round(slice.currentMa[nearest]));
        textBuf.append("mA  ");
        appendFixed2(textBuf, slice.voltageV[nearest]);
        textBuf.append("V");

        float textW = calloutTextPaint.measureText(textBuf, 0, textBuf.length());
        float boxW = textW + 14f * dp;
        float boxH = 22f * dp;
        float bx = cx - boxW * 0.5f;
        if (bx < plotLeft) bx = plotLeft;
        if (bx + boxW > plotRight) bx = plotRight - boxW;
        float by = plotTop + 4f * dp;

        calloutRect.set(bx, by, bx + boxW, by + boxH);
        canvas.drawRoundRect(calloutRect, 6f * dp, 6f * dp, calloutBgPaint);
        canvas.drawRoundRect(calloutRect, 6f * dp, 6f * dp, calloutBorderPaint);
        canvas.drawText(textBuf, 0, textBuf.length(), bx + 7f * dp, by + 14.5f * dp, calloutTextPaint);
    }

    private static void appendAxisValue(StringBuilder sb, float val, int unitKind) {
        sb.setLength(0);
        switch (unitKind) {
            case 0: // Power W
                appendFixed1(sb, val);
                break;
            case 1: // Current mA
                appendInt(sb, Math.round(val));
                break;
            case 2: // Slope C/min
                appendFixed1(sb, val);
                break;
            default: // Voltage V
                appendFixed2(sb, val);
                break;
        }
    }

    private static void appendDuration(StringBuilder sb, float relSeconds) {
        sb.setLength(0);
        int absSec = Math.max(0, Math.round(Math.abs(relSeconds)));
        if (relSeconds < -0.5f) {
            sb.append('-');
        }
        if (absSec >= 60) {
            appendInt(sb, absSec / 60);
            sb.append('m');
            int rem = absSec % 60;
            if (rem > 0) {
                appendInt(sb, rem);
                sb.append('s');
            }
        } else {
            appendInt(sb, absSec);
            sb.append('s');
        }
    }

    private static void appendFixed1(StringBuilder sb, float val) {
        if (val > -0.05f && val < 0.05f) {
            val = 0f;
        }
        if (val < 0f) {
            sb.append('-');
            val = -val;
        }
        int scaled = Math.round(val * 10f);
        appendInt(sb, scaled / 10);
        sb.append('.');
        sb.append((char) ('0' + (scaled % 10)));
    }

    private static void appendFixed2(StringBuilder sb, float val) {
        if (val < 0f) {
            sb.append('-');
            val = -val;
        }
        int scaled = Math.round(val * 100f);
        appendInt(sb, scaled / 100);
        sb.append('.');
        int frac = scaled % 100;
        sb.append((char) ('0' + (frac / 10)));
        sb.append((char) ('0' + (frac % 10)));
    }

    private static void appendInt(StringBuilder sb, int value) {
        if (value == 0) {
            sb.append('0');
            return;
        }
        if (value < 0) {
            sb.append('-');
            value = -value;
        }
        int start = sb.length();
        while (value > 0) {
            sb.append((char) ('0' + (value % 10)));
            value /= 10;
        }
        int end = sb.length() - 1;
        while (start < end) {
            char tmp = sb.charAt(start);
            sb.setCharAt(start, sb.charAt(end));
            sb.setCharAt(end, tmp);
            start++;
            end--;
        }
    }
}
