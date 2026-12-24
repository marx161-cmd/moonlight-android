package com.limelight;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** 2026-12-24: size parsing + every fallback path of the comrade stream-size request (plain JVM, no device). */
public class PixelStreamSizeTest {

    @Test
    public void parsesBothSizesInLandscapeOrder() {
        assertArrayEquals(new int[] {2410, 1080}, PixelStreamSize.parse("1080x2410x120"));
        assertArrayEquals(new int[] {2856, 1280}, PixelStreamSize.parse("1280x2856x120\n"));
        assertArrayEquals(new int[] {2410, 1080}, PixelStreamSize.parse("2410x1080"));
        assertArrayEquals(new int[] {2856, 1280}, PixelStreamSize.parse(" 2856x1280x59.94 "));
    }

    @Test
    public void rejectsBadAnswers() {
        assertNull(PixelStreamSize.parse(null));
        assertNull(PixelStreamSize.parse(""));
        assertNull(PixelStreamSize.parse("no wanted size"));
        assertNull(PixelStreamSize.parse("1080x"));
        assertNull(PixelStreamSize.parse("1080x2410x120x5"));
        assertNull(PixelStreamSize.parse("100x200"));      // too small
        assertNull(PixelStreamSize.parse("1080x9999"));    // too big
        assertNull(PixelStreamSize.parse("<html>1080x2410</html>"));
    }

    @Test
    public void urlForHostForms() {
        assertEquals("http://100.108.8.60:8791/pixel-stream-size", PixelStreamSize.urlFor("100.108.8.60"));
        assertEquals("http://comrade.taile6163a.ts.net:8791/pixel-stream-size", PixelStreamSize.urlFor("comrade.taile6163a.ts.net"));
        assertEquals("http://[fd7a::1]:8791/pixel-stream-size", PixelStreamSize.urlFor("fd7a::1"));
    }

    /** Minimal HTTP responder on a free localhost port (the Android test classpath has no JDK HttpServer). */
    private static final class Serve implements AutoCloseable {
        final ServerSocket ss;

        Serve(int code, String body) throws Exception {
            ss = new ServerSocket(0);
            Thread t = new Thread(() -> {
                while (!ss.isClosed()) {
                    try (Socket c = ss.accept()) {
                        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                        String line;
                        while ((line = r.readLine()) != null && !line.isEmpty()) {
                            // skip request headers
                        }
                        byte[] b = body.getBytes(StandardCharsets.UTF_8);
                        OutputStream o = c.getOutputStream();
                        o.write(("HTTP/1.1 " + code + " X\r\nContent-Type: text/plain\r\nContent-Length: " + b.length
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        o.write(b);
                        o.flush();
                    } catch (Exception ignored) {
                        // closed
                    }
                }
            });
            t.setDaemon(true);
            t.start();
        }

        int port() {
            return ss.getLocalPort();
        }

        @Override
        public void close() throws Exception {
            ss.close();
        }
    }

    private static String url(int port) {
        return "http://127.0.0.1:" + port + "/pixel-stream-size";
    }

    @Test
    public void fetchesBothSizes() throws Exception {
        try (Serve lo = new Serve(200, "1080x2410x120\n"); Serve hi = new Serve(200, "1280x2856x120\n")) {
            assertArrayEquals(new int[] {2410, 1080}, PixelStreamSize.fetchBounded(url(lo.port()), 800));
            assertArrayEquals(new int[] {2856, 1280}, PixelStreamSize.fetchBounded(url(hi.port()), 800));
        }
    }

    @Test
    public void notFoundAndBadBodyFallBack() throws Exception {
        try (Serve nf = new Serve(404, "no wanted size\n"); Serve bad = new Serve(200, "garbage\n")) {
            assertNull(PixelStreamSize.fetchBounded(url(nf.port()), 800));
            assertNull(PixelStreamSize.fetchBounded(url(bad.port()), 800));
        }
    }

    @Test
    public void refusedFallsBackFast() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();   // closed again: nothing listens
        }
        long t0 = System.currentTimeMillis();
        assertNull(PixelStreamSize.fetchBounded(url(port), 800));
        assertTrue(System.currentTimeMillis() - t0 < 900);
    }

    @Test
    public void silentServerIsCutAtTheLimit() throws Exception {
        // Accepts the connection but never answers: the bounded wait must return null after ~800 ms, not hang.
        try (ServerSocket s = new ServerSocket(0)) {
            Thread acceptor = new Thread(() -> {
                try (Socket c = s.accept()) {
                    Thread.sleep(5000);
                } catch (Exception ignored) {
                    // closed
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            long t0 = System.currentTimeMillis();
            assertNull(PixelStreamSize.fetchBounded(url(s.getLocalPort()), 800));
            long dt = System.currentTimeMillis() - t0;
            assertTrue("took " + dt + " ms", dt >= 700 && dt < 1200);
        }
    }
}
