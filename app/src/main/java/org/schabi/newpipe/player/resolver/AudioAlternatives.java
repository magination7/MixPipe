// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.resolver;

import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Only use formats advertised for this recording and the same language / audio track. */
final class AudioAlternatives {
    private AudioAlternatives() {
    }

    private static boolean sameTrack(final AudioStream a, final AudioStream b) {
        return Objects.equals(a.getAudioTrackId(), b.getAudioTrackId())
                && Objects.equals(a.getAudioLocale(), b.getAudioLocale())
                && a.getAudioTrackType() == b.getAudioTrackType();
    }

    static boolean sameRepresentation(final AudioStream a, final AudioStream b) {
        if (!sameTrack(a, b)) {
            return false;
        }
        if (a.getItag() > 0 && b.getItag() > 0) {
            return a.getItag() == b.getItag();
        }
        return a.getFormat() == b.getFormat() && a.getAverageBitrate() == b.getAverageBitrate();
    }

    static List<AudioStream> forTrack(final List<AudioStream> streams, final AudioStream failed) {
        final List<AudioStream> otherCodec = new ArrayList<>();
        final List<AudioStream> otherBitrate = new ArrayList<>();
        for (final AudioStream stream : streams) {
            if (stream.isUrl() && stream.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP
                    && stream.getFormat() != null && sameTrack(stream, failed)
                    && !sameRepresentation(stream, failed)) {
                if (stream.getFormat() != failed.getFormat()) {
                    otherCodec.add(stream);
                } else {
                    otherBitrate.add(stream);
                }
            }
        }
        return otherCodec.isEmpty() ? otherBitrate : otherCodec;
    }
}
