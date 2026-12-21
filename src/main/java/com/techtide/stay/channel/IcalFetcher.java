package com.techtide.stay.channel;

import com.techtide.stay.common.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Downloads OTA calendar feeds safely. The host is resolved once per request, every address is checked against
 * private and reserved ranges, and the connection is then made to that exact checked address. That closes the
 * DNS-rebinding gap where a name resolves to a public address during validation and a private one when connecting.
 * Redirects are followed manually and re-checked the same way.
 */
@Component
public class IcalFetcher {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final long TOTAL_TIMEOUT_NANOS = 20_000_000_000L;
    private static final int MAX_LINE_BYTES = 8 * 1024;
    private static final int MAX_HEADERS = 100;

    /**
     * A checked destination.
     *
     * @param uri       the request URI
     * @param addresses resolved addresses, all verified public
     * @param port      TCP port
     * @param tls       true for https
     */
    private record Target(URI uri, List<InetAddress> addresses, int port, boolean tls) {}

    /**
     * A parsed HTTP response.
     *
     * @param status  status code
     * @param headers header values keyed by lowercase name
     * @param body    decoded body; empty unless status is 200
     */
    private record Response(int status, Map<String, String> headers, byte[] body) {}

    private final boolean allowHttp;
    private final boolean allowPrivateHosts;

    /**
     * @param allowHttp         permit plain http feeds; off by default because feed URLs carry secrets
     * @param allowPrivateHosts permit loopback and private addresses and any port; for automated tests only
     */
    @Autowired
    public IcalFetcher(@Value("${app.ical.allow-http:false}") boolean allowHttp,
            @Value("${app.ical.allow-private-hosts:false}") boolean allowPrivateHosts) {
        this.allowHttp = allowHttp;
        this.allowPrivateHosts = allowPrivateHosts;
    }

