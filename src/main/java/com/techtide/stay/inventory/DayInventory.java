package com.techtide.stay.inventory;

import java.time.LocalDate;

/**
 * One row of {@code daily_inventory}.
 *
 * @param date     the night
 * @param total    sellable rooms
 * @param booked   confirmed rooms
 * @param held     rooms in an unfinished checkout
 * @param blocked  rooms blocked manually or by an OTA calendar
 */
public record DayInventory(LocalDate date, int total, int booked, int held, int blocked) {
    /** @return rooms that can still be sold on this night */
    public int available() {
        return Math.max(0, total - booked - held - blocked);
    }
}
