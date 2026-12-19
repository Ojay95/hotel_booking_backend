package com.techtide.stay.channel;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Port for real-time channel managers. Add another provider by implementing this interface. */
public interface ChannelPushPort {
    /**
     * Sends current availability for a room type to every mapped channel.
     *
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param startDate  first night, inclusive
     * @param endDate    end of range, exclusive
     */
    void pushAvailability(UUID hotelId, UUID roomTypeId, LocalDate startDate, LocalDate endDate);

    /**
     * Verifies and processes an inbound reservation webhook.
     *
     * @param channel channel manager the webhook came from
     * @param headers request headers with lowercase names
     * @param rawBody exact request bytes, needed for signature verification
     */
    void handleChannelWebhook(Channel channel, Map<String, String> headers, byte[] rawBody);
}
