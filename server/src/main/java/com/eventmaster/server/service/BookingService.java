package com.eventmaster.server.service;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.db.Dao;
import com.eventmaster.server.db.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Coeur metier : reservation, annulation, liste d'attente FIFO avec offres expirantes.
 * <p>Garanties de concurrence : chaque operation est une transaction JDBC ; la ligne de l'evenement est
 * verrouillee (SELECT ... FOR UPDATE), la place est prise par un UPDATE conditionnel atomique
 * ({@code reserved < capacity}) et la contrainte CHECK (reserved <= capacity) sert de filet de securite.
 * Les notifications sont ecrites dans la meme transaction (outbox) puis publiees en JMS APRES le commit.</p>
 * <p>Une offre de liste d'attente reserve temporairement la place (reserved inclut les offres en cours).</p>
 */
public class BookingService {
    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Hook declenche apres un commit qui modifie un evenement (publication JMS). */
    public interface PostCommit { void eventChanged(long eventId); }

    private final Database db;
    private final Duration offerDuration;
    private volatile PostCommit postCommit = id -> { };

    public BookingService(Database db, Duration offerDuration) {
        this.db = db;
        this.offerDuration = offerDuration;
    }

    public void setPostCommit(PostCommit hook) { this.postCommit = hook; }

    public Duration offerDuration() { return offerDuration; }

    private void after(long... eventIds) {
        for (long id : eventIds) {
            try { postCommit.eventChanged(id); } catch (RuntimeException e) { log.warn("post-commit: {}", e.toString()); }
        }
    }

    // --------------------------------------------------------------- catalogue
    public List<EventDTO> listEvents(String search, String category, String sort) throws BusinessException {
        return db.tx(c -> Dao.Events.search(c, search, category, sort, false));
    }

    public List<EventDTO> listAllEvents() throws BusinessException {
        return db.tx(c -> Dao.Events.search(c, null, null, "date", true));
    }

    public EventDTO getEvent(long id) throws BusinessException {
        return db.tx(c -> Dao.Events.find(c, id)
                .orElseThrow(() -> new BusinessException(BusinessException.NOT_FOUND, "Evenement introuvable.")));
    }

    public List<String> categories() throws BusinessException {
        return db.tx(Dao.Events::categories);
    }

    // ------------------------------------------------------------ reservations
    public ReservationDTO reserve(long userId, long eventId) throws BusinessException {
        ReservationDTO r = db.tx(c -> {
            EventDTO e = Dao.Events.lock(c, eventId);
            requireBookable(e);
            if (Dao.Reservations.hasActive(c, userId, eventId))
                throw new BusinessException(BusinessException.ALREADY_RESERVED, "Vous avez deja une reservation pour cet evenement.");
            if (Dao.Waitlist.hasActive(c, userId, eventId))
                throw new BusinessException(BusinessException.ALREADY_WAITING,
                        "Vous etes deja sur la liste d'attente (ou une offre est en cours) pour cet evenement.");
            if (Dao.Events.tryTake(c, eventId) == 0)
                throw new BusinessException(BusinessException.EVENT_FULL,
                        "Evenement complet : vous pouvez rejoindre la liste d'attente.");
            long id = Dao.Reservations.insert(c, userId, eventId);
            ReservationDTO res = Dao.Reservations.find(c, id).orElseThrow();
            Dao.Notifications.insert(c, userId, eventId, "RESERVATION_CONFIRMED", "Reservation confirmee",
                    "Votre reservation " + res.reference() + " pour \"" + e.title() + "\" est confirmee.");
            return res;
        });
        log.info("[BOOK] reservation {} confirmee (user={}, event={})", r.reference(), userId, eventId);
        after(eventId);
        return r;
    }

