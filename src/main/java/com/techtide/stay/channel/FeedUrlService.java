package com.techtide.stay.channel;

import com.techtide.stay.payment.CredentialCryptoService;
import java.net.URI;
import org.springframework.stereotype.Service;

/**
 * Keeps iCal feed URLs encrypted at rest and out of API responses. Feed URLs usually carry a private token,
 * so anyone holding one can read the hotel's calendar.
 */
@Service
public class FeedUrlService {
    private final CredentialCryptoService crypto;

    /**
     * @param crypto AES-GCM encryption used for payment credentials too
     */
    public FeedUrlService(CredentialCryptoService crypto) {
        this.crypto = crypto;
    }

    /**
     * @param c connection
     * @return true if the connection has a feed URL, encrypted or still in the legacy plaintext column
     */
    public boolean has(OtaConnection c) {
        return c.getFeedUrlEncrypted() != null
                || (c.getImportIcalUrl() != null && !c.getImportIcalUrl().isBlank());
    }

    /**
     * @param c connection
     * @return the real URL, or null if none. Never return this from an API.
     */
    public String plain(OtaConnection c) {
        if (c.getFeedUrlEncrypted() != null) {
            return crypto.decrypt(c.getFeedUrlEncrypted());
        }
        return c.getImportIcalUrl();
    }

    /**
     * Encrypts and stores a new URL and empties the legacy plaintext field.
     *
     * @param c   connection to change
     * @param url the new feed URL, already validated
     */
    public void store(OtaConnection c, String url) {
        String trimmed = url.trim();
        c.setFeedUrlEncrypted(crypto.encrypt(trimmed));
        c.setFeedUrlHint(hint(trimmed));
        c.setImportIcalUrl(null);
    }

    /**
     * @param c        connection
     * @param incoming URL text sent by a client
     * @return true if the client echoed back the masked value it received, meaning "keep the current URL"
     */
    public boolean isMask(OtaConnection c, String incoming) {
        return incoming != null && incoming.trim().equals(display(c));
    }

    /**
     * @param c connection
     * @return the masked value that APIs show: scheme, host and the last four characters, or null
     */
    public String display(OtaConnection c) {
        return mask(c);
    }

    /**
     * Static form of {@link #display} for DTO mapping.
     *
     * @param c connection
     * @return masked URL, or null if the connection has none
     */
    public static String mask(OtaConnection c) {
        if (c.getFeedUrlHint() != null) {
            return c.getFeedUrlHint();
        }
        return c.getImportIcalUrl() == null || c.getImportIcalUrl().isBlank() ? null : hint(c.getImportIcalUrl());
    }

    /**
     * @param url full feed URL
     * @return for example {@code https://www.airbnb.com/…a1b2}; the secret part is never shown
     */
    static String hint(String url) {
        String u = url.trim();
        String tail = u.length() <= 4 ? "" : u.substring(u.length() - 4);
        try {
            URI uri = new URI(u);
            if (uri.getScheme() != null && uri.getHost() != null) {
                return uri.getScheme().toLowerCase() + "://" + uri.getHost() + "/\u2026" + tail;
            }
        } catch (java.net.URISyntaxException e) {
            // fall through to the generic form
        }
        return "\u2026" + tail;
    }
}
