package com.techtide.stay.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtide.stay.analytics.AnalyticsDtos.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.hotel.HotelRepository;
import com.techtide.stay.inventory.RateService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Hospitality reporting. All date ranges are inclusive of both {@code from} and {@code to}.
 * Revenue means accommodation revenue (nightly rates, excluding tax) of bookings that are
 * CONFIRMED, CHECKED_IN or CHECKED_OUT. A stay that straddles the range contributes only its nights inside it.
 */
@Service
public class AnalyticsService {
    private static final String OTA_SOURCES = "('BOOKING_COM','AIRBNB','EXPEDIA')";
    private static final String STAYED = "('CONFIRMED','CHECKED_IN','CHECKED_OUT')";

    private final JdbcTemplate jdbc;
    private final HotelRepository hotels;
    private final ObjectMapper json;

    /**
     * @param jdbc   JDBC access for aggregate queries
     * @param hotels hotel data access
     * @param json   serialiser for event metadata
     */
    public AnalyticsService(JdbcTemplate jdbc, HotelRepository hotels, ObjectMapper json) {
        this.jdbc = jdbc;
        this.hotels = hotels;
        this.json = json;
    }

    /**
     * Computes occupancy, revenue, ADR, RevPAR, commission saved and booking statistics.
     *
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return headline KPIs
     */
    public Summary summary(UUID hotelId, LocalDate from, LocalDate to) {
        long days = days(from, to);
        Hotel hotel = hotels.findById(hotelId).orElseThrow(() -> ApiException.notFound("Hotel"));
        long available = units(hotelId) * days;
        Date f = Date.valueOf(from), t = Date.valueOf(to);
        Map<String, Object> rev = jdbc.queryForMap("""
                SELECT COALESCE(SUM(n.rooms_count), 0) AS occupied,
                       COALESCE(SUM(n.nightly_rate_minor * n.rooms_count), 0) AS total,
                       COALESCE(SUM(n.nightly_rate_minor * n.rooms_count) FILTER (WHERE b.source NOT IN %s), 0) AS direct
                FROM booking_nights n JOIN bookings b ON b.id = n.booking_id
                WHERE n.hotel_id = ? AND n.stay_date BETWEEN ? AND ? AND b.status IN %s
                """.formatted(OTA_SOURCES, STAYED), hotelId, f, t);
        long occupied = num(rev.get("occupied"));
        long total = num(rev.get("total"));
        long direct = num(rev.get("direct"));
        Map<String, Object> stats = jdbc.queryForMap("""
                SELECT COUNT(*) AS total,
                       COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled,
                       COALESCE(AVG(GREATEST(check_in_date - (created_at AT TIME ZONE ?)::date, 0)) FILTER (WHERE status IN %1$s), 0) AS lead,
                       COALESCE(AVG(nights) FILTER (WHERE status IN %1$s), 0) AS los
                FROM bookings
                WHERE hotel_id = ? AND check_in_date BETWEEN ? AND ? AND confirmed_at IS NOT NULL
                """.formatted(STAYED), hotel.getTimezone(), hotelId, f, t);
        long bookings = num(stats.get("total"));
        long cancelled = num(stats.get("cancelled"));
        return new Summary(available, occupied, percent(occupied, available), total, direct, total - direct,
                divide(total, occupied), divide(total, available),
                RateService.percentOf(direct, hotel.getOtaCommissionBaselinePercent()),
                bookings, cancelled, percent(cancelled, bookings), dec(stats.get("lead")), dec(stats.get("los")));
    }

    /**
     * Computes per-night occupancy, revenue and ADR, including nights with no bookings.
     *
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return one point per night in date order
     */
    public List<DailyPoint> dailySeries(UUID hotelId, LocalDate from, LocalDate to) {
        days(from, to);
        long units = units(hotelId);
        return jdbc.query("""
                SELECT d::date AS day, COALESCE(x.occupied, 0) AS occupied,
                       COALESCE(x.total, 0) AS total, COALESCE(x.direct, 0) AS direct
                FROM generate_series(?::date, ?::date, interval '1 day') d
                LEFT JOIN (
                    SELECT n.stay_date, SUM(n.rooms_count) AS occupied,
                           SUM(n.nightly_rate_minor * n.rooms_count) AS total,
                           SUM(n.nightly_rate_minor * n.rooms_count) FILTER (WHERE b.source NOT IN %s) AS direct
                    FROM booking_nights n JOIN bookings b ON b.id = n.booking_id
                    WHERE n.hotel_id = ? AND n.stay_date BETWEEN ? AND ? AND b.status IN %s
                    GROUP BY n.stay_date
                ) x ON x.stay_date = d::date
                ORDER BY d
                """.formatted(OTA_SOURCES, STAYED), (rs, i) -> {
            long total = rs.getLong("total"), direct = rs.getLong("direct"), occupied = rs.getLong("occupied");
            return new DailyPoint(rs.getDate("day").toLocalDate(), percent(occupied, units), total, direct,
                    total - direct, divide(total, occupied));
        }, Date.valueOf(from), Date.valueOf(to), hotelId, Date.valueOf(from), Date.valueOf(to));
    }

