package org.schabi.newpipe.player;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FadeTimingTest {
    @Test
    public void boundsAndIndependentOffSwitches() {
        assertEquals(0, FadeTiming.millis(-1));
        assertEquals(0, FadeTiming.millis(0));
        assertEquals(12000, FadeTiming.millis(12));
        assertEquals(15000, FadeTiming.millis(15));
        assertEquals(15000, FadeTiming.millis(90));
        for (final boolean manual : new boolean[]{false, true}) {
            assertEquals(0, FadeTiming.overlap(0, 12000, 60000, manual));
        }
    }

    @Test
    public void onlyAutomaticWaitsForTheEnd() {
        assertEquals(0, FadeTiming.overlap(12000, 12001, 60000, false));
        assertEquals(12000, FadeTiming.overlap(12000, 12000, 60000, false));
        assertEquals(5000, FadeTiming.overlap(5000, 95000, 60000, true));
        assertEquals(15000, FadeTiming.overlap(15000, 15000, 60000, true));
    }

    @Test
    public void slowBufferOrShortSongShortensFade() {
        assertEquals(3500, FadeTiming.overlap(12000, 3500, 60000, false));
        assertEquals(0, FadeTiming.overlap(12000, 12000, 6000, false));
        assertEquals(3000, FadeTiming.overlap(12000, 3000, 6000, false));
        assertEquals(3000, FadeTiming.overlap(12000, 60000, 6000, true));
        assertEquals(0, FadeTiming.overlap(12000, 200, 60000, true));
        assertEquals(0, FadeTiming.remaining(Long.MIN_VALUE, 5000, 1));
    }

    @Test
    public void listeningTimeAtDifferentSpeeds() {
        assertEquals(12000, FadeTiming.remaining(60000, 36000, 2));
        assertEquals(12000, FadeTiming.remaining(60000, 54000, 0.5f));
        assertEquals(0, FadeTiming.remaining(60000, 63000, 1));
    }

    @Test
    public void equalPowerAndMonotonicGains() {
        assertEquals(0, FadeTiming.gain(-1), 0);
        assertEquals(1, FadeTiming.gain(2), 0);
        float last = 0;
        for (int i = 0; i <= 600; i++) {
            final double x = i / 600.0;
            final float a = FadeTiming.gain(1 - x);
            final float b = FadeTiming.gain(x);
            assertTrue(b >= last);
            assertEquals(1, a * a + b * b, 0.000001);
            last = b;
        }
    }
}
