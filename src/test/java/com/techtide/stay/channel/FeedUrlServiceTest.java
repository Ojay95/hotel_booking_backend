package com.techtide.stay.channel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtide.stay.payment.CredentialCryptoService;
import org.junit.jupiter.api.Test;

/** Unit tests for feed URL encryption and masking. No Spring or database needed. */
class FeedUrlServiceTest {
    private static final String KEY = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String URL = "https://www.airbnb.com/calendar/ical/123456.ics?s=SECRETTOKEN9f3a";

    private final FeedUrlService service = new FeedUrlService(new CredentialCryptoService(KEY));

    /** Storing encrypts the URL, keeps only a masked hint, and clears the legacy plaintext column. */
    @Test
    void storeEncryptsAndMasks() {
        OtaConnection c = new OtaConnection();
        c.setImportIcalUrl("https://old.example.com/legacy.ics");
        service.store(c, "  " + URL + " ");

        assertNotNull(c.getFeedUrlEncrypted());
        assertFalse(c.getFeedUrlEncrypted().contains("SECRETTOKEN"));
        assertNull(c.getImportIcalUrl());
        assertEquals(URL, service.plain(c));
        assertEquals("https://www.airbnb.com/\u20269f3a", c.getFeedUrlHint());
        assertFalse(c.getFeedUrlHint().contains("SECRETTOKEN"));
        assertTrue(service.has(c));
    }

    /** A client that sends back the masked value means "keep the current URL"; any other text does not. */
    @Test
    void recognisesEchoedMask() {
        OtaConnection c = new OtaConnection();
        service.store(c, URL);
        assertTrue(service.isMask(c, c.getFeedUrlHint()));
        assertFalse(service.isMask(c, "https://other.example.com/feed.ics"));
        assertFalse(service.isMask(c, null));
    }

    /** A connection saved before this change still works, and is displayed masked, until the backfill runs. */
    @Test
    void legacyPlaintextStillReadable() {
        OtaConnection c = new OtaConnection();
        c.setImportIcalUrl(URL);
        assertTrue(service.has(c));
        assertEquals(URL, service.plain(c));
        assertEquals("https://www.airbnb.com/\u20269f3a", FeedUrlService.mask(c));
    }

    /** A connection with no URL reports none. */
    @Test
    void emptyConnectionHasNoUrl() {
        OtaConnection c = new OtaConnection();
        assertFalse(service.has(c));
        assertNull(service.plain(c));
        assertNull(FeedUrlService.mask(c));
    }
}
