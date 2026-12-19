package com.techtide.stay.booking;

import com.techtide.stay.booking.BookingDtos.*;
import com.techtide.stay.security.HotelAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** REST endpoints for hotel staff to view and manage bookings. */
@RestController
@RequestMapping("/api/admin/hotels/{hotelId}/bookings")
@HotelAccess
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: Bookings")
public class BookingAdminController {
    /** One page of bookings, with a stable JSON shape for client generation. */
    public record BookingPage(List<AdminBookingView> items, int page, int size, long totalItems, int totalPages) {}

    private final BookingService service;

    /** @param service booking state machine */
    public BookingAdminController(BookingService service) {
        this.service = service;
    }

    /**
     * @param hotelId hotel id
     * @param status  optional status filter
     * @param source  optional source filter
     * @param from    optional: only stays ending after this date
     * @param to      optional: only stays starting on or before this date
     * @param q       optional text search on reference, guest name and email
     * @param page    zero-based page number
     * @param size    page size, 1 to 100
     * @return one page of bookings, newest first
     */
    @GetMapping
    @Operation(summary = "Search bookings, paginated")
    public BookingPage list(@PathVariable UUID hotelId,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) BookingSource source,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<Booking> result = service.search(hotelId, status, source, from, to, q,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        return new BookingPage(result.getContent().stream().map(AdminBookingView::of).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    /**
     * @param hotelId hotel id
     * @param req     stay and guest details
     * @return the confirmed booking
     */
    @PostMapping("/walk-in")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a walk-in or phone booking")
    public AdminBookingView walkIn(@PathVariable UUID hotelId, @Valid @RequestBody WalkInRequest req) {
        return AdminBookingView.of(service.walkIn(hotelId, req));
    }

    /**
     * @param hotelId   hotel id
     * @param bookingId booking id
     * @param req       action to perform
     * @return the updated booking
     */
    @PatchMapping("/{bookingId}/status")
    @Operation(summary = "Assign unit, check in, check out, cancel, mark no-show or mark paid")
    public AdminBookingView status(@PathVariable UUID hotelId, @PathVariable UUID bookingId, @Valid @RequestBody StatusUpdateRequest req) {
        return AdminBookingView.of(service.updateStatus(hotelId, bookingId, req));
    }
}
