package com.techtide.stay.channel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import com.techtide.stay.common.ApiException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for the safe feed downloader: address blocking, URL rules and HTTP handling. No Spring needed. */
class IcalFetcherTest {
    private HttpServer server;
    private String base;

    /** Starts a throwaway HTTP server on a free loopback port. */
    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Stops the server. */
    @AfterEach
    void stop() {
        server.stop(0);
    }

    /** @param ip literal address, so no DNS lookup happens */
    private static boolean blocked(String ip) throws Exception {
        return IcalFetcher.isBlocked(InetAddress.getByName(ip));
    }

    /** Private, loopback, link-local, metadata, carrier-grade NAT and IPv6 transition ranges are refused. */
    @Test
    void blocksPrivateAndReservedAddresses() throws Exception {
        for (String ip : new String[] {"127.0.0.1", "10.1.2.3", "172.16.0.9", "192.168.0.5", "169.254.169.254",
                "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fd00:ec2::254", "fe80::1", "64:ff9b::7f00:1",
                "2002:7f00:1::1"}) {
            assertTrue(blocked(ip), ip + " must be blocked");
        }
        assertFalse(blocked("8.8.8.8"));
        assertFalse(blocked("2606:4700:4700::1111"));
    }

    /** Only https on standard ports without credentials is accepted by default. */
    @Test
    void validateEnforcesUrlRules() {
        IcalFetcher strict = new IcalFetcher(false, false);
        assertThrows(ApiException.class, () -> strict.validate("http://example.com/feed.ics"));
        assertThrows(ApiException.class, () -> strict.validate("ftp://example.com/feed.ics"));
        assertThrows(ApiException.class, () -> strict.validate("https://user:secret@example.com/feed.ics"));
        assertThrows(ApiException.class, () -> strict.validate("https://example.com:8443/feed.ics"));
        assertThrows(ApiException.class, () -> strict.validate("https://127.0.0.1/feed.ics"));
        assertThrows(ApiException.class, () -> strict.validate("https://169.254.169.254/latest/meta-data"));
        assertThrows(ApiException.class, () -> strict.validate("   "));
    }

    /** A normal response with Content-Length is returned unchanged. */
    @Test
    void downloadsPlainBody() throws Exception {
        byte[] body = "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n".getBytes(StandardCharsets.UTF_8);
        server.createContext("/feed.ics", ex -> {
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream o = ex.getResponseBody()) {
                o.write(body);
            }
        });
        assertArrayEquals(body, new IcalFetcher(true, true).fetch(base + "/feed.ics?token=abc"));
    }

    /** Chunked transfer encoding is decoded. */
    @Test
    void downloadsChunkedBody() throws Exception {
        server.createContext("/chunked.ics", ex -> {
            ex.sendResponseHeaders(200, 0); // length 0 makes the JDK server use chunked encoding
            try (OutputStream o = ex.getResponseBody()) {
                o.write("part-one,".getBytes(StandardCharsets.UTF_8));
                o.flush();
                o.write("part-two".getBytes(StandardCharsets.UTF_8));
            }
        });
        assertEquals("part-one,part-two",
                new String(new IcalFetcher(true, true).fetch(base + "/chunked.ics"), StandardCharsets.UTF_8));
    }

    /** A redirect is followed. (Re-validation of each hop needs a public host, so it is covered by code review.) */
    @Test
    void followsRedirects() throws Exception {
        server.createContext("/final", ex -> {
            byte[] b = "ok".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            try (OutputStream o = ex.getResponseBody()) {
                o.write(b);
            }
        });
        server.createContext("/old", ex -> {
            ex.getResponseHeaders().add("Location", "/final");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        assertEquals("ok", new String(new IcalFetcher(true, true).fetch(base + "/old"), StandardCharsets.UTF_8));
    }

    /** An endless redirect loop stops after three hops. */
    @Test
    void stopsRedirectLoops() {
        server.createContext("/loop", ex -> {
            ex.getResponseHeaders().add("Location", "/loop");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        assertThrows(IOException.class, () -> new IcalFetcher(true, true).fetch(base + "/loop"));
    }

    /** Non-200 answers and oversized bodies are rejected. */
    @Test
    void rejectsErrorsAndHugeBodies() {
        server.createContext("/missing", ex -> {
            ex.sendResponseHeaders(404, -1);
            ex.close();
        });
        server.createContext("/huge", ex -> {
            ex.sendResponseHeaders(200, 0);
            try (OutputStream o = ex.getResponseBody()) {
                byte[] chunk = new byte[1024 * 1024];
                for (int i = 0; i < 7; i++) {
                    o.write(chunk);
                }
            } catch (IOException ignored) {
                // the client hangs up once it hits the limit
            }
        });
        IcalFetcher f = new IcalFetcher(true, true);
        assertThrows(IOException.class, () -> f.fetch(base + "/missing"));
        assertThrows(IOException.class, () -> f.fetch(base + "/huge"));
    }
}
