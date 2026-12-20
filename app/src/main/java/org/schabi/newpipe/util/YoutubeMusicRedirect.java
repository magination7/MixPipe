// SPDX-License-Identifier: GPL-3.0-or-later
package org.schabi.newpipe.util;

import org.jsoup.Jsoup;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Prefer YouTube Music's canonical redirect. Never follow a second replacement. */
final class YoutubeMusicRedirect {
    private static final String WATCH = "https://music.youtube.com/watch?v=";
    private static final Pattern WATCH_URL = Pattern.compile(
            "https://(?:music|www)\\.youtube\\.com/watch\\?v=([a-zA-Z0-9_-]{11})");

    private YoutubeMusicRedirect() {
    }

    static StreamInfo load(final int serviceId, final String url)
            throws IOException, ExtractionException {
        try {
            return StreamInfo.getInfo(NewPipe.getService(serviceId), url);
        } catch (final ContentNotAvailableException unavailable) {
            if (serviceId != ServiceList.YouTube.getServiceId() || !canResolve(unavailable)) {
                throw unavailable;
            }
            final String id;
            final String replacement;
            try {
                id = ServiceList.YouTube.getStreamLHFactory().getId(url);
                final Response page = NewPipe.getDownloader().get(WATCH + id);
                replacement = pageId(page.responseCode(), page.latestUrl(),
                        page.responseBody());
                if (id.equals(replacement) && unavailable.getMessage().equals(
                        "Got error UNPLAYABLE: \"This video is not available\"")) {
                    final StreamInfo reissue = YoutubeTopicMatch.find(id);
                    if (reissue != null) {
                        return reissue;
                    }
                }
            } catch (final IOException | ExtractionException lookupError) {
                unavailable.addSuppressed(lookupError);
                throw unavailable;
            }
            if (replacement == null || id.equals(replacement)) {
                throw unavailable;
            }
            // Never fetch an arbitrary link from page markup. Use the normal extractor and
            // preserve the original playlist entry and cache key in ExtractorHelper.
            return StreamInfo.getInfo(ServiceList.YouTube,
                    ServiceList.YouTube.getStreamLHFactory().getUrl(replacement));
        }
    }

    static boolean canResolve(final ContentNotAvailableException error) {
        return error.getClass() == ContentNotAvailableException.class
                && error.getMessage() != null
                && error.getMessage().startsWith("Got error UNPLAYABLE:");
    }

    static String pageId(final int status, final String latestUrl, final String html) {
        if (status != 200 || latestUrl == null || !WATCH_URL.matcher(latestUrl).matches()
                || html == null || html.isEmpty()) {
            return null;
        }
        final int headEnd = html.indexOf("</head>");
        final var links = Jsoup.parse(headEnd < 0 ? html : html.substring(0, headEnd))
                .head().select("link[rel=canonical][href]");
        if (links.size() != 1) {
            return null;
        }
        final Matcher match = WATCH_URL.matcher(links.get(0).attr("href"));
        return match.matches() ? match.group(1) : null;
    }
}
