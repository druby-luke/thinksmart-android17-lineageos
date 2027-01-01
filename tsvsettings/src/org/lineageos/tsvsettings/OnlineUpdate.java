/*
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.tsvsettings;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.function.IntConsumer;

/**
 * Looks for a newer release and downloads it. Only when our page or Kiosk Satellite asks for it.
 * What it reads from the internet only decides what is offered. The signature of the package decides what is installed.
 */
final class OnlineUpdate {
    private static final String TAG = "TsvSettings";
    private static final String RELEASE = "https://api.github.com/repos/druby-luke/thinksmart-android17-lineageos/releases/latest";
    private static final String DOWNLOADS = "https://github.com/druby-luke/thinksmart-android17-lineageos/releases/download/";
    /** Global setting with the address of another feed, in the form of a release of GitHub: a network without internet, or a test. */
    static final String FEED = "tsv_update_feed";
    private static final int TIMEOUT_MS = 20_000;
    /** So long without a new byte, as for a router that restarts. */
    private static final int PATIENCE_MS = 10 * 60_000;
    private static final int LONGEST_MS = 12 * 60 * 60_000;
    private static final int RETRY_WAIT_MS = 5_000;
    private static final long MAX_SIZE = 3L << 30;
    /** The metadata is the first entry of a package. */
    private static final int HEAD = 1 << 16;
    private static final int MAX_NOTES = 20_000;
    private static final int MAX_NUMBER = 100;
    private static final int MAX_ADDRESS = 2_000;
    private static final int MAX_HOPS = 5;

    /** A release that is newer than the installed version. */
    record Release(String number, long time, long size, String url, String page, String notes) {}

    private OnlineUpdate() {}

    static String feed(Context context) {
        String feed = Settings.Global.getString(context.getContentResolver(), FEED);
        return feed == null ? "" : feed;
    }

    /** An empty address is our own feed again. */
    static boolean setFeed(Context context, String url) {
        String feed = url == null ? "" : url.trim();
        if (!feed.isEmpty() && !isWebAddress(feed)) return false;
        return Settings.Global.putString(context.getContentResolver(), FEED, feed);
    }

