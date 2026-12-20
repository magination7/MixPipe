// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.helper;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class AudioLevelerTest {
    private static final int RATE = 48000;

    private static ByteBuffer buffer(final int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static ByteBuffer tone(final int peak, final int seconds) {
        final ByteBuffer pcm = buffer(seconds * RATE * 2);
        for (int i = 0; i < RATE * seconds; i++) {
            pcm.putShort((short) Math.round(peak * Math.sin(i * Math.PI / 48)));
        }
        pcm.flip();
        return pcm;
    }

    private static double lastRms(final ByteBuffer pcm) {
        double sum = 0;
        for (int i = pcm.position() - RATE * 2; i < pcm.position(); i += 2) {
            final int sample = pcm.getShort(i);
            sum += (double) sample * sample;
        }
        return Math.sqrt(sum / RATE);
    }

    @Test
    public void quietAndLoudRecordingsConvergeWithoutExceedingBoostCap() {
        for (final int peak : new int[]{600, 5500, 29000, 160}) {
            final ByteBuffer input = tone(peak, 6);
            final ByteBuffer output = buffer(input.remaining());
            new AudioLeveler(RATE, 1).process(input, output);
            final double rms = lastRms(output);
            assertEquals(Math.min(3677, peak / Math.sqrt(2) * 10), rms, 70);
            assertTrue(rms <= peak / Math.sqrt(2) * 10 + 1);
        }
    }

    @Test
    public void silenceAndLowNoiseAreNotAmplified() {
        for (final int peak : new int[]{0, 24}) {
            final ByteBuffer input = tone(peak, 3);
            final ByteBuffer output = buffer(input.remaining());
            new AudioLeveler(RATE, 1).process(input, output);
            input.rewind();
            output.flip();
            assertEquals(input, output);
        }
    }

    @Test
    public void suddenStereoPeakAfterQuietSpeechIsLimitedAndBalanced() {
        final ByteBuffer input = buffer(RATE * 4 * 4 + 4);
        while (input.remaining() > 4) {
            input.putShort((short) 300).putShort((short) -150);
        }
        input.putShort(Short.MIN_VALUE).putShort((short) 16384);
        input.flip();
        final ByteBuffer output = buffer(input.remaining());
        new AudioLeveler(RATE, 2).process(input, output);
        final int pos = output.position();
        assertTrue(output.getShort(pos - 8) > 2700);
        assertEquals(-22800, output.getShort(pos - 4));
        assertEquals(11400, output.getShort(pos - 2));
        assertTrue(Math.sqrt(2) * 22800 < Short.MAX_VALUE);
    }

    @Test
    public void chunkBoundariesDoNotAffectGain() {
        final ByteBuffer input = tone(650, 3);
        final ByteBuffer full = buffer(input.remaining());
        new AudioLeveler(RATE, 1).process(input, full);
        input.rewind();
        final AudioLeveler chunked = new AudioLeveler(RATE, 1);
        final ByteBuffer split = buffer(input.remaining());
        while (input.position() < input.capacity()) {
            input.limit(Math.min(input.capacity(), input.position() + 642));
            chunked.process(input, split);
        }
        full.flip();
        split.flip();
        assertEquals(full, split);
    }
}
