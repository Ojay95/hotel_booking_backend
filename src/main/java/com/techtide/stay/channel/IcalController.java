package com.techtide.stay.channel;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Public iCal export feed, secured by an unguessable per-room token. */
@RestController
@Tag(name = "Public: iCal")
public class IcalController {
    private final IcalExportService service;

    /** @param service feed generator */
    public IcalController(IcalExportService service) {
        this.service = service;
    }

    /**
     * @param exportToken the room unit's secret token
     * @return the room's reserved nights as an RFC 5545 calendar
     */
    @GetMapping("/api/public/ical/{exportToken}.ics")
    @Operation(summary = "Reserved nights for one physical room, to paste into Booking.com or Airbnb")
    public ResponseEntity<byte[]> feed(@PathVariable UUID exportToken) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache")
                .body(service.export(exportToken).getBytes(StandardCharsets.UTF_8));
    }
}
