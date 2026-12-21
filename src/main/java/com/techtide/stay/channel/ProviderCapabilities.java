package com.techtide.stay.channel;

/**
 * What a provider really implements today. A flag is true only when working, tested code exists for it.
 *
 * @param icalImport         reads external calendar feeds
 * @param icalExport         publishes calendar feeds
 * @param availabilityPush   sends availability counts to the channel
 * @param ratePush           sends rates to the channel
 * @param restrictionPush    sends stop-sell, minimum stay and similar restrictions
 * @param reservationWebhook receives reservations pushed by the channel
 * @param reservationPull    fetches and acknowledges reservations on a schedule
 * @param multiRoomQuantities can represent how many rooms of a category remain
 */
public record ProviderCapabilities(boolean icalImport, boolean icalExport, boolean availabilityPush,
        boolean ratePush, boolean restrictionPush, boolean reservationWebhook, boolean reservationPull,
        boolean multiRoomQuantities) {}
