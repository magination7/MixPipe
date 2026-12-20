// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.local.dialog;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class PlaylistSearch {
    private static final Pattern ACCENTS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private PlaylistSearch() {
    }

    static String normalize(final String value) {
        if (value == null) {
            return "";
        }
        final String lower = value.trim().toLowerCase(Locale.ROOT).replace('ł', 'l');
        return ACCENTS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
    }
}
