package com.techtide.stay.channel;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls every enabled iCal connection on a schedule. */
@Component
public class IcalSyncJob {
    private static final Logger log = LoggerFactory.getLogger(IcalSyncJob.class);
    private final OtaConnectionRepository connections;
    private final IcalSyncService sync;

    /**
     * @param connections connection data access
     * @param sync        the diff engine
     */
    public IcalSyncJob(OtaConnectionRepository connections, IcalSyncService sync) {
        this.connections = connections;
        this.sync = sync;
    }

    /** Runs every five minutes on one instance only. A broken feed does not stop the others. */
    @Scheduled(cron = "0 */5 * * * *")
    @SchedulerLock(name = "icalSync", lockAtMostFor = "PT30M")
    public void run() {
        for (OtaConnection c : connections.findBySyncModeAndIsEnabledTrue(SyncMode.ICAL)) {
            if (c.getImportIcalUrl() == null) {
                continue;
            }
            try {
                sync.sync(c.getId());
            } catch (RuntimeException e) {
                log.error("iCal sync crashed for connection {}", c.getId(), e);
            }
        }
    }
}
