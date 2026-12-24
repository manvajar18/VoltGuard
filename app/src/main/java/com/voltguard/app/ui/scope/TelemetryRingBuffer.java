package com.voltguard.app.ui.scope;

/**
 * Fixed-capacity primitive circular buffer holding calibrated telemetry samples
 * for zero-allocation 60fps oscilloscope rendering.
 *
 * <p>Pure Java (zero android.* imports) so buffer math is directly JVM unit-tested.
 */
public final class TelemetryRingBuffer {
    public static final int DEFAULT_CAPACITY = 7200; // 2 hours at 1 Hz
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    /** Caller-owned scratch arrays reused across frames to eliminate GC allocations. */
    public static final class WindowSlice {
        public final float[] relSeconds;
        public final float[] currentMa;
        public final float[] voltageV;
        public final float[] powerW;
        public final float[] slopeCPerMin;
        public final float[] tempC;
        public final int[] socPct;
        public int count;
        public float windowStartSec;
        public float windowEndSec;
        public long latestElapsedNanos;

        public WindowSlice(int maxPoints) {
            this.relSeconds = new float[maxPoints];
            this.currentMa = new float[maxPoints];
            this.voltageV = new float[maxPoints];
            this.powerW = new float[maxPoints];
            this.slopeCPerMin = new float[maxPoints];
            this.tempC = new float[maxPoints];
            this.socPct = new int[maxPoints];
        }
    }

    private final int capacity;
    private final long[] elapsedNanos;
    private final float[] currentMa;
    private final float[] voltageV;
    private final float[] powerW;
    private final float[] slopeCPerMin;
    private final float[] tempC;
    private final int[] socPct;

    private int writeIdx = 0;
    private int count = 0;

    public TelemetryRingBuffer() {
        this(DEFAULT_CAPACITY);
    }

    public TelemetryRingBuffer(int capacity) {
        this.capacity = Math.max(16, capacity);
        this.elapsedNanos = new long[this.capacity];
        this.currentMa = new float[this.capacity];
        this.voltageV = new float[this.capacity];
        this.powerW = new float[this.capacity];
        this.slopeCPerMin = new float[this.capacity];
        this.tempC = new float[this.capacity];
        this.socPct = new int[this.capacity];
    }

    public synchronized void append(
            long sampleElapsedNanos,
            float sampleCurrentMa,
            int sampleVoltageMv,
            float samplePowerW,
            float sampleSlopeCPerMin,
            float sampleTempC,
            int sampleSocPct) {
        if (count > 0) {
            int lastIdx = (writeIdx - 1 + capacity) % capacity;
            if (sampleElapsedNanos <= elapsedNanos[lastIdx]) {
                return;
            }
        }
        elapsedNanos[writeIdx] = sampleElapsedNanos;
        currentMa[writeIdx] = sampleCurrentMa;
        voltageV[writeIdx] = sampleVoltageMv / 1000.0f;
        powerW[writeIdx] = samplePowerW;
        slopeCPerMin[writeIdx] = sampleSlopeCPerMin;
        tempC[writeIdx] = sampleTempC;
        socPct[writeIdx] = sampleSocPct;

        writeIdx = (writeIdx + 1) % capacity;
        if (count < capacity) {
            count++;
        }
    }

    public synchronized void clear() {
        writeIdx = 0;
        count = 0;
    }

    public synchronized int getCount() {
        return count;
    }

    public synchronized long getLatestElapsedNanos() {
        if (count == 0) {
            return 0L;
        }
        int lastIdx = (writeIdx - 1 + capacity) % capacity;
        return elapsedNanos[lastIdx];
    }

    /**
     * Copies samples falling inside [nowNanos - windowSeconds, nowNanos] into {@code out}
     * with zero heap allocations. If {@code windowSeconds <= 0}, copies the entire session.
     *
     * <p>When the visible sample count exceeds {@code out.relSeconds.length}, downsamples
     * evenly by stride while preserving the very latest point.
     */
    public synchronized int copyWindowInto(WindowSlice out, double windowSeconds, long anchorNanos) {
        out.count = 0;
        if (count == 0) {
            out.windowStartSec = 0f;
            out.windowEndSec = 0f;
            out.latestElapsedNanos = 0L;
            return 0;
        }

        int oldestIdx = (count == capacity) ? writeIdx : 0;
        int newestIdx = (writeIdx - 1 + capacity) % capacity;
        long latestNanos = elapsedNanos[newestIdx];
        long refNanos = anchorNanos >= latestNanos ? anchorNanos : latestNanos;
        out.latestElapsedNanos = latestNanos;

        double spanSec;
        if (windowSeconds <= 0.0) {
            spanSec = Math.max(10.0, (refNanos - elapsedNanos[oldestIdx]) / NANOS_PER_SECOND);
        } else {
            spanSec = windowSeconds;
        }

        long cutoffNanos = refNanos - (long) (spanSec * NANOS_PER_SECOND);
        out.windowStartSec = (float) (-spanSec);
        out.windowEndSec = 0f;

        // Walk backward from newest to find the first sample inside the cutoff (plus 1 point before edge).
        int inRangeCount = 0;
        int startOffsetFromNewest = 0;
        for (int i = 0; i < count; i++) {
            int idx = (newestIdx - i + capacity) % capacity;
            inRangeCount++;
            startOffsetFromNewest = i;
            if (elapsedNanos[idx] <= cutoffNanos) {
                break;
            }
        }

        int maxOut = out.relSeconds.length;
        int stride = (inRangeCount <= maxOut) ? 1 : ((inRangeCount + maxOut - 2) / (maxOut - 1));
        int written = 0;

        for (int offset = startOffsetFromNewest; offset >= 0 && written < maxOut; offset -= stride) {
            int idx = (newestIdx - offset + capacity) % capacity;
            float relSec = (float) ((elapsedNanos[idx] - refNanos) / NANOS_PER_SECOND);
            out.relSeconds[written] = relSec;
            out.currentMa[written] = currentMa[idx];
            out.voltageV[written] = voltageV[idx];
            out.powerW[written] = powerW[idx];
            out.slopeCPerMin[written] = slopeCPerMin[idx];
            out.tempC[written] = tempC[idx];
            out.socPct[written] = socPct[idx];
            written++;
        }

        // Ensure the newest sample is always plotted cleanly even when striding.
        if (written > 0 && out.relSeconds[written - 1] < (float) ((latestNanos - refNanos) / NANOS_PER_SECOND) - 0.001f) {
            int target = (written < maxOut) ? written : maxOut - 1;
            out.relSeconds[target] = (float) ((latestNanos - refNanos) / NANOS_PER_SECOND);
            out.currentMa[target] = currentMa[newestIdx];
            out.voltageV[target] = voltageV[newestIdx];
            out.powerW[target] = powerW[newestIdx];
            out.slopeCPerMin[target] = slopeCPerMin[newestIdx];
            out.tempC[target] = tempC[newestIdx];
            out.socPct[target] = socPct[newestIdx];
            if (target == written) {
                written++;
            }
        }

        out.count = written;
        return written;
    }
}
