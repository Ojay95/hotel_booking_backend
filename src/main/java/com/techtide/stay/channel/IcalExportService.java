package com.techtide.stay.channel;

import com.techtide.stay.common.ApiException;
import com.techtide.stay.hotel.RoomUnit;
import com.techtide.stay.hotel.RoomUnitRepository;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.SortedSet;
import java.util.UUID;
import net.fortuna.ical4j.data.CalendarOutputter;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.ProdId;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.immutable.ImmutableCalScale;
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion;
import org.springframework.stereotype.Service;

/** Builds the outgoing RFC 5545 calendar for one physical room. */
@Service
public class IcalExportService {
    private final RoomUnitRepository units;
    private final UnitCalendarService calendars;
    private final Clock clock;

    /**
     * @param units     room unit data access
     * @param calendars busy-night calculation
     * @param clock     time source
     */
    public IcalExportService(RoomUnitRepository units, UnitCalendarService calendars, Clock clock) {
        this.units = units;
        this.calendars = calendars;
        this.clock = clock;
    }

    /**
     * Renders the feed for the unit owning the given secret token. Consecutive busy nights become one
     * all-day event whose UID depends only on the unit and start date. No guest data is included.
     *
     * @param token the unit's export token
     * @return the .ics document
     */
    public String export(UUID token) {
        RoomUnit unit = units.findByIcalExportToken(token).orElseThrow(() -> ApiException.notFound("Calendar"));
        LocalDate today = LocalDate.now(clock);
        SortedSet<LocalDate> busy = calendars.busyNights(unit, today.minusDays(30), today.plusDays(540));

        Calendar calendar = new Calendar();
        calendar.add(new ProdId("-//TechTide Stay//Channel Sync 1.0//EN"));
        calendar.add(ImmutableVersion.VERSION_2_0);
        calendar.add(ImmutableCalScale.GREGORIAN);
        LocalDate start = null, previous = null;
        for (LocalDate night : busy) {
            if (start == null) {
                start = night;
            } else if (!night.equals(previous.plusDays(1))) {
                calendar.add(event(unit, start, previous.plusDays(1)));
                start = night;
            }
            previous = night;
        }
        if (start != null) {
            calendar.add(event(unit, start, previous.plusDays(1)));
        }
        StringWriter out = new StringWriter();
        try {
            // Validation is off because a calendar with no events is a legitimate feed for a free room.
            new CalendarOutputter(false).output(calendar, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toString();
    }

    /**
     * @param unit  the physical room
     * @param start first night, inclusive
     * @param end   end of range, exclusive (iCal DTEND is exclusive too)
     * @return an all-day "Reserved" event
     */
    private VEvent event(RoomUnit unit, LocalDate start, LocalDate end) {
        VEvent e = new VEvent(start, end, "Reserved");
        e.add(new Uid(unit.getId() + "-" + start + "@techtide-stay"));
        return e;
    }
}
