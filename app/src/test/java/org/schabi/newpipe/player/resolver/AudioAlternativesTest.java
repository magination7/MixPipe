// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.resolver;

import org.junit.Test;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class AudioAlternativesTest {
    private static AudioStream stream(final MediaFormat format, final int rate, final String track) {
        return new AudioStream.Builder().setId("sample-" + rate)
                .setContent("https://example.invalid/" + rate, true)
                .setMediaFormat(format).setAverageBitrate(rate).setAudioTrackId(track).build();
    }

    @Test
    public void retryPrefersAnotherCodecForTheSameTrack() {
        final AudioStream failed = stream(MediaFormat.M4A, 128, "en");
        final AudioStream wrong = stream(MediaFormat.WEBMA, 96, "fr");
        final AudioStream low = stream(MediaFormat.M4A, 48, "en");
        final AudioStream alternate = stream(MediaFormat.WEBMA, 96, "en");
        assertEquals(List.of(alternate), AudioAlternatives.forTrack(
                List.of(wrong, failed, low, alternate), failed));
        assertEquals(List.of(low), AudioAlternatives.forTrack(List.of(wrong, failed, low), failed));
    }

    @Test
    public void noSwitchWhenOnlyDifferentLanguagesOrSameFormatRemain() {
        final AudioStream failed = stream(MediaFormat.M4A, 128, "en");
        assertTrue(AudioAlternatives.forTrack(List.of(
                stream(MediaFormat.M4A, 128, "en"), stream(MediaFormat.WEBMA, 96, "es")),
                failed).isEmpty());
    }
}
