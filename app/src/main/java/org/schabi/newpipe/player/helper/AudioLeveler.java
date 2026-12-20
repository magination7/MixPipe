// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.helper;

import java.nio.ByteBuffer;

/** Linked-channel adaptive RMS gain, followed by a fast peak limiter, on signed PCM16. */
final class AudioLeveler {
    // About -19 dBFS RMS. Reserve headroom for the sum of two equal-power fade gains.
    private static final double TARGET = 3677.0;
    private static final double CEILING = 22800.0;
    private static final double MAX_GAIN = 10.0; // +20 dB
    private static final double GATE = 58.0; // about -55 dBFS

    private final int channels;
    private final int blockFrames;
    private final double rise;
    private final double fall;
    private final double release;
    private double squareSum;
    private int frames;
    private int quietBlocks;
    private double desired = 1;
    private double gain = 1;
    private double limit = 1;

    AudioLeveler(final int sampleRate, final int channels) {
        this.channels = channels;
        blockFrames = Math.max(1, sampleRate / 50);
        rise = 1 - Math.exp(-1.0 / (sampleRate * 1.1));
        fall = 1 - Math.exp(-1.0 / (sampleRate * 0.075));
        release = 1 - Math.exp(-1.0 / (sampleRate * 0.12));
    }

    void process(final ByteBuffer input, final ByteBuffer output) {
        while (input.remaining() >= channels * 2) {
            int peak = 0;
            for (int ch = 0; ch < channels; ch++) {
                final int value = input.getShort(input.position() + ch * 2);
                squareSum += (double) value * value;
                peak = Math.max(peak, Math.abs(value));
            }
            if (++frames == blockFrames) {
                updateLevel();
            }
            gain += (desired - gain) * (desired < gain ? fall : rise);
            // One attenuation per frame preserves stereo balance, including isolated transients.
            limit += (1.0 - limit) * release;
            if (peak * gain * limit > CEILING) {
                limit = CEILING / (peak * gain);
            }
            final double scale = gain * limit;
            for (int ch = 0; ch < channels; ch++) {
                output.putShort((short) Math.round(input.getShort() * scale));
            }
        }
        // ExoPlayer normally supplies whole PCM frames. Always consume a partial trailing frame.
        output.put(input);
    }

    private void updateLevel() {
        final double rms = Math.sqrt(squareSum / (frames * channels));
        if (rms >= GATE) {
            quietBlocks = 0;
            desired = Math.min(MAX_GAIN, TARGET / rms);
        } else {
            // Don't turn up the noise between words. Return to unity during long silence.
            desired = ++quietBlocks >= 50 ? 1 : gain;
        }
        squareSum = 0;
        frames = 0;
    }
}
