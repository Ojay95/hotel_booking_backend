package com.techtide.stay.inventory;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Published whenever availability changes, so channel managers can be updated after the transaction commits.
 *
 * @param hotelId    affected hotel
 * @param roomTypeId affected room type
 * @param start      first affected night, inclusive
 * @param end        end of the affected range, exclusive
 */
public record InventoryChangedEvent(UUID hotelId, UUID roomTypeId, LocalDate start, LocalDate end) {}
