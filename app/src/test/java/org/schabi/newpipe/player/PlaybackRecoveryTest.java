// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlaybackRecoveryTest {
    @Test
    public void rateLimitStopsImmediately() {
        assertFalse(PlaybackRecovery.canRefresh(429));
        assertTrue(PlaybackRecovery.holdQueue(429));
    }

    @Test
    public void serverFailureCanRefreshBeforeHolding() {
        for (final int status : new int[]{408, 500, 503, 599}) {
            assertTrue(PlaybackRecovery.canRefresh(status));
            assertTrue(PlaybackRecovery.holdQueue(status));
        }
    }

    @Test
    public void expiredOrMissingTrackDoesNotBlockRestOfPlaylist() {
        for (final int status : new int[]{403, 404, 410, 416}) {
            assertTrue(PlaybackRecovery.canRefresh(status));
            assertFalse(PlaybackRecovery.holdQueue(status));
        }
        assertFalse(PlaybackRecovery.canRefresh(401));
        assertFalse(PlaybackRecovery.holdQueue(-1));
    }
}
