package com.techtide.stay.channel;

import com.techtide.stay.common.ApiException;
import com.techtide.stay.hotel.MemberRole;
import com.techtide.stay.hotel.RoomTypeRepository;
import com.techtide.stay.hotel.RoomUnitRepository;
import com.techtide.stay.security.HotelAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

/** REST endpoints for managing a hotel's OTA connections. */
@RestController
@RequestMapping("/api/admin/hotels/{hotelId}/ota-connections")
@HotelAccess(MemberRole.MANAGER)
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: OTA connections")
public class OtaController {
    /** Create or update a connection. Room type, unit, channel and mode are fixed after creation. */
    public record ConnectionRequest(@NotNull UUID roomTypeId, UUID roomUnitId, @NotNull Channel channel,
            @NotNull SyncMode syncMode, String importIcalUrl, String externalPropertyId, String externalRoomId,
            Boolean isEnabled) {}

    /** A connection as returned by the API. {@code importIcalUrl} is masked; the real feed URL is never returned. */
    public record ConnectionView(UUID id, UUID roomTypeId, UUID roomUnitId, Channel channel, SyncMode syncMode,
            String importIcalUrl, String externalPropertyId, String externalRoomId, boolean isEnabled,
            Instant lastSyncedAt, SyncStatus lastSyncStatus, String lastSyncError, ConnectivityProvider provider) {
        /**
         * @param c connection entity
         * @return the API view of the connection
         */
        static ConnectionView of(OtaConnection c) {
            return new ConnectionView(c.getId(), c.getRoomTypeId(), c.getRoomUnitId(), c.getChannel(), c.getSyncMode(),
                    FeedUrlService.mask(c), c.getExternalPropertyId(), c.getExternalRoomId(), c.isEnabled(),
                    c.getLastSyncedAt(), c.getLastSyncStatus(), c.getLastSyncError(), c.getProvider());
        }
    }

    private final OtaConnectionRepository connections;
    private final RoomTypeRepository roomTypes;
    private final RoomUnitRepository units;
    private final IcalSyncService sync;
    private final IcalFetcher fetcher;
    private final FeedUrlService feedUrls;
    private final TransactionTemplate tx;

    /**
     * @param connections connection data access
     * @param roomTypes   room type data access
     * @param units       room unit data access
     * @param sync        iCal diff engine
     * @param fetcher     used to validate feed URLs
     * @param feedUrls    encrypts feed URLs and produces masked display values
     * @param tx          programmatic transactions
     */
    public OtaController(OtaConnectionRepository connections, RoomTypeRepository roomTypes, RoomUnitRepository units,
                         IcalSyncService sync, IcalFetcher fetcher, FeedUrlService feedUrls, TransactionTemplate tx) {
        this.connections = connections;
        this.roomTypes = roomTypes;
        this.units = units;
        this.sync = sync;
        this.fetcher = fetcher;
        this.feedUrls = feedUrls;
        this.tx = tx;
    }

    /**
     * @param hotelId hotel id
     * @return all of the hotel's connections
     */
    @GetMapping
    @Operation(summary = "List OTA connections")
    public List<ConnectionView> list(@PathVariable UUID hotelId) {
        return connections.findByHotelIdOrderByCreatedAtAsc(hotelId).stream().map(ConnectionView::of).toList();
    }

    /**
     * @param hotelId hotel id
     * @param connId  connection id
     * @return one connection
     */
    @GetMapping("/{connId}")
    @Operation(summary = "Get an OTA connection")
    public ConnectionView get(@PathVariable UUID hotelId, @PathVariable UUID connId) {
        return ConnectionView.of(find(hotelId, connId));
    }

