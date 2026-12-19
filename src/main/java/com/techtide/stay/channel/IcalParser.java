package com.techtide.stay.channel;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.Component;
import net.fortuna.ical4j.model.Property;
import net.fortuna.ical4j.model.component.VEvent;

/** Turns an .ics document into simple date ranges using ical4j. */
@org.springframework.stereotype.Component
public class IcalParser {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    /**
     * A busy period from a feed.
     *
     * @param uid     the event's UID
     * @param start   first night, inclusive
     * @param end     end of range, exclusive
     * @param summary event title, may be null
     */
    public record Event(String uid, LocalDate start, LocalDate end, String summary) {}

    /**
     * Parses a feed and keeps the parts of each event that fall inside [from, to).
     * Cancelled events are skipped. OTA availability feeds do not use recurrence, so RRULEs are not expanded.
     *
     * @param ics  raw feed bytes
     * @param zone hotel time zone, used for events given as UTC timestamps
     * @param from start of the window, inclusive
     * @param to   end of the window, exclusive
     * @return events keyed by UID
     * @throws IllegalArgumentException if the document is not a valid calendar
     */
    public Map<String, Event> parse(byte[] ics, ZoneId zone, LocalDate from, LocalDate to) {
        Calendar calendar;
        try {
            calendar = new CalendarBuilder().build(new ByteArrayInputStream(ics));
        } catch (Exception e) {
            throw new IllegalArgumentException("Feed is not a valid iCalendar document: " + e.getMessage(), e);
        }
        Map<String, Event> out = new LinkedHashMap<>();
        List<VEvent> events = calendar.getComponents(Component.VEVENT);
        for (VEvent event : events) {
            if (value(event, Property.STATUS).map("CANCELLED"::equalsIgnoreCase).orElse(false)) {
                continue;
            }
            Optional<String> rawStart = value(event, Property.DTSTART);
            if (rawStart.isEmpty()) {
                continue;
            }
            LocalDate start = toDate(rawStart.get(), zone);
            LocalDate end = value(event, Property.DTEND).map(v -> toDate(v, zone)).orElse(start.plusDays(1));
            if (!end.isAfter(start)) {
                end = start.plusDays(1);
            }
            LocalDate s = start.isBefore(from) ? from : start;
            LocalDate e = end.isAfter(to) ? to : end;
            if (!e.isAfter(s)) {
                continue;
            }
            String uid = value(event, Property.UID).orElse("no-uid-" + start + "-" + end);
            if (uid.length() > 512) {
                uid = uid.substring(0, 512);
            }
            String summary = value(event, Property.SUMMARY)
                    .map(t -> t.length() > 255 ? t.substring(0, 255) : t).orElse(null);
            out.put(uid, new Event(uid, s, e, summary));
        }
        return out;
    }

    /**
     * @param event a VEVENT
     * @param name  property name
     * @return the property's text value, if present
     */
    private Optional<String> value(VEvent event, String name) {
        Optional<Property> p = event.getProperty(name);
        return p.map(Property::getValue);
    }

    /**
     * @param value an iCalendar DATE or DATE-TIME value
     * @param zone  hotel time zone
     * @return the calendar date the value falls on
     */
    private LocalDate toDate(String value, ZoneId zone) {
        if (value.endsWith("Z")) {
            return LocalDateTime.parse(value.substring(0, 15), STAMP).atOffset(ZoneOffset.UTC)
                    .atZoneSameInstant(zone).toLocalDate();
        }
        return LocalDate.parse(value.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
    }
}
