// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.dialog;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlaylistSearchTest {
    @Test
    public void handlesPolishAndCase() {
        assertEquals("lodz", PlaylistSearch.normalize("  ŁÓDŹ "));
        assertEquals("cafe", PlaylistSearch.normalize("Cafe\u0301"));
    }

    @Test
    public void handlesEmptyNamesAndLiteralPunctuation() {
        assertEquals("", PlaylistSearch.normalize(null));
        assertEquals("", PlaylistSearch.normalize("   "));
        assertEquals("a+b [2026]", PlaylistSearch.normalize("A+B [2026]"));
    }
}
