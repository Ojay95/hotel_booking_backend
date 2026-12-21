package com.techtide.stay.channel;

/** Describes one connectivity provider. Add a provider by implementing this and the matching enum value. */
public interface ChannelProvider {
    /** @return the provider this describes */
    ConnectivityProvider id();

    /** @return what the provider genuinely supports right now */
    ProviderCapabilities capabilities();

    /** @return a plain-language limitation note shown to hotel staff */
    String statusNote();
}
