// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.player;

final class PlaybackRecovery {
    private PlaybackRecovery() {
    }

    static boolean canRefresh(final int status) {
        return status == 403 || status == 404 || status == 410 || status == 416
                || status == 408 || isServerError(status);
    }

    static boolean holdQueue(final int status) {
        return status == 408 || status == 429 || isServerError(status);
    }

    private static boolean isServerError(final int status) {
        return status >= 500 && status < 600;
    }
}