    /**
     * Downloads a feed, following at most three redirects, each re-validated.
     *
     * @param url feed URL
     * @return the feed bytes, at most 5 MB
     * @throws IOException if the download fails, times out, is too large or is not an HTTP 200
     */
    public byte[] fetch(String url) throws IOException {
        long deadline = System.nanoTime() + TOTAL_TIMEOUT_NANOS;
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Target target = resolve(current);
            Response r = exchange(open(target), target, deadline);
            if (r.status() >= 300 && r.status() < 400 && r.status() != 304) {
                String location = r.headers().get("location");
                if (location == null || location.isBlank()) {
                    throw new IOException("Redirect without a Location header");
                }
                current = target.uri().resolve(location.trim()).toString();
                continue;
            }
            if (r.status() != 200) {
                throw new IOException("Feed returned HTTP " + r.status());
            }
            return r.body();
        }
        throw new IOException("Too many redirects");
    }

    /**
     * Checks a URL without downloading it. Used when a hotel saves a connection.
     *
     * @param url candidate feed URL
     * @return the parsed URI if it is acceptable
     */
    public URI validate(String url) {
        return resolve(url).uri();
    }

    /**
     * Parses, restricts and resolves a URL.
     *
     * @param url URL text
     * @return the checked destination
     */
    private Target resolve(String url) {
        if (url == null || url.isBlank()) {
            throw ApiException.badRequest("iCal URL is required");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            throw ApiException.badRequest("iCal URL is invalid");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        boolean tls = scheme.equals("https");
        if (!(tls || (scheme.equals("http") && allowHttp)) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw ApiException.badRequest("iCal URL must be a plain https URL without a username or password");
        }
        int port = uri.getPort() == -1 ? (tls ? 443 : 80) : uri.getPort();
        if (!allowPrivateHosts && port != 443 && port != 80) {
            throw ApiException.badRequest("iCal URL must use the standard web port");
        }
        InetAddress[] all;
        try {
            all = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException e) {
            throw ApiException.badRequest("iCal URL host cannot be resolved");
        }
        if (all.length == 0) {
            throw ApiException.badRequest("iCal URL host cannot be resolved");
        }
        for (InetAddress a : all) {
            if (!allowPrivateHosts && isBlocked(a)) {
                throw ApiException.badRequest("iCal URL resolves to a private or reserved address");
            }
        }
        return new Target(uri, List.of(all), port, tls);
    }

    /**
     * Connects to one of the already-checked addresses; the hostname is not resolved again.
     *
     * @param t destination
     * @return a connected socket, TLS-wrapped for https with certificate and hostname verification
     * @throws IOException if no address accepts the connection
     */
    private Socket open(Target t) throws IOException {
        IOException last = null;
        for (InetAddress address : t.addresses()) {
            Socket plain = new Socket();
            try {
                plain.connect(new InetSocketAddress(address, t.port()), CONNECT_TIMEOUT_MS);
                plain.setSoTimeout(READ_TIMEOUT_MS);
                if (!t.tls()) {
                    return plain;
                }
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(plain, t.uri().getHost(), t.port(), true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(params);
                ssl.startHandshake();
                return ssl;
            } catch (IOException e) {
                last = e;
                try {
                    plain.close();
                } catch (IOException ignored) {
                    // nothing more to do
                }
            }
        }
        throw last == null ? new IOException("Feed host has no usable address") : last;
    }

    /**
     * Sends one GET and reads the response, then closes the socket.
     *
     * @param socket   connected socket
     * @param t        destination
     * @param deadline System.nanoTime() value after which the download is abandoned
     * @return the response
     * @throws IOException on any protocol, size or time-limit failure
     */
    private Response exchange(Socket socket, Target t, long deadline) throws IOException {
        try (socket) {
            URI uri = t.uri();
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            if (uri.getRawQuery() != null) {
                path += "?" + uri.getRawQuery();
            }
            String host = uri.getPort() == -1 ? uri.getHost() : uri.getHost() + ":" + uri.getPort();
            String request = "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\n"
                    + "User-Agent: TechTideStay-iCalSync/1.0\r\nAccept: text/calendar, */*;q=0.5\r\n"
                    + "Accept-Encoding: identity\r\nConnection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();

            InputStream in = new java.io.BufferedInputStream(socket.getInputStream(), 8192);
            String statusLine = readLine(in, deadline);
            String[] parts = statusLine.split(" ", 3);
            if (parts.length < 2 || !parts[0].startsWith("HTTP/")) {
                throw new IOException("Feed host did not answer with HTTP");
            }
            int status;
            try {
                status = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException e) {
                throw new IOException("Feed host sent an invalid status line");
            }
            Map<String, String> headers = new HashMap<>();
            for (int i = 0; i < MAX_HEADERS; i++) {
                String line = readLine(in, deadline);
                if (line.isEmpty()) {
                    return new Response(status, headers, status == 200 ? readBody(in, headers, deadline) : new byte[0]);
                }
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
            }
            throw new IOException("Feed response has too many headers");
        }
    }

    /**
     * Reads the body using Content-Length, chunked encoding or end of stream, then un-gzips if needed.
     * Every path enforces the 5 MB limit on the decoded size.
     *
     * @param in       response stream positioned after the headers
     * @param headers  response headers
     * @param deadline overall deadline
     * @return the body bytes
     * @throws IOException on malformed or oversized bodies
     */
    private byte[] readBody(InputStream in, Map<String, String> headers, long deadline) throws IOException {
        byte[] raw;
        String transfer = headers.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT);
        if (transfer.contains("chunked")) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            while (true) {
                String sizeLine = readLine(in, deadline);
                int semi = sizeLine.indexOf(';');
                String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
                int size;
                try {
                    size = Integer.parseInt(hex, 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Feed sent an invalid chunk size");
                }
                if (size < 0) {
                    throw new IOException("Feed sent an invalid chunk size");
                }
                if (size == 0) {
                    while (!readLine(in, deadline).isEmpty()) {
                        // skip trailer headers
                    }
                    break;
                }
                if ((long) body.size() + size > MAX_BYTES) {
                    throw new IOException("Feed is larger than 5 MB");
                }
                copyExactly(in, body, size, deadline);
                if (!readLine(in, deadline).isEmpty()) {
                    throw new IOException("Feed sent a malformed chunk");
                }
            }
            raw = body.toByteArray();
        } else if (headers.containsKey("content-length")) {
            long length;
            try {
                length = Long.parseLong(headers.get("content-length").trim());
            } catch (NumberFormatException e) {
                throw new IOException("Feed sent an invalid Content-Length");
            }
            if (length < 0 || length > MAX_BYTES) {
                throw new IOException("Feed is larger than 5 MB");
            }
            ByteArrayOutputStream body = new ByteArrayOutputStream((int) length);
            copyExactly(in, body, (int) length, deadline);
            raw = body.toByteArray();
        } else {
            raw = readUntilEnd(in, MAX_BYTES, deadline);
        }
        String encoding = headers.getOrDefault("content-encoding", "identity").toLowerCase(Locale.ROOT);
        if (encoding.equals("gzip")) {
            try (GZIPInputStream gz = new GZIPInputStream(new java.io.ByteArrayInputStream(raw))) {
                return readUntilEnd(gz, MAX_BYTES, deadline);
            }
        }
        if (!encoding.equals("identity") && !encoding.isEmpty()) {
            throw new IOException("Feed uses an unsupported content encoding");
        }
        return raw;
    }

    /**
     * Reads one CRLF- or LF-terminated line as ISO-8859-1.
     *
     * @param in       stream
     * @param deadline overall deadline
     * @return the line without its terminator
     * @throws IOException if the line is too long, the stream ends early or time runs out
     */
    private String readLine(InputStream in, long deadline) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (true) {
            checkDeadline(deadline);
            int b = in.read();
            if (b < 0) {
                throw new IOException("Feed connection closed unexpectedly");
            }
            if (b == '\n') {
                byte[] bytes = line.toByteArray();
                int n = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
                return new String(bytes, 0, n, StandardCharsets.ISO_8859_1);
            }
            if (line.size() >= MAX_LINE_BYTES) {
                throw new IOException("Feed sent an oversized header line");
            }
            line.write(b);
        }
    }

    /**
     * Copies exactly {@code count} bytes.
     *
     * @param in       source
     * @param out      destination
     * @param count    bytes to copy
     * @param deadline overall deadline
     * @throws IOException if the stream ends first or time runs out
     */
    private void copyExactly(InputStream in, ByteArrayOutputStream out, int count, long deadline) throws IOException {
        byte[] buffer = new byte[8192];
        int remaining = count;
        while (remaining > 0) {
            checkDeadline(deadline);
            int n = in.read(buffer, 0, Math.min(buffer.length, remaining));
            if (n < 0) {
                throw new IOException("Feed connection closed before the body was complete");
            }
            out.write(buffer, 0, n);
            remaining -= n;
        }
    }

    /**
     * Reads until end of stream, refusing more than {@code limit} bytes.
     *
     * @param in       source
     * @param limit    maximum bytes
     * @param deadline overall deadline
     * @return everything read
     * @throws IOException if the limit or deadline is exceeded
     */
    private byte[] readUntilEnd(InputStream in, int limit, long deadline) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while (true) {
            checkDeadline(deadline);
            n = in.read(buffer);
            if (n < 0) {
                return out.toByteArray();
            }
            if (out.size() + n > limit) {
                throw new IOException("Feed is larger than 5 MB");
            }
            out.write(buffer, 0, n);
        }
    }

    /**
     * @param deadline System.nanoTime() limit
     * @throws IOException if it has passed
     */
    private void checkDeadline(long deadline) throws IOException {
        if (System.nanoTime() - deadline > 0) {
            throw new IOException("Feed download took too long");
        }
    }

    /**
     * @param a resolved address
     * @return true for loopback, private, link-local (including cloud metadata), carrier-grade NAT, documentation,
     *         multicast and reserved ranges, and IPv6 forms that can embed an IPv4 address
     */
    static boolean isBlocked(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        int first = b[0] & 0xff;
        if (b.length == 4) {
            int second = b[1] & 0xff;
            int third = b[2] & 0xff;
            return first == 0 || first >= 224
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 198 && (second == 18 || second == 19))
                    || (first == 192 && second == 0 && (third == 0 || third == 2))
                    || (first == 198 && second == 51 && third == 100)
                    || (first == 203 && second == 0 && third == 113);
        }
        boolean nat64 = first == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b;
        boolean sixToFour = first == 0x20 && (b[1] & 0xff) == 0x02;
        return (first & 0xfe) == 0xfc || nat64 || sixToFour;
    }
}
