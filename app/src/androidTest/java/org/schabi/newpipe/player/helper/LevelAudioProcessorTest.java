// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player.helper;

import android.content.Context;

import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.AudioProcessor;

import org.junit.Test;
import org.schabi.newpipe.R;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class LevelAudioProcessorTest {
    @Test
    public void togglesWhilePlayingAndFlushesGain() throws Exception {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        final var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final String key = context.getString(R.string.normalize_audio_key);
        final boolean hadKey = prefs.contains(key);
        final boolean original = prefs.getBoolean(key, true);
        try {
            prefs.edit().putBoolean(key, true).commit();
            final var processor = new LevelAudioProcessor(context);
            processor.configure(new AudioProcessor.AudioFormat(16000, 1, C.ENCODING_PCM_16BIT));
            processor.flush();
            processor.queueInput(AudioProcessor.EMPTY_BUFFER);
            assertEquals(0, processor.getOutput().remaining());
            final var block = ByteBuffer.allocateDirect(3200).order(ByteOrder.nativeOrder());
            while (block.hasRemaining()) {
                block.putShort((short) 300);
            }
            for (int i = 0; i < 40; i++) {
                block.rewind();
                processor.queueInput(block);
                final var out = processor.getOutput();
                assertEquals(3200, out.remaining());
                if (i == 39) {
                    assertTrue(out.getShort() > 2600);
                }
            }
            prefs.edit().putBoolean(key, false).commit();
            block.rewind();
            processor.queueInput(block);
            assertEquals(300, processor.getOutput().getShort());
            prefs.edit().putBoolean(key, true).commit();
            processor.flush();
            block.rewind();
            processor.queueInput(block);
            assertEquals(300, processor.getOutput().getShort());
            processor.reset();
        } finally {
            if (hadKey) {
                prefs.edit().putBoolean(key, original).commit();
            } else {
                prefs.edit().remove(key).commit();
            }
        }
    }
}
