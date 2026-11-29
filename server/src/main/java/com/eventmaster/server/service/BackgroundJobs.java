package com.eventmaster.server.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Taches periodiques : expiration des offres, reprise des notifications non publiees, rappels. */
public class BackgroundJobs implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(BackgroundJobs.class);
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "eventmaster-jobs");
        t.setDaemon(true);
        return t;
    });

    public BackgroundJobs(BookingService booking, NotificationDispatcher dispatcher, int reminderHours) {
        scheduler.scheduleWithFixedDelay(() -> safely("expiration des offres", () -> {
            if (booking.expireOffers() > 0) dispatcher.flush();
        }), 2, 2, TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(() -> safely("reprise outbox JMS", dispatcher::flush), 5, 5, TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(() -> safely("rappels", () -> {
            if (booking.sendReminders(reminderHours) > 0) dispatcher.flush();
        }), 10, 60, TimeUnit.SECONDS);
    }

    private interface Job { void run() throws Exception; }

    private void safely(String name, Job job) {
        try { job.run(); } catch (Exception e) { log.error("job '{}' en echec", name, e); }
    }

    @Override
    public void close() { scheduler.shutdownNow(); }
}