    public void cancelReservation(long userId, boolean admin, long reservationId) throws BusinessException {
        long eventId = db.tx(c -> {
            ReservationDTO probe = Dao.Reservations.find(c, reservationId)
                    .orElseThrow(() -> new BusinessException(BusinessException.NOT_FOUND, "Reservation introuvable."));
            EventDTO e = Dao.Events.lock(c, probe.eventId());
            ReservationDTO r = Dao.Reservations.find(c, reservationId).orElseThrow();
            if (r.userId() != userId && !admin)
                throw new BusinessException(BusinessException.FORBIDDEN, "Cette reservation ne vous appartient pas.");
            if (Dao.Reservations.cancel(c, reservationId) == 0)
                throw new BusinessException(BusinessException.ALREADY_CANCELLED, "Cette reservation est deja annulee.");
            Dao.Events.release(c, e.id());
            Dao.Notifications.insert(c, r.userId(), e.id(), "RESERVATION_CANCELLED", "Reservation annulee",
                    "Votre reservation " + r.reference() + " pour \"" + e.title() + "\" a ete annulee.");
            processWaitlist(c, e.id());
            return e.id();
        });
        log.info("[BOOK] reservation {} annulee (event={})", reservationId, eventId);
        after(eventId);
    }

    public List<ReservationDTO> myReservations(long userId) throws BusinessException {
        return db.tx(c -> Dao.Reservations.byUser(c, userId));
    }

    public List<ReservationDTO> eventReservations(long eventId) throws BusinessException {
        return db.tx(c -> Dao.Reservations.byEvent(c, eventId));
    }

    // ------------------------------------------------------- liste d'attente
    public WaitlistDTO joinWaitlist(long userId, long eventId) throws BusinessException {
        WaitlistDTO w = db.tx(c -> {
            EventDTO e = Dao.Events.lock(c, eventId);
            requireBookable(e);
            if (Dao.Reservations.hasActive(c, userId, eventId))
                throw new BusinessException(BusinessException.ALREADY_RESERVED, "Vous avez deja une reservation pour cet evenement.");
            if (Dao.Waitlist.hasActive(c, userId, eventId))
                throw new BusinessException(BusinessException.ALREADY_WAITING, "Vous etes deja sur la liste d'attente.");
            if (!e.isFull())
                throw new BusinessException(BusinessException.INVALID, "Des places sont disponibles : reservez directement.");
            long id = Dao.Waitlist.insert(c, userId, eventId);
            WaitlistDTO dto = Dao.Waitlist.find(c, id).orElseThrow();
            Dao.Notifications.insert(c, userId, eventId, "WAITLIST_JOINED", "Liste d'attente",
                    "Vous etes en position " + dto.position() + " sur la liste d'attente de \"" + e.title() + "\".");
            return dto;
        });
        log.info("[BOOK] user={} inscrit en liste d'attente (event={}, position={})", userId, eventId, w.position());
        after(eventId);
        return w;
    }

    public void leaveWaitlist(long userId, long entryId) throws BusinessException {
        long eventId = db.tx(c -> {
            Dao.Waitlist.Row probe = Dao.Waitlist.row(c, entryId)
                    .orElseThrow(() -> new BusinessException(BusinessException.NOT_FOUND, "Inscription introuvable."));
            Dao.Events.lock(c, probe.eventId());
            Dao.Waitlist.Row w = Dao.Waitlist.row(c, entryId).orElseThrow();
            if (w.userId() != userId)
                throw new BusinessException(BusinessException.FORBIDDEN, "Cette inscription ne vous appartient pas.");
            if (w.status() != WaitStatus.WAITING)
                throw new BusinessException(BusinessException.INVALID,
                        w.status() == WaitStatus.OFFERED ? "Une offre est en cours : acceptez-la ou refusez-la." : "Inscription deja terminee.");
            Dao.Waitlist.setStatus(c, entryId, WaitStatus.LEFT, null);
            return w.eventId();
        });
        after(eventId);
    }

    public List<WaitlistDTO> myWaitlist(long userId) throws BusinessException {
        return db.tx(c -> Dao.Waitlist.byUser(c, userId));
    }

    public List<WaitlistDTO> eventWaitlist(long eventId) throws BusinessException {
        return db.tx(c -> Dao.Waitlist.byEvent(c, eventId));
    }

