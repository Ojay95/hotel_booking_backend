package com.techtide.stay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.techtide.stay.channel.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Verifies the import diff engine against a real database, with the HTTP download mocked. */
class IcalSyncIntegrationTest extends IntegrationTestBase {
    @MockitoBean private IcalFetcher fetcher;
    @Autowired private OtaConnectionRepository connections;
    @Autowired private IcalSyncService sync;

    /** An imported event blocks its nights, a repeat sync changes nothing, and removing the event frees them. */
    @Test
    void importBlocksNightsAndRemovalReleasesThem() throws Exception {
        LocalDate from = LocalDate.now(ZoneOffset.UTC).plusDays(20);
        OtaConnection c = new OtaConnection();
        c.setHotelId(hotel.getId());
        c.setRoomTypeId(roomType.getId());
        c.setChannel(Channel.AIRBNB);
        c.setSyncMode(SyncMode.ICAL);
        c.setImportIcalUrl("https://calendar.example.test/feed.ics");
        c = connections.save(c);

        when(fetcher.fetch(anyString())).thenReturn(calendar(event("abc-123", from, from.plusDays(3))));
        assertThat(sync.sync(c.getId()).getLastSyncStatus()).isEqualTo(SyncStatus.SUCCESS);
        for (int i = 0; i < 3; i++) {
            assertThat(counter("blocked_count", from.plusDays(i))).isEqualTo(1);
        }
        assertThat(counter("blocked_count", from.plusDays(3))).isZero();

        sync.sync(c.getId());
        assertThat(counter("blocked_count", from)).as("re-syncing is idempotent").isEqualTo(1);

        when(fetcher.fetch(anyString())).thenReturn(calendar(event("abc-123", from, from.plusDays(2))));
        sync.sync(c.getId());
        assertThat(counter("blocked_count", from.plusDays(1))).isEqualTo(1);
        assertThat(counter("blocked_count", from.plusDays(2))).as("shortened event frees its last night").isZero();

        when(fetcher.fetch(anyString())).thenReturn(calendar(""));
        sync.sync(c.getId());
        for (int i = 0; i < 3; i++) {
            assertThat(counter("blocked_count", from.plusDays(i))).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM external_calendar_blocks WHERE ota_connection_id = ?",
                Integer.class, c.getId())).isZero();
    }

    /**
     * @param uid   event UID
     * @param start DTSTART date
     * @param end   DTEND date (exclusive)
     * @return one all-day VEVENT as text
     */
    private String event(String uid, LocalDate start, LocalDate end) {
        DateTimeFormatter f = DateTimeFormatter.BASIC_ISO_DATE;
        return "BEGIN:VEVENT\r\nUID:" + uid + "\r\nDTSTAMP:20260101T000000Z\r\nDTSTART;VALUE=DATE:" + f.format(start)
                + "\r\nDTEND;VALUE=DATE:" + f.format(end) + "\r\nSUMMARY:Reserved\r\nEND:VEVENT\r\n";
    }

    /**
     * @param events zero or more VEVENT blocks
     * @return a complete calendar document
     */
    private byte[] calendar(String events) {
        return ("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Test//EN\r\n" + events + "END:VCALENDAR\r\n")
                .getBytes(StandardCharsets.UTF_8);
    }
}