    /**
     * Groups bookings, room nights and revenue by booking source.
     *
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return one row per source with activity, highest revenue first
     */
    public List<ChannelRow> channelBreakdown(UUID hotelId, LocalDate from, LocalDate to) {
        days(from, to);
        return jdbc.query("""
                SELECT b.source, COUNT(DISTINCT b.id) AS bookings, SUM(n.rooms_count) AS room_nights,
                       SUM(n.nightly_rate_minor * n.rooms_count) AS revenue
                FROM booking_nights n JOIN bookings b ON b.id = n.booking_id
                WHERE n.hotel_id = ? AND n.stay_date BETWEEN ? AND ? AND b.status IN %s
                GROUP BY b.source ORDER BY revenue DESC
                """.formatted(STAYED),
                (rs, i) -> new ChannelRow(rs.getString("source"), rs.getLong("bookings"), rs.getLong("room_nights"), rs.getLong("revenue")),
                hotelId, Date.valueOf(from), Date.valueOf(to));
    }

    /**
     * Counts widget events per funnel step, using day boundaries in the hotel's time zone.
     *
     * @param hotelId hotel id
     * @param from    first day, inclusive
     * @param to      last day, inclusive
     * @return counts for all five steps
     */
    public Funnel funnel(UUID hotelId, LocalDate from, LocalDate to) {
        days(from, to);
        Hotel hotel = hotels.findById(hotelId).orElseThrow(() -> ApiException.notFound("Hotel"));
        ZoneId zone = ZoneId.of(hotel.getTimezone());
        Map<String, Long> counts = new HashMap<>();
        jdbc.query("""
                SELECT event_type, COUNT(*) AS c FROM analytics_events
                WHERE hotel_id = ? AND created_at >= ? AND created_at < ?
                GROUP BY event_type
                """, rs -> {
            counts.put(rs.getString("event_type"), rs.getLong("c"));
        }, hotelId, java.sql.Timestamp.from(from.atStartOfDay(zone).toInstant()),
                java.sql.Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant()));
        return new Funnel(counts.getOrDefault("WIDGET_LOAD", 0L), counts.getOrDefault("SEARCH", 0L),
                counts.getOrDefault("ROOM_SELECT", 0L), counts.getOrDefault("CHECKOUT_START", 0L),
                counts.getOrDefault("BOOKING_COMPLETE", 0L));
    }

    /**
     * Stores one widget funnel event.
     *
     * @param hotelId hotel id
     * @param event   the event
     */
    public void record(UUID hotelId, EventRequest event) {
        try {
            String metadata = json.writeValueAsString(event.metadata() == null ? Map.of() : event.metadata());
            if (metadata.length() > 4096) {
                throw ApiException.badRequest("metadata is limited to 4 KB");
            }
            jdbc.update("""
                    INSERT INTO analytics_events (id, hotel_id, event_type, session_id, room_type_id, metadata, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?::uuid, ?::jsonb, now())
                    """, hotelId, event.eventType().name(), event.sessionId(),
                    event.roomTypeId() == null ? null : event.roomTypeId().toString(), metadata);
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("metadata is not valid JSON");
        }
    }

    /**
     * @param hotelId hotel id
     * @return total units across the hotel's active room types
     */
    private long units(UUID hotelId) {
        Long n = jdbc.queryForObject("SELECT COALESCE(SUM(total_units), 0) FROM room_types WHERE hotel_id = ? AND is_active",
                Long.class, hotelId);
        return n == null ? 0 : n;
    }

    /**
     * @param from first day, inclusive
     * @param to   last day, inclusive
     * @return number of days in the range, validated to be 1..1100
     */
    private long days(LocalDate from, LocalDate to) {
        long n = ChronoUnit.DAYS.between(from, to) + 1;
        if (n < 1 || n > 1100) {
            throw ApiException.badRequest("'to' must be on or after 'from', and the range at most 1100 days");
        }
        return n;
    }

    /**
     * @param v a numeric database value
     * @return the value as a long
     */
    private long num(Object v) { return ((Number) v).longValue(); }

    /**
     * @param v a numeric database value
     * @return the value rounded to two decimal places
     */
    private double dec(Object v) {
        return new BigDecimal(v.toString()).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /**
     * @param part  numerator
     * @param whole denominator
     * @return part as a percentage of whole to two decimals, or 0 when whole is 0
     */
    private double percent(long part, long whole) {
        return whole == 0 ? 0 : BigDecimal.valueOf(part * 100).divide(BigDecimal.valueOf(whole), 2, RoundingMode.HALF_UP).doubleValue();
    }

    /**
     * @param amount  amount in minor units
     * @param divisor divisor
     * @return the rounded quotient in minor units, or 0 when the divisor is 0
     */
    private long divide(long amount, long divisor) {
        return divisor == 0 ? 0 : BigDecimal.valueOf(amount).divide(BigDecimal.valueOf(divisor), 0, RoundingMode.HALF_UP).longValue();
    }
}