    /** Accepte une offre (avant expiration) : l'offre devient une reservation confirmee. */
    public ReservationDTO acceptOffer(long userId, long entryId) throws BusinessException {
        long[] eventHolder = new long[1];
        ReservationDTO r;
        try {
            r = db.tx(c -> {
                Dao.Waitlist.Row probe = Dao.Waitlist.row(c, entryId)
                        .orElseThrow(() -> new BusinessException(BusinessException.NOT_FOUND, "Offre introuvable."));
                EventDTO e = Dao.Events.lock(c, probe.eventId());
                eventHolder[0] = e.id();
                Dao.Waitlist.Row w = Dao.Waitlist.row(c, entryId).orElseThrow();
                if (w.userId() != userId)
                    throw new BusinessException(BusinessException.FORBIDDEN, "Cette offre ne vous est pas destinee.");
                if (w.status() != WaitStatus.OFFERED)
                    throw new BusinessException(BusinessException.OFFER_EXPIRED, "Cette offre n'est plus valable.");
                if (w.offerExpiresAt() != null && w.offerExpiresAt().isBefore(LocalDateTime.now()))
                    throw new BusinessException(BusinessException.OFFER_EXPIRED, "Cette offre a expire.");
                // la place est deja comptee dans events.reserved : on transforme l'offre en reservation
                Dao.Waitlist.setStatus(c, entryId, WaitStatus.ACCEPTED, w.offerExpiresAt());
                long id = Dao.Reservations.insert(c, userId, e.id());
                ReservationDTO res = Dao.Reservations.find(c, id).orElseThrow();
                Dao.Notifications.insert(c, userId, e.id(), "OFFER_ACCEPTED", "Offre acceptee",
                        "Votre reservation " + res.reference() + " pour \"" + e.title() + "\" est confirmee.");
                return res;
            });
        } catch (BusinessException ex) {
            if (BusinessException.OFFER_EXPIRED.equals(ex.getCode())) expireOffers(); // libere la place sans attendre le job
            throw ex;
        }
        log.info("[BOOK] offre {} acceptee -> reservation {}", entryId, r.reference());
        after(eventHolder[0]);
        return r;
    }

    public void declineOffer(long userId, long entryId) throws BusinessException {
        long eventId = db.tx(c -> {
            Dao.Waitlist.Row probe = Dao.Waitlist.row(c, entryId)
                    .orElseThrow(() -> new BusinessException(BusinessException.NOT_FOUND, "Offre introuvable."));
            EventDTO e = Dao.Events.lock(c, probe.eventId());
            Dao.Waitlist.Row w = Dao.Waitlist.row(c, entryId).orElseThrow();
            if (w.userId() != userId)
                throw new BusinessException(BusinessException.FORBIDDEN, "Cette offre ne vous est pas destinee.");
            if (w.status() != WaitStatus.OFFERED)
                throw new BusinessException(BusinessException.OFFER_EXPIRED, "Cette offre n'est plus valable.");
            Dao.Waitlist.setStatus(c, entryId, WaitStatus.DECLINED, w.offerExpiresAt());
            Dao.Events.release(c, e.id());
            processWaitlist(c, e.id());
            return e.id();
        });
        after(eventId);
    }

    /** Propose les places libres aux inscrits en attente, dans l'ordre d'arrivee (FIFO). A appeler sous verrou. */
    private void processWaitlist(Connection c, long eventId) throws SQLException, BusinessException {
        EventDTO e = Dao.Events.find(c, eventId).orElseThrow();
        if (e.status() != EventStatus.PUBLISHED) return;
        int free = e.available();
        while (free > 0) {
            Optional<Dao.Waitlist.Row> next = Dao.Waitlist.firstWaiting(c, eventId);
            if (next.isEmpty()) break;
            Dao.Waitlist.Row w = next.get();
            if (Dao.Events.tryTake(c, eventId) == 0) break;
            LocalDateTime expires = LocalDateTime.now().plus(offerDuration);
            Dao.Waitlist.setStatus(c, w.id(), WaitStatus.OFFERED, expires);
            Dao.Notifications.insert(c, w.userId(), eventId, "WAITLIST_OFFER", "Une place est disponible !",
                    "Une place s'est liberee pour \"" + e.title() + "\". Acceptez avant " + expires.format(HOUR) + ".");
            log.info("[WAITLIST] offre envoyee a user={} (event={}) expire a {}", w.userId(), eventId, expires.format(HOUR));
            free--;
        }
    }

