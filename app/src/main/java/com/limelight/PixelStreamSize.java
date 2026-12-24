package com.limelight;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2026-12-24 (owner: "patch diana then pls"): the comrade Pixel Apollo instance's stream size follows the wallpaper
 * shader's canvas (1280x2856 for a full-size shader, 1080x2410 for a 2410 canvas), so the phone receives the
 * shader-sized stream and scales it to its screen itself. comrade's ~/bin/pixel-stream-fit writes the wanted size;
 * pixel-stream-size.service serves it as one line "WxHxFPS" on http://&lt;host&gt;:8791/pixel-stream-size.
 * Asked once before each connect to that host, with a hard total time limit; ANY failure (timeout, refused, bad
 * answer) returns null and the caller keeps the saved resolution, so a down endpoint never blocks a connect.
 * Only width + height are used; the fps stays Diana's own setting.
 */
public final class PixelStreamSize {
    /** Apollo uniqueid of comrade's Pixel instance (~/.config/sunshine/sunshine_state.json "uniqueid"). */
    public static final String PIXEL_HOST_UUID = "EDEDD80A-305F-E602-A38F-9D808120875A";
    public static final int PORT = 8791;
    public static final String PATH = "/pixel-stream-size";
    public static final int TIMEOUT_MS = 800;

    private static final Pattern MODE = Pattern.compile("^\\s*(\\d{3,4})x(\\d{3,4})(?:x\\d{1,3}(?:\\.\\d+)?)?\\s*$");

    private PixelStreamSize() {}

    /**
     * Parse "WxH" or "WxHxFPS" (either digit order). Returns {long side, short side} -- the landscape order Diana's
     * prefConfig.width / height use (autoInvertVideoResolution turns it portrait) -- or null if invalid.
     */
    public static int[] parse(String body) {
        if (body == null) {
            return null;
        }
        Matcher m = MODE.matcher(body);
        if (!m.matches()) {
            return null;
        }
        int a = Integer.parseInt(m.group(1));
        int b = Integer.parseInt(m.group(2));
        int lng = Math.max(a, b), shrt = Math.min(a, b);
        if (shrt < 320 || lng > 4096) {
            return null;
        }
        return new int[] {lng, shrt};
    }

    /** The URL for a host address as Diana stores it (IPv4, hostname or bare IPv6 literal). */
    public static String urlFor(String host) {
        String h = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return "http://" + h + ":" + PORT + PATH;
    }

    /** Blocking fetch, at most about timeoutMs in total; null on any failure. Call off the main thread or via fetchBounded. */
    public static int[] fetch(String url, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setUseCaches(false);
            if (c.getResponseCode() != 200) {
                return null;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                return parse(r.readLine());
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /**
     * fetch() on a worker thread, waited for at most timeoutMs: safe to call from the UI thread (no network on it)
     * and never longer than the limit even if DNS or the socket hangs.
     */
    public static int[] fetchBounded(final String url, int timeoutMs) {
        final AtomicReference<int[]> out = new AtomicReference<>();
        Thread t = new Thread(() -> out.set(fetch(url, timeoutMs)), "PixelStreamSize");
        t.setDaemon(true);
        t.start();
        try {
            t.join(timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return out.get();
    }
}
