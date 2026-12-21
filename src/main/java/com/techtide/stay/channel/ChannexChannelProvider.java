package com.techtide.stay.channel;

import org.springframework.stereotype.Component;

/** Channex: availability push and reservation webhooks exist; the rest is not built or not verified yet. */
@Component
public class ChannexChannelProvider implements ChannelProvider {
    /** @return {@link ConnectivityProvider#CHANNEX} */
    @Override
    public ConnectivityProvider id() {
        return ConnectivityProvider.CHANNEX;
    }

    /** @return only what the current adapter implements */
    @Override
    public ProviderCapabilities capabilities() {
        return new ProviderCapabilities(false, false, true, false, false, true, false, true);
    }

    /** @return the limitation note */
    @Override
    public String statusNote() {
        return "Availability push and reservation webhook are implemented but not yet certified with Channex. "
                + "Rates, restrictions and scheduled reservation pull are not implemented.";
    }
}