    /** Job periodique : les offres expirees liberent la place, puis la proposent au suivant. */
    public int expireOffers() throws BusinessException {
        List<Dao.Waitlist.Row> expired = db.tx(c -> Dao.Waitlist.expiredOffers(c, LocalDateTime.now()));
        int count = 0;
        for (Dao.Waitlist.Row row : expired) {
            Long eventId = db.tx(c -> {
                EventDTO e = Dao.Events.lock(c, row.eventId());
                Dao.Waitlist.Row w = Dao.Waitlist.row(c, row.id()).orElseThrow();
                if (w.status() != WaitStatus.OFFERED || w.offerExpiresAt() == null
                        || !w.offerExpiresAt().isBefore(LocalDateTime.now())) return null; // deja traitee
                Dao.Waitlist.setStatus(c, w.id(), WaitStatus.EXPIRED, w.offerExpiresAt());
                Dao.Events.release(c, e.id());
                Dao.Notifications.insert(c, w.userId(), e.id(), "OFFER_EXPIRED", "Offre expiree",
                        "Votre offre pour \"" + e.title() + "\" a expire : la place est proposee a la personne suivante.");
                processWaitlist(c, e.id());
                return e.id();
            });
            if (eventId != null) {
                count++;
                log.info("[WAITLIST] offre {} expiree (event={})", row.id(), eventId);
                after(eventId);
            }
        }
        return count;
    }

    /** Rappels : notification aux participants dont l'evenement commence dans {@code hours} heures. */
    public int sendReminders(int hours) throws BusinessException {
        List<Long> touched = new ArrayList<>();
        int n = db.tx(c -> {
            LocalDateTime now = LocalDateTime.now();
            int count = 0;
            for (ReservationDTO r : Dao.Reservations.dueReminders(c, now, now.plusHours(hours))) {
                EventDTO e = Dao.Events.find(c, r.eventId()).orElseThrow();
                Dao.Notifications.insert(c, r.userId(), e.id(), "REMINDER", "Rappel : evenement imminent",
                        "\"" + e.title() + "\" commence le " + e.startsAt().format(DATE) + " (" + e.location() + ").");
                Dao.Reservations.markReminded(c, r.id());
                touched.add(e.id());
                count++;
            }
            return count;
        });
        if (n > 0) log.info("[REMINDER] {} rappel(s) cree(s)", n);
        return n;
    }

    // ----------------------------------------------------------- notifications
    public List<NotificationDTO> myNotifications(long userId) throws BusinessException {
        return db.tx(c -> Dao.Notifications.byUser(c, userId));
    }

    public void markRead(long userId, long id) throws BusinessException {
        db.tx(c -> { Dao.Notifications.markRead(c, userId, id); return null; });
    }

    public void markAllRead(long userId) throws BusinessException {
        db.tx(c -> { Dao.Notifications.markAllRead(c, userId); return null; });
    }

    // ----------------------------------------------------------- administration
    private static void validate(EventDTO e) throws BusinessException {
        if (e == null || e.title() == null || e.title().isBlank() || e.title().length() > 120)
            throw new BusinessException(BusinessException.INVALID, "Titre obligatoire (120 caracteres max).");
        if (e.capacity() < 1 || e.capacity() > 100_000)
            throw new BusinessException(BusinessException.INVALID, "La capacite doit etre un entier positif.");
        if (e.startsAt() == null)
            throw new BusinessException(BusinessException.INVALID, "Date de debut obligatoire.");
        if (e.location() == null || e.location().isBlank())
            throw new BusinessException(BusinessException.INVALID, "Lieu obligatoire.");
        if (e.category() == null || e.category().isBlank())
            throw new BusinessException(BusinessException.INVALID, "Categorie obligatoire.");
        if (e.description() != null && e.description().length() > 2000)
            throw new BusinessException(BusinessException.INVALID, "Description trop longue.");
    }

    private static void requireBookable(EventDTO e) throws BusinessException {
        if (e.status() != EventStatus.PUBLISHED)
            throw new BusinessException(BusinessException.NOT_AVAILABLE, "Cet evenement n'est pas ouvert aux reservations.");
        if (e.startsAt().isBefore(LocalDateTime.now()))
            throw new BusinessException(BusinessException.NOT_AVAILABLE, "Cet evenement a deja commence.");
    }

    public EventDTO createEvent(EventDTO e) throws BusinessException {
        validate(e);
        EventStatus st = e.status() == null || e.status() == EventStatus.CANCELLED ? EventStatus.PUBLISHED : e.status();
        EventDTO created = db.tx(c -> {
            long id = Dao.Events.insert(c, new EventDTO(0, e.title().trim(), e.description(), e.category().trim(),
                    e.location().trim(), e.startsAt(), e.capacity(), 0, st));
            return Dao.Events.find(c, id).orElseThrow();
        });
        log.info("[ADMIN] evenement cree id={} \"{}\" capacite={}", created.id(), created.title(), created.capacity());
        after(created.id());
        return created;
    }

