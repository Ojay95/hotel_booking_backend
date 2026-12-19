package com.techtide.stay.inventory;

import com.techtide.stay.common.RoomUnavailableException;
import com.techtide.stay.hotel.RoomType;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only class that changes {@code daily_inventory}. Every writer follows the same protocol:
 * provision missing rows, lock the rows in ascending date order, check, then update.
 * Because all writers lock in the same order they cannot deadlock on each other.
 */
@Service
public class InventoryService {
    /** The three counters of a daily_inventory row. */
    public enum Counter {
        BOOKED("booked_count"), HELD("held_count"), BLOCKED("blocked_count");

        private final String column;

        /** @param column database column backing this counter */
        Counter(String column) { this.column = column; }
    }

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    /**
     * @param jdbc   JDBC access, sharing the JPA transaction
     * @param events publisher for availability-change events
     */
    public InventoryService(JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.events = events;
    }

    /**
     * Creates any missing inventory rows for [from, to) and locks all of them, oldest night first.
     * Must run inside the caller's transaction; the locks are held until that transaction ends.
     *
     * @param type room type to lock
     * @param from first night, inclusive
     * @param to   end of range, exclusive
     * @return the locked rows keyed by night
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<LocalDate, DayInventory> lock(RoomType type, LocalDate from, LocalDate to) {
        jdbc.update("""
                INSERT INTO daily_inventory (id, hotel_id, room_type_id, stay_date, total_sellable, updated_at)
                SELECT gen_random_uuid(), ?, ?, d::date, ?, now()
                FROM generate_series(?::date, ?::date - 1, interval '1 day') AS d
                ORDER BY d
                ON CONFLICT (room_type_id, stay_date) DO NOTHING
                """, type.getHotelId(), type.getId(), type.getTotalUnits(), Date.valueOf(from), Date.valueOf(to));
        List<DayInventory> rows = jdbc.query("""
                SELECT * FROM daily_inventory
                WHERE room_type_id = ? AND stay_date >= ? AND stay_date < ?
                ORDER BY stay_date ASC
                FOR UPDATE
                """, (rs, i) -> new DayInventory(rs.getDate("stay_date").toLocalDate(), rs.getInt("total_sellable"),
                        rs.getInt("booked_count"), rs.getInt("held_count"), rs.getInt("blocked_count")),
                type.getId(), Date.valueOf(from), Date.valueOf(to));
        return rows.stream().collect(Collectors.toMap(DayInventory::date, Function.identity()));
    }

    /**
     * Reads current inventory without locking, for search results and the admin calendar.
     *
     * @param roomTypeId room type id
     * @param from       first night, inclusive
     * @param to         end of range, exclusive
     * @return existing rows keyed by night; nights never touched have no row
     */
    public Map<LocalDate, DayInventory> read(UUID roomTypeId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT * FROM daily_inventory
                WHERE room_type_id = ? AND stay_date >= ? AND stay_date < ?
                """, (rs, i) -> new DayInventory(rs.getDate("stay_date").toLocalDate(), rs.getInt("total_sellable"),
                        rs.getInt("booked_count"), rs.getInt("held_count"), rs.getInt("blocked_count")),
                roomTypeId, Date.valueOf(from), Date.valueOf(to))
                .stream().collect(Collectors.toMap(DayInventory::date, Function.identity()));
    }

    /**
     * Checks whether every night in already-locked rows can take more rooms.
     *
     * @param locked rows returned by {@link #lock}
     * @param from   first night, inclusive
     * @param to     end of range, exclusive
     * @param rooms  number of rooms wanted
     * @return true if all nights have at least that many rooms free
     */
    public boolean hasCapacity(Map<LocalDate, DayInventory> locked, LocalDate from, LocalDate to, int rooms) {
        return from.datesUntil(to).allMatch(d -> locked.get(d).available() >= rooms);
    }

    /**
     * Locks the range and adds rooms to a counter, failing if any night is short.
     *
     * @param type    room type
     * @param from    first night, inclusive
     * @param to      end of range, exclusive
     * @param rooms   number of rooms to take
     * @param counter counter to increment
     * @throws RoomUnavailableException if any night lacks capacity (HTTP 409)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(RoomType type, LocalDate from, LocalDate to, int rooms, Counter counter) {
        if (!hasCapacity(lock(type, from, to), from, to, rooms)) {
            throw new RoomUnavailableException("Not enough rooms available for " + from + " to " + to);
        }
        add(type, from, to, rooms, counter);
    }

    /**
     * Locks the range and subtracts rooms from a counter. The counter never goes below zero.
     *
     * @param type    room type
     * @param from    first night, inclusive
     * @param to      end of range, exclusive
     * @param rooms   number of rooms to give back
     * @param counter counter to decrement
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(RoomType type, LocalDate from, LocalDate to, int rooms, Counter counter) {
        lock(type, from, to);
        add(type, from, to, -rooms, counter);
    }

    /**
     * Moves rooms from held to booked in a single statement. Total usage does not change.
     *
     * @param type  room type
     * @param from  first night, inclusive
     * @param to    end of range, exclusive
     * @param rooms number of held rooms to convert
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void convertHoldToBooked(RoomType type, LocalDate from, LocalDate to, int rooms) {
        lock(type, from, to);
        jdbc.update("""
                UPDATE daily_inventory
                SET held_count = GREATEST(held_count - ?, 0), booked_count = booked_count + ?, updated_at = now()
                WHERE room_type_id = ? AND stay_date >= ? AND stay_date < ?
                """, rooms, rooms, type.getId(), Date.valueOf(from), Date.valueOf(to));
        changed(type, from, to);
    }

    /**
     * Applies a delta to one counter on rows the caller has already locked.
     *
     * @param type    room type
     * @param from    first night, inclusive
     * @param to      end of range, exclusive
     * @param delta   rooms to add (negative to subtract)
     * @param counter counter to change
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(RoomType type, LocalDate from, LocalDate to, int delta, Counter counter) {
        String c = counter.column;
        jdbc.update("UPDATE daily_inventory SET " + c + " = GREATEST(" + c + " + ?, 0), updated_at = now() "
                + "WHERE room_type_id = ? AND stay_date >= ? AND stay_date < ?",
                delta, type.getId(), Date.valueOf(from), Date.valueOf(to));
        changed(type, from, to);
    }

    /**
     * Propagates a change of a room type's unit count to current and future inventory rows.
     * The database check constraint rejects a reduction below what is already sold.
     *
     * @param type     room type whose {@code totalUnits} was changed
     * @param fromDate first night to update
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void resize(RoomType type, LocalDate fromDate) {
        jdbc.query("SELECT id FROM daily_inventory WHERE room_type_id = ? AND stay_date >= ? ORDER BY stay_date FOR UPDATE",
                (rs, i) -> rs.getString(1), type.getId(), Date.valueOf(fromDate));
        jdbc.update("UPDATE daily_inventory SET total_sellable = ?, updated_at = now() WHERE room_type_id = ? AND stay_date >= ?",
                type.getTotalUnits(), type.getId(), Date.valueOf(fromDate));
        changed(type, fromDate, fromDate.plusDays(365));
    }

    /**
     * Announces an availability change. Listeners run only after the transaction commits.
     *
     * @param type room type
     * @param from first night, inclusive
     * @param to   end of range, exclusive
     */
    private void changed(RoomType type, LocalDate from, LocalDate to) {
        events.publishEvent(new InventoryChangedEvent(type.getHotelId(), type.getId(), from, to));
    }
}