    /**
     * @param hotelId hotel id
     * @param req     connection details
     * @return the created connection
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Connect an iCal feed or a channel manager mapping")
    public ConnectionView create(@PathVariable UUID hotelId, @Valid @RequestBody ConnectionRequest req) {
        roomTypes.findByIdAndHotelId(req.roomTypeId(), hotelId).orElseThrow(() -> ApiException.notFound("Room type"));
        if (req.roomUnitId() != null) {
            units.findByIdAndHotelId(req.roomUnitId(), hotelId)
                    .filter(u -> u.getRoomTypeId().equals(req.roomTypeId()))
                    .orElseThrow(() -> ApiException.notFound("Room unit"));
        }
        OtaConnection c = new OtaConnection();
        c.setHotelId(hotelId);
        c.setRoomTypeId(req.roomTypeId());
        c.setRoomUnitId(req.roomUnitId());
        c.setChannel(req.channel());
        c.setSyncMode(req.syncMode());
        c.setProvider(req.syncMode() == SyncMode.ICAL ? ConnectivityProvider.ICAL : ConnectivityProvider.CHANNEX);
        fill(c, req);
        return ConnectionView.of(connections.save(c));
    }

    /**
     * Updates a connection's URL, external ids or enabled flag. Disabling releases its imported blocks.
     *
     * @param hotelId hotel id
     * @param connId  connection id
     * @param req     new values
     * @return the updated connection
     */
    @PutMapping("/{connId}")
    @Operation(summary = "Update an OTA connection")
    public ConnectionView update(@PathVariable UUID hotelId, @PathVariable UUID connId, @Valid @RequestBody ConnectionRequest req) {
        find(hotelId, connId);
        return tx.execute(s -> {
            OtaConnection c = connections.findByIdForUpdate(connId).orElseThrow(() -> ApiException.notFound("Connection"));
            fill(c, req);
            if (!c.isEnabled()) {
                sync.releaseAll(c);
            }
            return ConnectionView.of(c);
        });
    }

    /**
     * Deletes a connection after releasing every night its feed had blocked.
     *
     * @param hotelId hotel id
     * @param connId  connection id
     */
    @DeleteMapping("/{connId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an OTA connection and release its blocked nights")
    public void delete(@PathVariable UUID hotelId, @PathVariable UUID connId) {
        find(hotelId, connId);
        tx.executeWithoutResult(s -> {
            OtaConnection c = connections.findByIdForUpdate(connId).orElseThrow(() -> ApiException.notFound("Connection"));
            sync.releaseAll(c);
            connections.delete(c);
        });
    }

    /**
     * @param hotelId hotel id
     * @param connId  connection id
     * @return the connection with the outcome of this sync
     */
    @PostMapping("/{connId}/sync-now")
    @Operation(summary = "Import this connection's iCal feed immediately")
    public ConnectionView syncNow(@PathVariable UUID hotelId, @PathVariable UUID connId) {
        find(hotelId, connId);
        return ConnectionView.of(sync.sync(connId));
    }

    /**
     * Copies and validates the editable fields.
     *
     * @param c   connection to modify
     * @param req incoming values
     */
    private void fill(OtaConnection c, ConnectionRequest req) {
        if (c.getSyncMode() == SyncMode.ICAL) {
            String incoming = req.importIcalUrl();
            boolean keepCurrent = incoming == null || incoming.isBlank() || feedUrls.isMask(c, incoming);
            if (keepCurrent) {
                // Clients receive a masked URL, so an edit that echoes it back means "leave the URL unchanged".
                if (!feedUrls.has(c)) {
                    throw ApiException.badRequest("importIcalUrl is required for ICAL connections");
                }
            } else {
                fetcher.validate(incoming);
                feedUrls.store(c, incoming);
            }
        } else if (req.externalPropertyId() == null || req.externalRoomId() == null) {
            throw ApiException.badRequest("externalPropertyId and externalRoomId are required for CHANNEL_API connections");
        }
        c.setExternalPropertyId(req.externalPropertyId());
        c.setExternalRoomId(req.externalRoomId());
        c.setEnabled(req.isEnabled() == null || req.isEnabled());
    }

    /**
     * @param hotelId hotel id
     * @param connId  connection id
     * @return the connection if it belongs to the hotel, or a 404 failure
     */
    private OtaConnection find(UUID hotelId, UUID connId) {
        return connections.findByIdAndHotelId(connId, hotelId).orElseThrow(() -> ApiException.notFound("Connection"));
    }
}
