/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import java.net.HttpURLConnection;

/**
 * GitHub answers a number of requests per hour for all devices behind one address together.
 * Plain Java, so that it can be tested on a computer.
 */
final class RateLimit {
    private static final long MINUTE_MS = 60_000;
    private static final long MAX_SECONDS = 100_000_000_000L;

    private RateLimit() {}

    /**
     * When this answer says that the requests are used up: the time from which it works again, in
     * milliseconds, rounded up to a whole minute. Otherwise 0.
     */
    static long until(int code, HttpURLConnection c) {
        if (code != 403 && code != 429) return 0;
        if (!"0".equals(c.getHeaderField("x-ratelimit-remaining"))) return 0;
        String reset = c.getHeaderField("x-ratelimit-reset");
        if (reset == null) return 0;
        long seconds;
        try {
            seconds = Long.parseLong(reset);
        } catch (NumberFormatException e) {
            return 0;
        }
        if (seconds <= 0 || seconds > MAX_SECONDS) return 0;
        return (seconds * 1000 + MINUTE_MS - 1) / MINUTE_MS * MINUTE_MS;
    }
}
