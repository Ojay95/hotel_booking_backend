package com.techtide.stay.channel;

import org.springframework.stereotype.Component;

/** iCal: calendar blocking only. It cannot carry quantities, rates, restrictions or guest data. */
@Component
public class IcalChannelProvider implements ChannelProvider {
    /** @return {@link ConnectivityProvider#ICAL} */
    @Override
    public ConnectivityProvider id() {
        return ConnectivityProvider.ICAL;
    }

    /** @return import and export of busy dates; nothing else */
    @Override
    public ProviderCapabilities capabilities() {
        return new ProviderCapabilities(true, true, false, false, false, false, false, false);
    }

    /** @return the limitation note */
    @Override
    public String statusNote() {
        return "Calendar sync only. Blocks dates; cannot send rates, restrictions or room quantities. "
                + "OTAs refresh calendars on their own schedule, so it is not real-time.";
    }
}
