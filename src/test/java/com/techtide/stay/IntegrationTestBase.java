package com.techtide.stay;

import com.techtide.stay.booking.BookingDtos.HoldRequest;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.*;
import com.techtide.stay.inventory.InventoryService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;

/** Shared fixture: one real PostgreSQL 16 container, and a fresh hotel and room type for every test. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTestBase {
    /** Started once and shared by all test classes; Testcontainers removes it when the JVM exits. */
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected HotelRepository hotels;
    @Autowired protected RoomTypeRepository roomTypes;
    @Autowired protected RoomUnitRepository units;
    @Autowired protected InventoryService inventory;

    protected Hotel hotel;
    protected RoomType roomType;

    /** Creates an isolated hotel with a single-unit room type before each test. */
    @BeforeEach
    void createHotel() {
        Hotel h = new Hotel();
        String id = UUID.randomUUID().toString();
        h.setName("Test Hotel");
        h.setSlug("test-" + id);
        h.setTimezone("UTC");
        h.setContactEmail("owner@example.com");
        h.setContactPhone("+440000000000");
        h.setWidgetPublicKey(Tokens.random("pk_live_"));
        hotel = hotels.save(h);
        roomType = createRoomType(1);
    }

    /**
     * @param totalUnits number of sellable rooms
     * @return a saved room type at 100.00 per night, belonging to the test hotel
     */
    protected RoomType createRoomType(int totalUnits) {
        RoomType t = new RoomType();
        t.setHotelId(hotel.getId());
        t.setName("Double");
        t.setSlug("double-" + UUID.randomUUID());
        t.setBaseNightlyRateMinor(10_000);
        t.setTotalUnits(totalUnits);
        return roomTypes.save(t);
    }

    /**
     * @param from check-in
     * @param to   check-out
     * @return a valid one-room hold request for the test room type
     */
    protected HoldRequest holdRequest(LocalDate from, LocalDate to) {
        return new HoldRequest(roomType.getId(), from, to, 1, 1, 0,
                "Ada Guest", "ada@example.com", "+2348000000000", "NG", null, null);
    }

    /**
     * @param column one of booked_count, held_count, blocked_count
     * @param night  the night to read
     * @return the counter value for the test room type, or 0 if no row exists
     */
    protected int counter(String column, LocalDate night) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(" + column + "), 0) FROM daily_inventory "
                + "WHERE room_type_id = ? AND stay_date = ?", Integer.class, roomType.getId(), Date.valueOf(night));
    }
}
