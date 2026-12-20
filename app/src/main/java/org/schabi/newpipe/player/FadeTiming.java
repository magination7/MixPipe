package org.schabi.newpipe.player;

/** Limits are in listening time, even if playback is faster or slower than 1x. */
final class FadeTiming {
    private FadeTiming() { }

    static int millis(final int seconds) {
        return Math.max(0, Math.min(15, seconds)) * 1000;
    }

    static long remaining(final long duration, final long position, final float speed) {
        if (duration <= 0 || position >= duration || speed <= 0) {
            return 0;
        }
        return (long) ((duration - position) / (double) speed);
    }

    static long overlap(final int requested, final long remaining, final long incoming,
                        final boolean manual) {
        // Avoid consuming the entire next song or overlapping a third song on short tracks.
        final long window = Math.min(requested, incoming / 2);
        if (!manual && remaining > window) {
            return 0;
        }
        final long length = Math.min(window, remaining);
        return length >= 250 ? length : 0;
    }

    static float gain(final double fraction) {
        return (float) Math.sin(Math.max(0, Math.min(1, fraction)) * Math.PI / 2);
    }
}
