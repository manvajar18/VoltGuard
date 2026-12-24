package com.voltguard.app.ui.scope;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TelemetryRingBufferTest {
    private static final long SEC = 1_000_000_000L;

    @Test
    public void wrapsAroundAndPreservesLatestOrder() {
        TelemetryRingBuffer buf = new TelemetryRingBuffer(20);
        for (int i = 0; i < 35; i++) {
            buf.append(i * SEC, i * 100f, 4000 + i, i * 0.5f, 0.2f, 30f, 50);
        }
        assertEquals(20, buf.getCount());

        TelemetryRingBuffer.WindowSlice slice = new TelemetryRingBuffer.WindowSlice(64);
        int n = buf.copyWindowInto(slice, 0.0, 34 * SEC);
        assertEquals(20, n);
        assertEquals(1500f, slice.currentMa[0], 0.1f);
        assertEquals(3400f, slice.currentMa[n - 1], 0.1f);
        assertEquals(0f, slice.relSeconds[n - 1], 0.001f);
    }

    @Test
    public void slicesTimeWindowAndIgnoresOutOfOrderSamples() {
        TelemetryRingBuffer buf = new TelemetryRingBuffer(100);
        for (int t = 0; t <= 60; t++) {
            buf.append(t * SEC, 2000f, 4100, 8.2f, 0.1f, 32f, 40);
        }
        // Duplicate / older timestamp must be ignored.
        buf.append(55 * SEC, 9999f, 5000, 50f, 9f, 99f, 99);
        assertEquals(61, buf.getCount());

        TelemetryRingBuffer.WindowSlice slice = new TelemetryRingBuffer.WindowSlice(100);
        int n = buf.copyWindowInto(slice, 20.0, 60 * SEC);
        assertTrue(n >= 20 && n <= 22);
        assertEquals(0f, slice.relSeconds[n - 1], 0.001f);
        assertEquals(2000f, slice.currentMa[n - 1], 0.1f);
    }

    @Test
    public void downsamplesLongSessionsWithoutDroppingNewestPoint() {
        TelemetryRingBuffer buf = new TelemetryRingBuffer(500);
        for (int t = 0; t < 400; t++) {
            buf.append(t * SEC, 1000f + t, 4000, 4f + t * 0.01f, 0.3f, 31f, 45);
        }
        TelemetryRingBuffer.WindowSlice slice = new TelemetryRingBuffer.WindowSlice(60);
        int n = buf.copyWindowInto(slice, 0.0, 399 * SEC);
        assertTrue(n <= 60);
        assertEquals(1399f, slice.currentMa[n - 1], 0.1f);
    }
}
