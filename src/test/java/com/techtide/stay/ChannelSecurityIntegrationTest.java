package com.techtide.stay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.techtide.stay.channel.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Feed URL encryption, the startup backfill, and the provider registry, against a real database. */
class ChannelSecurityIntegrationTest extends IntegrationTestBase {
    private static final String URL = "https://calendar.example.test/ical/secret-token-77.ics";

    @MockitoBean private IcalFetcher fetcher;
    @Autowired private OtaConnectionRepository connections;
    @Autowired private IcalSyncService sync;
    @Autowired private FeedUrlService feedUrls;
    @Autowired private FeedUrlBackfill backfill;
    @Autowired private ChannelProviderRegistry registry;

    /** A stored URL is encrypted in the database, and the sync downloads the decrypted original. */
    @Test
    void encryptedUrlIsStoredAndUsedForSync() throws Exception {
        LocalDate from = LocalDate.now(ZoneOffset.UTC).plusDays(30);
        OtaConnection c = newConnection();
        feedUrls.store(c, URL);
        c = connections.save(c);

        String stored = jdbc.queryForObject("SELECT feed_url_encrypted FROM ota_connections WHERE id = ?", String.class, c.getId());
        assertThat(stored).isNotBlank().doesNotContain("secret-token");
        assertThat(jdbc.queryForObject("SELECT import_ical_url FROM ota_connections WHERE id = ?", String.class, c.getId())).isNull();

        when(fetcher.fetch(URL)).thenReturn(calendar("t-1", from, from.plusDays(2)));
        assertThat(sync.sync(c.getId()).getLastSyncStatus()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(counter("blocked_count", from)).isEqualTo(1);
    }

    /** A plaintext URL left by an older version is encrypted by the backfill, and the plaintext is cleared. */
    @Test
    void backfillEncryptsLegacyPlaintext() throws Exception {
        OtaConnection c = newConnection();
        c.setImportIcalUrl(URL);
        c = connections.save(c);

        backfill.run(null);

        assertThat(jdbc.queryForObject("SELECT import_ical_url FROM ota_connections WHERE id = ?", String.class, c.getId())).isNull();
        OtaConnection reloaded = connections.findById(c.getId()).orElseThrow();
        assertThat(reloaded.getFeedUrlEncrypted()).isNotBlank().doesNotContain("secret-token");
        assertThat(feedUrls.plain(reloaded)).isEqualTo(URL);
        assertThat(reloaded.getFeedUrlHint()).doesNotContain("secret-token");
    }

    /** The registry covers every provider, and no provider claims rate or restriction support yet. */
    @Test
    void providersDeclareOnlyWhatTheyImplement() {
        assertThat(registry.all()).hasSize(ConnectivityProvider.values().length);
        for (ChannelProvider p : registry.all()) {
            assertThat(p.capabilities().ratePush()).as(p.id() + " ratePush").isFalse();
            assertThat(p.capabilities().restrictionPush()).as(p.id() + " restrictionPush").isFalse();
        }
        assertThat(registry.get(ConnectivityProvider.ICAL).capabilities().multiRoomQuantities()).isFalse();
    }

    /** @return an unsaved iCal connection for the test hotel */
    private OtaConnection newConnection() {
        OtaConnection c = new OtaConnection();
        c.setHotelId(hotel.getId());
        c.setRoomTypeId(roomType.getId());
        c.setChannel(Channel.AIRBNB);
        c.setSyncMode(SyncMode.ICAL);
        c.setProvider(ConnectivityProvider.ICAL);
        return c;
    }

    /**
     * @param uid   event UID
     * @param start first night
     * @param end   end of range, exclusive
     * @return a calendar with one all-day event
     */
    private byte[] calendar(String uid, LocalDate start, LocalDate end) {
        DateTimeFormatter f = DateTimeFormatter.BASIC_ISO_DATE;
        return ("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Test//EN\r\nBEGIN:VEVENT\r\nUID:" + uid
                + "\r\nDTSTAMP:20260101T000000Z\r\nDTSTART;VALUE=DATE:" + f.format(start) + "\r\nDTEND;VALUE=DATE:"
                + f.format(end) + "\r\nSUMMARY:Reserved\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n").getBytes(StandardCharsets.UTF_8);
    }
}
