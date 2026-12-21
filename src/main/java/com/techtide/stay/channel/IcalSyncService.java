package com.techtide.stay.channel;

import static com.techtide.stay.inventory.InventoryService.Counter.BLOCKED;

import com.techtide.stay.channel.IcalParser.Event;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.hotel.*;
import com.techtide.stay.inventory.DayInventory;
import com.techtide.stay.inventory.InventoryService;
import com.techtide.stay.notification.NotificationService;
import java.io.IOException;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Imports OTA .ics feeds and reconciles them with {@code daily_inventory.blocked_count}. */
@Service
public class IcalSyncService {
    private static final Logger log = LoggerFactory.getLogger(IcalSyncService.class);

    /**
     * A stored feed event.
     *
     * @param id      row id
     * @param start   first night, inclusive
     * @param end     end of range, exclusive
     * @param applied nights on which this event currently holds a blocked room
     */
    private record Stored(UUID id, LocalDate start, LocalDate end, SortedSet<LocalDate> applied) {}

    private final OtaConnectionRepository connections;
    private final RoomTypeRepository roomTypes;
    private final RoomUnitRepository units;
    private final HotelRepository hotels;
    private final InventoryService inventory;
    private final UnitCalendarService calendars;
    private final NotificationService notifications;
    private final IcalFetcher fetcher;
    private final FeedUrlService feedUrls;
    private final IcalParser parser;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    /**
     * @param connections   connection data access
     * @param roomTypes     room type data access
     * @param units         room unit data access
     * @param hotels        hotel data access
     * @param inventory     inventory locking service
     * @param calendars     busy-night calculation, for echo detection
     * @param notifications hotel alerts
     * @param fetcher       feed downloader
     * @param feedUrls      decrypts stored feed URLs
     * @param parser        feed parser
     * @param jdbc          JDBC access for stored events
     * @param tx            programmatic transactions, so the download happens outside any transaction
     * @param clock         time source
     */
    public IcalSyncService(OtaConnectionRepository connections, RoomTypeRepository roomTypes, RoomUnitRepository units,
            HotelRepository hotels, InventoryService inventory, UnitCalendarService calendars,
            NotificationService notifications, IcalFetcher fetcher, FeedUrlService feedUrls, IcalParser parser,
            JdbcTemplate jdbc, TransactionTemplate tx, Clock clock) {
        this.connections = connections;
        this.roomTypes = roomTypes;
        this.units = units;
        this.hotels = hotels;
        this.inventory = inventory;
        this.calendars = calendars;
        this.notifications = notifications;
        this.fetcher = fetcher;
        this.feedUrls = feedUrls;
        this.parser = parser;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /**
     * Downloads one connection's feed and applies the differences. A failed download or parse changes
     * no inventory; it is recorded on the connection instead.
     *
     * @param connectionId connection to sync
     * @return the connection with its updated sync status
     */
    public OtaConnection sync(UUID connectionId) {
        OtaConnection snapshot = connections.findById(connectionId).orElseThrow(() -> ApiException.notFound("Connection"));
        if (snapshot.getSyncMode() != SyncMode.ICAL || !snapshot.isEnabled() || !feedUrls.has(snapshot)) {
            throw ApiException.badRequest("Connection is not an enabled iCal import");
        }
        try {
            byte[] ics = fetcher.fetch(feedUrls.plain(snapshot));
            Hotel hotel = hotels.findById(snapshot.getHotelId()).orElseThrow();
            ZoneId zone = ZoneId.of(hotel.getTimezone());
            LocalDate today = LocalDate.now(clock.withZone(zone));
            Map<String, Event> events = parser.parse(ics, zone, today, today.plusDays(365));
            return tx.execute(s -> apply(connectionId, events));
        } catch (IOException | RuntimeException e) {
            log.warn("iCal sync failed for connection {}: {}", connectionId, e.toString());
            return tx.execute(s -> {
                OtaConnection c = connections.findByIdForUpdate(connectionId).orElseThrow();
                c.setLastSyncedAt(clock.instant());
                c.setLastSyncStatus(SyncStatus.ERROR);
                c.setLastSyncError(e.getMessage());
                return c;
            });
        }
    }

    /**
     * Diffs parsed events against stored ones. Runs inside one transaction holding the connection row
     * lock and the inventory row locks for every night that could change.
     *
     * @param connectionId connection being synced
     * @param incoming     events from the feed, keyed by UID
     * @return the updated connection
     */
    private OtaConnection apply(UUID connectionId, Map<String, Event> incoming) {
        OtaConnection c = connections.findByIdForUpdate(connectionId).orElseThrow(() -> ApiException.notFound("Connection"));
        if (!c.isEnabled()) {
            return c;
        }
        RoomType type = roomTypes.findById(c.getRoomTypeId()).orElseThrow();
        Map<String, Stored> stored = load(connectionId);

        LocalDate min = null, max = null;
        for (Stored s : stored.values()) {
            for (LocalDate d : s.applied()) {
                if (min == null || d.isBefore(min)) min = d;
                if (max == null || !d.isBefore(max)) max = d.plusDays(1);
            }
        }
        for (Event e : incoming.values()) {
            if (min == null || e.start().isBefore(min)) min = e.start();
            if (max == null || e.end().isAfter(max)) max = e.end();
        }
        Map<LocalDate, DayInventory> locked = min == null ? Map.of() : inventory.lock(type, min, max);
        Map<LocalDate, Integer> free = new HashMap<>();
        locked.forEach((d, row) -> free.put(d, row.available()));

        // 1. Events that vanished from the feed: give their nights back and forget them.
        for (Map.Entry<String, Stored> entry : stored.entrySet()) {
            if (!incoming.containsKey(entry.getKey())) {
                for (LocalDate d : entry.getValue().applied()) {
                    release(type, d, free);
                }
                jdbc.update("DELETE FROM external_calendar_blocks WHERE id = ?", entry.getValue().id());
            }
        }

        // 2. New, changed and unchanged events.
        RoomUnit unit = c.getRoomUnitId() == null ? null : units.findById(c.getRoomUnitId()).orElse(null);
        for (Event e : incoming.values()) {
            Stored old = stored.get(e.uid());
            SortedSet<LocalDate> applied = new TreeSet<>();
            if (old != null) {
                for (LocalDate d : old.applied()) {
                    if (!d.isBefore(e.start()) && d.isBefore(e.end())) applied.add(d);
                    else release(type, d, free);
                }
            }
            Set<LocalDate> ours = unit == null ? Set.of() : calendars.busyNights(unit, e.start(), e.end());
            List<LocalDate> soldOut = new ArrayList<>();
            for (LocalDate d = e.start(); d.isBefore(e.end()); d = d.plusDays(1)) {
                if (applied.contains(d) || ours.contains(d) || (unit != null && blockedByOtherEvent(unit.getId(), d))) {
                    continue;
                }
                if (free.getOrDefault(d, 0) < 1) {
                    soldOut.add(d);
                    continue;
                }
                inventory.add(type, d, d.plusDays(1), 1, BLOCKED);
                free.merge(d, -1, Integer::sum);
                applied.add(d);
            }
            // Start dates of running events are clipped to today, so only a move earlier counts as a change.
            boolean newOrChanged = old == null || e.start().isBefore(old.start()) || !e.end().equals(old.end());
            if (newOrChanged && !soldOut.isEmpty()) {
                alert(c, e, "no rooms were left on " + soldOut);
            }
            if (newOrChanged && unit != null && partiallyOverlapsBooking(unit.getId(), e)) {
                alert(c, e, "it overlaps a direct booking on unit " + unit.getUnitCode());
            }
            jdbc.update("""
                    INSERT INTO external_calendar_blocks
                        (id, ota_connection_id, hotel_id, room_type_id, room_unit_id, external_uid, start_date, end_date, summary, last_seen_at, applied_dates)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?::uuid, ?, ?, ?, ?, now(), ?::date[])
                    ON CONFLICT (ota_connection_id, external_uid) DO UPDATE
                    SET start_date = EXCLUDED.start_date, end_date = EXCLUDED.end_date, summary = EXCLUDED.summary,
                        last_seen_at = EXCLUDED.last_seen_at, applied_dates = EXCLUDED.applied_dates
                    """, connectionId, c.getHotelId(), c.getRoomTypeId(),
                    c.getRoomUnitId() == null ? null : c.getRoomUnitId().toString(), e.uid(),
                    Date.valueOf(e.start()), Date.valueOf(e.end()), e.summary(),
                    "{" + String.join(",", applied.stream().map(LocalDate::toString).toList()) + "}");
        }
        c.setLastSyncedAt(clock.instant());
        c.setLastSyncStatus(SyncStatus.SUCCESS);
        c.setLastSyncError(null);
        return c;
    }

    /**
     * Releases every night held by a connection's events and deletes the events. Call before a
     * connection is disabled or deleted, otherwise its blocks would never be freed.
     *
     * @param c the connection, row-locked by the caller's transaction
     */
    public void releaseAll(OtaConnection c) {
        Map<String, Stored> stored = load(c.getId());
        SortedSet<LocalDate> all = new TreeSet<>();
        stored.values().forEach(s -> all.addAll(s.applied()));
        if (!all.isEmpty()) {
            RoomType type = roomTypes.findById(c.getRoomTypeId()).orElseThrow();
            inventory.lock(type, all.first(), all.last().plusDays(1));
            for (Stored s : stored.values()) {
                s.applied().forEach(d -> inventory.add(type, d, d.plusDays(1), -1, BLOCKED));
            }
        }
        jdbc.update("DELETE FROM external_calendar_blocks WHERE ota_connection_id = ?", c.getId());
    }

    /**
     * Gives back one blocked room on one night.
     *
     * @param type room type
     * @param d    the night
     * @param free running free-room count for locked nights, updated in place
     */
    private void release(RoomType type, LocalDate d, Map<LocalDate, Integer> free) {
        inventory.add(type, d, d.plusDays(1), -1, BLOCKED);
        free.merge(d, 1, Integer::sum);
    }

    /**
     * @param connectionId connection id
     * @return the connection's stored events keyed by UID
     */
    private Map<String, Stored> load(UUID connectionId) {
        Map<String, Stored> out = new HashMap<>();
        jdbc.query("SELECT * FROM external_calendar_blocks WHERE ota_connection_id = ?", rs -> {
            SortedSet<LocalDate> applied = new TreeSet<>();
            for (Object o : (Object[]) rs.getArray("applied_dates").getArray()) {
                applied.add(((Date) o).toLocalDate());
            }
            out.put(rs.getString("external_uid"), new Stored(rs.getObject("id", UUID.class),
                    rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(), applied));
        }, connectionId);
        return out;
    }

    /**
     * @param unitId physical room
     * @param d      the night
     * @return true if some stored feed event already blocks this room on this night
     */
    private boolean blockedByOtherEvent(UUID unitId, LocalDate d) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM external_calendar_blocks WHERE room_unit_id = ? AND ? = ANY(applied_dates))",
                Boolean.class, unitId, Date.valueOf(d)));
    }

    /**
     * @param unitId physical room
     * @param e      feed event
     * @return true if a booking on the room overlaps the event without having identical dates (identical = echo)
     */
    private boolean partiallyOverlapsBooking(UUID unitId, Event e) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM bookings
                WHERE room_unit_id = ? AND status IN ('CONFIRMED','CHECKED_IN')
                  AND check_in_date < ? AND check_out_date > ? AND (check_in_date <> ? OR check_out_date <> ?))
                """, Boolean.class, unitId, Date.valueOf(e.end()), Date.valueOf(e.start()),
                Date.valueOf(e.start()), Date.valueOf(e.end())));
    }

    /**
     * Raises an OTA_CONFLICT alert for the hotel.
     *
     * @param c      the connection
     * @param e      the conflicting event
     * @param reason what is wrong
     */
    private void alert(OtaConnection c, Event e, String reason) {
        notifications.alertHotel(c.getHotelId(), "OTA_CONFLICT", c.getChannel() + " reports a reservation from "
                + e.start() + " to " + e.end() + " but " + reason + ". Please check for a double booking.");
    }
}
