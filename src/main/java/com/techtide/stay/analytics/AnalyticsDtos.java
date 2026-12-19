package com.techtide.stay.analytics;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Request and response bodies for analytics endpoints. */
public final class AnalyticsDtos {
    /** Holder class, not instantiable. */
    private AnalyticsDtos() {}

    /** Headline KPIs for a date range. */
    public record Summary(long totalAvailableRoomNights, long occupiedRoomNights, double occupancyRatePercent,
            long totalRevenueMinor, long directRevenueMinor, long otaRevenueMinor, long adrMinor, long revParMinor,
            long estimatedOtaCommissionSavedMinor, long totalBookings, long cancelledBookings,
            double cancellationRatePercent, double avgLeadTimeDays, double avgLengthOfStay) {}

    /** KPIs for a single night. */
    public record DailyPoint(LocalDate date, double occupancyPercent, long revenueMinor, long directRevenueMinor,
            long otaRevenueMinor, long adrMinor) {}

    /** Totals for one booking source. */
    public record ChannelRow(String source, long bookings, long roomNights, long revenueMinor) {}

    /** Event counts for each funnel step. */
    public record Funnel(long WIDGET_LOAD, long SEARCH, long ROOM_SELECT, long CHECKOUT_START, long BOOKING_COMPLETE) {}

    /** Funnel stages the widget can report. */
    public enum EventType { WIDGET_LOAD, SEARCH, ROOM_SELECT, CHECKOUT_START, BOOKING_COMPLETE }

    /** A funnel event sent by the widget. */
    public record EventRequest(@NotNull EventType eventType, @NotBlank @Size(max = 128) String sessionId,
            UUID roomTypeId, Map<String, Object> metadata) {}
}
