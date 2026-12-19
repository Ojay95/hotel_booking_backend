package com.techtide.stay.analytics;

import com.techtide.stay.analytics.AnalyticsDtos.*;
import com.techtide.stay.hotel.MemberRole;
import com.techtide.stay.security.HotelAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

/** REST endpoints for hotel performance reporting. */
@RestController
@RequestMapping("/api/admin/hotels/{hotelId}/analytics")
@HotelAccess(MemberRole.MANAGER)
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: Analytics")
public class AnalyticsController {
    private final AnalyticsService service;

    /** @param service reporting service */
    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    /**
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return headline KPIs
     */
    @GetMapping("/summary")
    @Operation(summary = "Occupancy, ADR, RevPAR, revenue split and commission saved")
    public Summary summary(@PathVariable UUID hotelId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.summary(hotelId, from, to);
    }

    /**
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return one KPI point per night
     */
    @GetMapping("/daily-series")
    @Operation(summary = "Daily occupancy, revenue and ADR")
    public List<DailyPoint> daily(@PathVariable UUID hotelId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.dailySeries(hotelId, from, to);
    }

    /**
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return totals per booking source
     */
    @GetMapping("/channel-breakdown")
    @Operation(summary = "Bookings, room nights and revenue by source")
    public List<ChannelRow> channels(@PathVariable UUID hotelId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.channelBreakdown(hotelId, from, to);
    }

    /**
     * @param hotelId hotel id
     * @param from    first day, inclusive
     * @param to      last day, inclusive
     * @return widget funnel counts
     */
    @GetMapping("/funnel")
    @Operation(summary = "Widget conversion funnel")
    public Funnel funnel(@PathVariable UUID hotelId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.funnel(hotelId, from, to);
    }
}