    public EventDTO updateEvent(EventDTO e) throws BusinessException {
        validate(e);
        EventDTO updated = db.tx(c -> {
            EventDTO cur = Dao.Events.lock(c, e.id());
            if (cur.status() == EventStatus.CANCELLED)
                throw new BusinessException(BusinessException.INVALID, "Un evenement annule ne peut pas etre modifie.");
            if (e.capacity() < cur.reserved())
                throw new BusinessException(BusinessException.INVALID,
                        "Capacite inferieure au nombre de places deja reservees (" + cur.reserved() + ").");
            Dao.Events.update(c, e);
            processWaitlist(c, e.id()); // capacite augmentee -> offres aux inscrits en attente
            return Dao.Events.find(c, e.id()).orElseThrow();
        });
        after(updated.id());
        return updated;
    }

    public EventDTO setEventStatus(long eventId, EventStatus status) throws BusinessException {
        EventDTO result = db.tx(c -> {
            EventDTO cur = Dao.Events.lock(c, eventId);
            if (cur.status() == EventStatus.CANCELLED)
                throw new BusinessException(BusinessException.INVALID, "Evenement deja annule.");
            if (status == EventStatus.DRAFT && cur.reserved() > 0)
                throw new BusinessException(BusinessException.INVALID, "Impossible de depublier un evenement ayant des reservations.");
            if (status == EventStatus.CANCELLED) {
                for (ReservationDTO r : Dao.Reservations.activeByEvent(c, eventId)) {
                    Dao.Reservations.cancel(c, r.id());
                    Dao.Notifications.insert(c, r.userId(), eventId, "EVENT_CANCELLED", "Evenement annule",
                            "\"" + cur.title() + "\" a ete annule par l'organisateur.");
                }
                for (Dao.Waitlist.Row w : Dao.Waitlist.openEntries(c, eventId)) {
                    Dao.Waitlist.setStatus(c, w.id(), WaitStatus.EXPIRED, w.offerExpiresAt());
                    Dao.Notifications.insert(c, w.userId(), eventId, "EVENT_CANCELLED", "Evenement annule",
                            "\"" + cur.title() + "\" a ete annule par l'organisateur.");
                }
                Dao.Events.setStatus(c, eventId, status, true);
            } else {
                Dao.Events.setStatus(c, eventId, status, false);
            }
            return Dao.Events.find(c, eventId).orElseThrow();
        });
        log.info("[ADMIN] evenement {} -> {}", eventId, status);
        after(eventId);
        return result;
    }

    public StatsDTO stats() throws BusinessException {
        return db.tx(c -> {
            List<EventStat> per = new ArrayList<>();
            int events = 0, published = 0, waiting = 0;
            long total = 0, active = 0, cancelled = 0;
            double sumFill = 0;
            for (EventDTO e : Dao.Events.search(c, null, null, "date", true)) {
                if (e.status() == EventStatus.DRAFT) continue;
                events++;
                if (e.status() == EventStatus.PUBLISHED) published++;
                List<ReservationDTO> all = Dao.Reservations.byEvent(c, e.id());
                long act = all.stream().filter(r -> r.status() == com.eventmaster.common.dto.Enums.ReservationStatus.CONFIRMED).count();
                long can = all.size() - act;
                int wait = (int) Dao.Waitlist.byEvent(c, e.id()).stream().filter(w -> w.status() == WaitStatus.WAITING).count();
                double fill = e.capacity() == 0 ? 0 : (double) e.reserved() / e.capacity();
                per.add(new EventStat(e.id(), e.title(), e.capacity(), e.reserved(), all.size(), can, wait, fill));
                total += all.size(); active += act; cancelled += can; waiting += wait;
                if (e.status() == EventStatus.PUBLISHED) sumFill += fill;
            }
            per.sort((a, b) -> Long.compare(b.totalReservations(), a.totalReservations()));
            return new StatsDTO(events, published, total, active, cancelled, waiting,
                    published == 0 ? 0 : sumFill / published, per);
        });
    }
}
