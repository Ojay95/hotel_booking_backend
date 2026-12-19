package com.techtide.stay.channel;

import com.techtide.stay.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import org.springframework.stereotype.Component;

/** Downloads remote .ics feeds with timeouts, a size cap and SSRF protection. */
@Component
public class IcalFetcher {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;

    /**
     * Downloads a feed. Every URL, including each redirect target, is validated before it is requested.
     *
     * @param url http(s) address of the feed
     * @return the raw feed bytes
     * @throws IOException if the feed cannot be downloaded
     */
    public byte[] fetch(String url) throws IOException {
        URI uri = validate(url);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpURLConnection c = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
            c.setConnectTimeout(5_000);
            c.setReadTimeout(10_000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "TechTideStay-iCalSync/1.0");
            try {
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = c.getHeaderField("Location");
                    if (location == null) {
                        throw new IOException("Redirect without a Location header");
                    }
                    uri = validate(uri.resolve(location).toString());
                    continue;
                }
                if (status != 200) {
                    throw new IOException("Feed returned HTTP " + status);
                }
                try (InputStream in = c.getInputStream()) {
                    byte[] body = in.readNBytes(MAX_BYTES + 1);
                    if (body.length > MAX_BYTES) {
                        throw new IOException("Feed is larger than 5 MB");
                    }
                    return body;
                }
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    /**
     * Rejects anything that is not a plain http(s) URL resolving only to public IP addresses.
     *
     * @param url candidate URL
     * @return the parsed URL
     * @throws ApiException (400) if the URL is unsafe or cannot be resolved
     */
    public URI validate(String url) {
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                    || uri.getHost() == null || uri.getUserInfo() != null) {
                throw ApiException.badRequest("iCal URL must be a plain http(s) URL");
            }
            for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                if (isBlocked(address)) {
                    throw ApiException.badRequest("iCal URL resolves to a private or reserved address");
                }
            }
            return uri;
        } catch (URISyntaxException | IOException e) {
            throw ApiException.badRequest("iCal URL is invalid or cannot be resolved");
        }
    }

    /**
     * @param a a resolved address
     * @return true for loopback, private, link-local, carrier-grade NAT, unique-local, multicast and wildcard addresses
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
            return first == 0 || first >= 224 || (first == 100 && second >= 64 && second <= 127)
                    || (first == 198 && (second == 18 || second == 19));
        }
        return (first & 0xfe) == 0xfc;
    }
}
