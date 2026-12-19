package com.techtide.stay.channel;

import com.techtide.stay.hotel.RoomUnit;
import com.techtide.stay.hotel.RoomUnitRepository;
import com.techtide.stay.hotel.UnitStatus;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Works out which nights a physical room is busy because of this platform (bookings and manual blocks).
 * The iCal exporter publishes these nights, and the importer uses the same answer to recognise
 * those nights when an OTA echoes them back, so they are not counted twice.
 */
@Service
public class UnitCalendarService {
    private final JdbcTemplate jdbc;
    private final RoomUnitRepository units;

    /**
     * @param jdbc  JDBC access
     * @param units room unit data access
     */
    public UnitCalendarService(JdbcTemplate jdbc, RoomUnitRepository units) {
        this.jdbc = jdbc;
        this.units = units;
    }

    /**
     * Calculates the nights to publish as reserved for one unit: its own bookings and blocks, plus its
     * share of room-type demand that is not tied to a unit, handed out to free units in unit-code order.
     *
     * @param unit the physical room
     * @param from first night, inclusive
     * @param to   end of range, exclusive
     * @return busy nights in date order
     */
    public SortedSet<LocalDate> busyNights(RoomUnit unit, LocalDate from, LocalDate to) {
        Map<LocalDate, Set<UUID>> fixed = new HashMap<>();
        Map<LocalDate, Set<UUID>> external = new HashMap<>();
        Map<LocalDate, Integer> floating = new HashMap<>();
        UUID type = unit.getRoomTypeId();
        Date f = Date.valueOf(from), t = Date.valueOf(to);

        jdbc.query("""
                SELECT room_unit_id, check_in_date AS s, check_out_date AS e, rooms_count AS n FROM bookings
                WHERE room_type_id = ? AND status IN ('CONFIRMED','CHECKED_IN') AND check_in_date < ? AND check_out_date > ?
                UNION ALL
                SELECT room_unit_id, start_date, end_date, rooms_count FROM inventory_blocks
                WHERE room_type_id = ? AND start_date < ? AND end_date > ?
                """, rs -> {
            UUID u = rs.getObject("room_unit_id", UUID.class);
            LocalDate s = rs.getDate("s").toLocalDate(), e = rs.getDate("e").toLocalDate();
            for (LocalDate d = s.isBefore(from) ? from : s; d.isBefore(e) && d.isBefore(to); d = d.plusDays(1)) {
                if (u == null) {
                    floating.merge(d, rs.getInt("n"), Integer::sum);
                } else {
                    fixed.computeIfAbsent(d, k -> new HashSet<>()).add(u);
                }
            }
        }, type, t, f, type, t, f);

        jdbc.query("""
                SELECT e.room_unit_id, d AS night FROM external_calendar_blocks e, unnest(e.applied_dates) d
                WHERE e.room_type_id = ? AND e.room_unit_id IS NOT NULL AND d >= ? AND d < ?
                """, rs -> {
            external.computeIfAbsent(rs.getDate("night").toLocalDate(), k -> new HashSet<>())
                    .add(rs.getObject("room_unit_id", UUID.class));
        }, type, f, t);

        List<RoomUnit> siblings = units.findByRoomTypeIdOrderByUnitCodeAsc(type);
        SortedSet<LocalDate> busy = new TreeSet<>();
        for (LocalDate d = from; d.isBefore(to); d = d.plusDays(1)) {
            Set<UUID> own = fixed.getOrDefault(d, Set.of());
            if (own.contains(unit.getId())) {
                busy.add(d);
                continue;
            }
            int remaining = floating.getOrDefault(d, 0);
            for (RoomUnit s : siblings) {
                if (remaining == 0) break;
                if (s.getStatus() != UnitStatus.AVAILABLE || own.contains(s.getId())
                        || external.getOrDefault(d, Set.of()).contains(s.getId())) continue;
                if (s.getId().equals(unit.getId())) {
                    busy.add(d);
                    break;
                }
                remaining--;
            }
        }
        return busy;
    }
}
