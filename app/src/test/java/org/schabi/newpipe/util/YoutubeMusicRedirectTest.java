// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.util;

import org.junit.Test;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class YoutubeMusicRedirectTest {
    private static final String ORIGINAL = "2fdhIN_LDO4";
    private static final String MUSIC = "https://music.youtube.com/watch?v=";
    private static final String LINK = "<link rel='canonical' href='" + MUSIC + "RvV-AHi5oOg'>";

    @Test
    public void retiredTrack() {
        assertEquals("RvV-AHi5oOg", YoutubeMusicRedirect.pageId(200,
                MUSIC + ORIGINAL, "<html><head>" + LINK + "</head></html>"));
        assertEquals(ORIGINAL, YoutubeMusicRedirect.pageId(200, MUSIC + ORIGINAL,
                LINK.replace("RvV-AHi5oOg", ORIGINAL)));
    }

    @Test
    public void ignoreAmbiguousOrUntrustedResults() {
        for (final String markup : new String[]{"", LINK + LINK,
                LINK.replace("music.youtube.com", "music.youtube.com.example.com"),
                LINK.replace("https:", "http:"), LINK.replace("watch?v=", "watch?x="),
                LINK.replace("RvV-AHi5oOg", "short"), LINK.replace("canonical", "next")}) {
            assertNull(YoutubeMusicRedirect.pageId(200, MUSIC + ORIGINAL, markup));
        }
        assertNull(YoutubeMusicRedirect.pageId(429, MUSIC + ORIGINAL, LINK));
        assertNull(YoutubeMusicRedirect.pageId(200, "https://example.com", LINK));
    }

    @Test
    public void leaveExplicitRestrictionsAlone() {
        final String error = "Got error UNPLAYABLE: This video is not available";
        assertTrue(YoutubeMusicRedirect.canResolve(new ContentNotAvailableException(error)));
        assertFalse(YoutubeMusicRedirect.canResolve(new GeographicRestrictionException(error)));
        assertFalse(YoutubeMusicRedirect.canResolve(new ContentNotAvailableException(
                "Got error LOGIN_REQUIRED: Sign in")));
    }
}
