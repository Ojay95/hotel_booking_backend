package com.techtide.stay;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtide.stay.analytics.AnalyticsDtos.Summary;
import com.techtide.stay.analytics.AnalyticsService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Checks the KPI maths against a small dataset whose answers are worked out by hand. */
class AnalyticsIntegrationTest extends IntegrationTestBase {
    @Autowired private AnalyticsService analytics;

    /**
     * 2 rooms over 10 nights = 20 available room nights.
     * Direct stay: 4 nights at 100.00. OTA stay: 2 nights at 160.00. One cancelled stay that must earn nothing.
     * Expected: occupancy 6/20 = 30%, ADR 720/6 = 120.00, RevPAR 720/20 = 36.00, commission saved 15% of 400 = 60.00.
     */
    @Test
    void computesOccupancyAdrRevParAndCommissionSaved() {
        roomType.setTotalUnits(2);
        roomType = roomTypes.save(roomType);
        LocalDate from = LocalDate.of(2030, 6, 1);
        LocalDate to = LocalDate.of(2030, 6, 10);
        booking("DIRECT_WIDGET", "CONFIRMED", from, 4, 10_000);
        booking("BOOKING_COM", "CHECKED_OUT", from.plusDays(5), 2, 16_000);
        booking("DIRECT_LINK", "CANCELLED", from.plusDays(7), 2, 99_000);

        Summary s = analytics.summary(hotel.getId(), from, to);
        assertThat(s.totalAvailableRoomNights()).isEqualTo(20);
        assertThat(s.occupiedRoomNights()).isEqualTo(6);
        assertThat(s.occupancyRatePercent()).isEqualTo(30.0);
        assertThat(s.totalRevenueMinor()).isEqualTo(72_000);
        assertThat(s.directRevenueMinor()).isEqualTo(40_000);
        assertThat(s.otaRevenueMinor()).isEqualTo(32_000);
        assertThat(s.adrMinor()).isEqualTo(12_000);
        assertThat(s.revParMinor()).isEqualTo(3_600);
        assertThat(s.estimatedOtaCommissionSavedMinor()).isEqualTo(6_000);
        assertThat(s.totalBookings()).isEqualTo(3);
        assertThat(s.cancelledBookings()).isEqualTo(1);
        assertThat(s.cancellationRatePercent()).isEqualTo(33.33);
        assertThat(s.avgLengthOfStay()).isEqualTo(3.0);

        var series = analytics.dailySeries(hotel.getId(), from, to);
        assertThat(series).hasSize(10);
        assertThat(series.get(0).occupancyPercent()).isEqualTo(50.0);
        assertThat(series.get(4).revenueMinor()).isZero();
        assertThat(analytics.channelBreakdown(hotel.getId(), from, to)).hasSize(2);
    }

    /**
     * Inserts a booking and its nightly rows directly.
     *
     * @param source    booking source
     * @param status    booking status
     * @param checkIn   first night
     * @param nights    length of stay
     * @param rateMinor price per night in minor units
     */
    private void booking(String source, String status, LocalDate checkIn, int nights, long rateMinor) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO bookings (id, hotel_id, room_type_id, booking_reference, source, status, check_in_date, check_out_date,
                    nights, guest_name, guest_email, guest_phone, currency, subtotal_minor, total_minor, payment_status,
                    confirmed_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'G', 'g@example.com', '1', 'GBP', ?, ?, 'PAID', now(), now(), now())
                """, id, hotel.getId(), roomType.getId(), "T-" + id.toString().substring(0, 20), source, status,
                Date.valueOf(checkIn), Date.valueOf(checkIn.plusDays(nights)), nights, nights * rateMinor, nights * rateMinor);
        for (int i = 0; i < nights; i++) {
            jdbc.update("INSERT INTO booking_nights (id, booking_id, hotel_id, room_type_id, stay_date, nightly_rate_minor) "
                            + "VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)",
                    id, hotel.getId(), roomType.getId(), Date.valueOf(checkIn.plusDays(i)), rateMinor);
        }
    }
}
