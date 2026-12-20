// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.helper;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import org.schabi.newpipe.R;

import java.nio.ByteBuffer;

/** Operates before player volume, so the leveler cannot counteract mute or crossfade. */
final class LevelAudioProcessor extends BaseAudioProcessor {
    private final SharedPreferences preferences;
    private final String key;
    private AudioLeveler leveler;

    LevelAudioProcessor(final Context context) {
        preferences = PreferenceManager.getDefaultSharedPreferences(context);
        key = context.getString(R.string.normalize_audio_key);
    }

    @Override
    protected AudioFormat onConfigure(final AudioFormat format) {
        return format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
    }

    @Override
    protected void onFlush() {
        leveler = null;
    }

    @Override
    public void queueInput(final ByteBuffer input) {
        // ExoPlayer can pass the shared EMPTY_BUFFER before the first decoded frame.
        // Allocating a zero-length output would try to copy this buffer into itself.
        if (!input.hasRemaining()) {
            return;
        }
        final ByteBuffer output = replaceOutputBuffer(input.remaining());
        if (preferences.getBoolean(key, true)) {
            if (leveler == null) {
                leveler = new AudioLeveler(inputAudioFormat.sampleRate,
                        inputAudioFormat.channelCount);
            }
            leveler.process(input, output);
        } else {
            leveler = null;
            output.put(input);
        }
        output.flip();
    }
}