    /** Returns the newest release, or null when the installed version is not older. Not for the main thread. */
    static Release find(Context context) throws IOException, JSONException, UpdateActivity.Refused {
        String feed = feed(context);
        JSONObject release;
        HttpURLConnection c = open(feed.isEmpty() ? RELEASE : feed, 0, 0, null);
        try (InputStream in = c.getInputStream()) {
            release = new JSONObject(new String(in.readNBytes(4 << 20), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
        String number = release.getString("tag_name");
        if (number.length() > MAX_NUMBER) throw new Final("no release");
        if (number.equals(Build.VERSION.INCREMENTAL)) return null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!asset.getString("name").equals("thinksmart-view-" + number + ".zip")) continue;
            String url = asset.getString("browser_download_url");
            long size = asset.getLong("size");
            if (size <= 0 || size > MAX_SIZE || feed.isEmpty() && !url.startsWith(DOWNLOADS)) break;
            long time;
            c = open(url, 0, HEAD, null);
            try (InputStream in = c.getInputStream()) {
                time = UpdateActivity.buildTime(UpdateActivity.metadata(in));
            } finally {
                c.disconnect();
            }
            if (time <= UpdateActivity.installedTime()) return null;
            String notes = release.isNull("body") ? "" : release.optString("body");
            String page = release.optString("html_url");
            return new Release(number, time, size, url, isWebAddress(page) ? page : "",
                    notes.substring(0, Math.min(notes.length(), MAX_NOTES)));
        }
        throw new UpdateActivity.Refused(R.string.update_no_release);
    }

    /** Goes on where it was when the connection drops. */
    static void download(Release release, File file, long reserve, IntConsumer percent)
            throws IOException, UpdateActivity.Refused {
        if (release.size + reserve > file.getParentFile().getUsableSpace()) {
            throw new UpdateActivity.Refused(R.string.update_no_space);
        }
        long start = SystemClock.elapsedRealtime();
        long progress = start;
        try (FileOutputStream out = new FileOutputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            long done = 0;
            long most = 0;
            int shown = -1;
            String etag = null;
            while (done < release.size) {
                HttpURLConnection c = null;
                try {
                    c = open(release.url, done, 0, etag);
                    // The whole file: the server does not know ranges, or has another file now.
                    if (c.getResponseCode() == HttpURLConnection.HTTP_OK) {
                        long length = c.getContentLengthLong();
                        if (length >= 0 && length != release.size) throw new Final("another file, of " + length);
                        done = 0;
                    }
                    if (done == 0) etag = c.getHeaderField("ETag");
                    try (InputStream in = c.getInputStream()) {
                        while (done < release.size) {
                            int n = in.read(buffer, 0, (int) Math.min(buffer.length, release.size - done));
                            if (n <= 0) throw new IOException("stopped at " + done + " of " + release.size);
                            if (SystemClock.elapsedRealtime() - start > LONGEST_MS) throw new Final("too slow");
                            write(out, buffer, n, done);
                            done += n;
                            if (done > most) {
                                most = done;
                                progress = SystemClock.elapsedRealtime();
                            }
                            int now = (int) (done * 100 / release.size);
                            if (now != shown) percent.accept(shown = now);
                        }
                    }
                } catch (Final e) {
                    throw e;
                } catch (IOException e) {
                    long now = SystemClock.elapsedRealtime();
                    if (now - progress > PATIENCE_MS || now - start > LONGEST_MS) throw e;
                    Log.w(TAG, "download, at " + done + ", trying again", e);
                    SystemClock.sleep(RETRY_WAIT_MS);
                } finally {
                    if (c != null) c.disconnect();
                }
            }
            out.getFD().sync();
        }
    }

    private static void write(FileOutputStream out, byte[] buffer, int length, long at) throws UpdateActivity.Refused {
        try {
            out.getChannel().position(at);
            out.write(buffer, 0, length);
        } catch (IOException e) {
            Log.w(TAG, "write at " + at, e);
            throw new UpdateActivity.Refused(R.string.update_no_space);
        }
    }

    /** The requests of this hour are used up. */
    static final class Limited extends Final {
        final long until;

        Limited(long until) {
            super("rate limit");
            this.until = until;
        }

        String message(Context context) {
            return context.getString(R.string.update_limited,
                    DateFormat.getTimeFormat(context).format(new Date(until)));
        }
    }

    /** The server answers, but not now, such as after too many requests. */
    static final class Busy extends IOException {
        Busy(String message) {
            super(message);
        }
    }

    /** An answer that does not get better by asking again. */
    static class Final extends IOException {
        Final(String message) {
            super(message);
        }
    }

    static boolean isWebAddress(String url) {
        Uri uri = Uri.parse(url);
        // Without a name and password: every app can read the address of the feed.
        return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getUserInfo() == null
                && url.length() <= MAX_ADDRESS;
    }

    /** From byte from on; length 0 is up to the end. With an etag the server sends the whole file when it has another one now. */
    private static HttpURLConnection open(String url, long from, int length, String etag) throws IOException {
        for (int hop = 0; hop < MAX_HOPS; hop++) {
            if (!isWebAddress(url)) throw new Final("not a web address");
            URL here = new URL(url);
            HttpURLConnection c = (HttpURLConnection) here.openConnection();
            c.setInstanceFollowRedirects(false);  // Android itself does not go from http to https.
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            c.setRequestProperty("User-Agent", "ThinkSmartSettings");
            // Otherwise Android asks for a compressed answer, and a range would count in that.
            c.setRequestProperty("Accept-Encoding", "identity");
            if (from > 0 || length > 0) {
                c.setRequestProperty("Range", "bytes=" + from + "-" + (length > 0 ? from + length - 1 : ""));
                if (from > 0 && etag != null && !etag.startsWith("W/")) c.setRequestProperty("If-Range", etag);
            }
            int code;
            try {
                code = c.getResponseCode();
            } catch (IOException e) {
                c.disconnect();
                throw e;
            }
            if (code == HttpURLConnection.HTTP_OK) return c;
            String range = c.getHeaderField("Content-Range");
            if (code == HttpURLConnection.HTTP_PARTIAL && range != null && range.startsWith("bytes " + from + "-")) return c;
            String to = c.getHeaderField("Location");
            long limited = RateLimit.until(code, c);
            c.disconnect();
            if (limited != 0) throw new Limited(limited);
            if (code >= 300 && code < 400 && to != null) {
                String next = new URL(here, to).toString();
                if (here.getProtocol().equals("https") && !next.startsWith("https:")) throw new Final("from https to http");
                url = next;
            } else if (code >= 400 && code < 500 && code != 408 && code != 429) {
                throw new Final("HTTP " + code);
            } else {
                throw new Busy("HTTP " + code);
            }
        }
        throw new Final("too many redirects");
    }
}
