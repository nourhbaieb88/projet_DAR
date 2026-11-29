package com.eventmaster.server.service;

import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.messaging.EventMessage;
import com.eventmaster.messaging.NotificationPublisher;
import com.eventmaster.server.db.Dao;
import com.eventmaster.server.db.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Publie les messages JMS APRES la validation de la transaction metier.
 * <ul>
 *   <li>Notifications privees : lues dans la table "outbox" (published_at IS NULL) puis envoyees sur la Queue.
 *       Si le broker est indisponible, la ligne reste non publiee et sera reprise par {@link #flush()} (job periodique).</li>
 *   <li>Annonces publiques de disponibilite : Topic (best effort, sans donnee personnelle).</li>
 * </ul>
 */
public class NotificationDispatcher implements BookingService.PostCommit, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final Database db;
    private final NotificationPublisher publisher;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "jms-dispatcher");
        t.setDaemon(true);
        return t;
    });
    private boolean brokerWasDown;

    public NotificationDispatcher(Database db, NotificationPublisher publisher) {
        this.db = db;
        this.publisher = publisher;
    }

    @Override
    public void eventChanged(long eventId) {
        exec.submit(() -> {
            flush();
            announce(eventId);
        });
    }

    /** Republie toutes les notifications en attente (ordre chronologique). @return nombre de messages envoyes. */
    public synchronized int flush() {
        int sent = 0;
        try {
            List<Dao.PendingNotification> pending = db.tx(c -> Dao.Notifications.pending(c, 100));
            for (Dao.PendingNotification p : pending) {
                try {
                    publisher.publishPrivate(new EventMessage(p.msgId(), p.type(), p.title(), p.message(),
                            p.userId(), p.eventId(), null, null));
                } catch (Exception e) {
                    if (!brokerWasDown) log.warn("[JMS] broker indisponible : {} notification(s) conservee(s) en base, reprise automatique", pending.size());
                    brokerWasDown = true;
                    return sent;
                }
                db.tx(c -> { Dao.Notifications.markPublished(c, p.id()); return null; });
                sent++;
            }
            if (brokerWasDown && sent > 0) log.info("[JMS] broker de nouveau disponible : {} notification(s) republiee(s)", sent);
            if (sent > 0 || pending.isEmpty()) brokerWasDown = false;
        } catch (Exception e) {
            log.error("[JMS] flush impossible", e);
        }
        return sent;
    }

    private void announce(long eventId) {
        try {
            EventDTO e = db.tx(c -> Dao.Events.find(c, eventId)).orElse(null);
            if (e == null) return;
            publisher.publishPublic(new EventMessage(UUID.randomUUID().toString(), EventMessage.T_AVAILABILITY,
                    e.title(), e.isFull() ? "Complet" : e.available() + " place(s) disponible(s)", null, e.id(),
                    e.available(), e.status().name()));
        } catch (Exception ex) {
            log.debug("[JMS] annonce publique ignoree : {}", ex.toString());
        }
    }

    @Override
    public void close() {
        exec.shutdownNow();
        publisher.close();
    }
}
