package com.techtide.stay;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;

/** Proves that simultaneous checkouts cannot oversell a room. */
class ConcurrencyIntegrationTest extends IntegrationTestBase {
    @Autowired private TestRestTemplate http;

    /**
     * 15 clients race for the only room over different but overlapping date ranges.
     * Exactly one must get 201 and the other 14 must get 409.
     */
    @Test
    void onlyOneOfFifteenConcurrentHoldsWins() throws Exception {
        LocalDate base = LocalDate.now(ZoneOffset.UTC).plusDays(30);
        String url = "/api/public/widget/" + hotel.getWidgetPublicKey() + "/bookings/hold";
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(15);
        List<Future<Integer>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 15; i++) {
                // Every range contains the night base+2, so every pair of requests conflicts.
                var body = holdRequest(base.plusDays(i % 3), base.plusDays(3 + i % 2));
                results.add(pool.submit(() -> {
                    start.await();
                    return http.postForEntity(url, body, String.class).getStatusCode().value();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : results) {
                statuses.add(f.get(60, TimeUnit.SECONDS));
            }
            assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
            assertThat(statuses).filteredOn(s -> s == 409).hasSize(14);
        } finally {
            pool.shutdownNow();
        }
        Integer oversold = jdbc.queryForObject("SELECT COUNT(*) FROM daily_inventory WHERE room_type_id = ? "
                + "AND booked_count + held_count + blocked_count > total_sellable", Integer.class, roomType.getId());
        assertThat(oversold).isZero();
        assertThat(counter("held_count", base.plusDays(2))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE hotel_id = ?", Integer.class, hotel.getId()))
                .isEqualTo(1);
    }
}
