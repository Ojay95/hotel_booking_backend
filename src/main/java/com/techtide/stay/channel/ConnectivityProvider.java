package com.techtide.stay.channel;

/**
 * How TechTide Stay talks to a channel. This is separate from {@link Channel}, which says which OTA it is:
 * an Airbnb listing can be connected over iCal today and through a channel manager later.
 */
public enum ConnectivityProvider {
    /** Calendar feeds: import and export of busy dates only. */
    ICAL,
    /** The Channex channel manager API. */
    CHANNEX
}
