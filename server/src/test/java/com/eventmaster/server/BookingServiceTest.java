package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.WaitStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.db.Dao;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BookingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Tests metier : reservation, concurrence, annulation, liste d'attente FIFO, offres expirantes, securite. */
class BookingServiceTest {
    Database db;
    AuthService auth;
    BookingService booking;

    @BeforeEach
    void setUp() {
        db = TestSupport.newDb();
        auth = new AuthService(db);
        booking = TestSupport.booking(db, Duration.ofSeconds(1));
    }

    @Test
    void nominalReservationIsPersisted() throws Exception {
        long u = TestSupport.user(auth, "Alice");
        EventDTO e = TestSupport.event(booking, "Concert", 5);
        ReservationDTO r = booking.reserve(u, e.id());
        assertEquals(1, booking.getEvent(e.id()).reserved());
        assertTrue(r.reference().startsWith("EM-"));
        assertEquals(1, booking.myReservations(u).size());
        assertEquals(1, booking.myNotifications(u).size(), "notification de confirmation attendue");
    }

    @Test
    void lastSeatConcurrentOnlyOneWins() throws Exception {
        EventDTO e = TestSupport.event(booking, "Derniere place", 1);
        int clients = 20;
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < clients; i++) users.add(TestSupport.user(auth, "Client" + i));
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger(), full = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (long u : users) {
            fs.add(pool.submit(() -> {
                start.await();
                try {
                    booking.reserve(u, e.id());
                    ok.incrementAndGet();
                } catch (BusinessException ex) {
                    if (BusinessException.EVENT_FULL.equals(ex.getCode())) full.incrementAndGet();
                    else throw ex;
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : fs) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(1, ok.get(), "exactement une reservation doit etre confirmee");
        assertEquals(clients - 1, full.get());
        assertEquals(1, booking.getEvent(e.id()).reserved());
        assertEquals(1, countRows("SELECT COUNT(*) FROM reservations WHERE status='CONFIRMED'"));
    }

    @Test
    void neverOverbookedUnderHeavyConcurrency() throws Exception {
        EventDTO e = TestSupport.event(booking, "Capacite 5", 5);
        int clients = 40;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < clients; i++) users.add(TestSupport.user(auth, "U" + i));
        List<Future<Boolean>> fs = new ArrayList<>();
        for (long u : users) fs.add(pool.submit(() -> {
            try { booking.reserve(u, e.id()); return true; } catch (BusinessException ex) { return false; }
        }));
        int ok = 0;
        for (Future<Boolean> f : fs) if (f.get(60, TimeUnit.SECONDS)) ok++;
        pool.shutdown();
        assertEquals(5, ok);
        assertEquals(5, booking.getEvent(e.id()).reserved());
    }

    @Test
    void sameUserCannotReserveTwice() throws Exception {
        long u = TestSupport.user(auth, "Alice");
        EventDTO e = TestSupport.event(booking, "Doublon", 5);
        booking.reserve(u, e.id());
        BusinessException ex = assertThrows(BusinessException.class, () -> booking.reserve(u, e.id()));
        assertEquals(BusinessException.ALREADY_RESERVED, ex.getCode());
        assertEquals(1, booking.getEvent(e.id()).reserved());
    }

    @Test
    void cancelFreesSeatExactlyOnce() throws Exception {
        long u = TestSupport.user(auth, "Alice");
        EventDTO e = TestSupport.event(booking, "Annulation", 2);
        ReservationDTO r = booking.reserve(u, e.id());
        booking.cancelReservation(u, false, r.id());
        assertEquals(0, booking.getEvent(e.id()).reserved());
        BusinessException ex = assertThrows(BusinessException.class, () -> booking.cancelReservation(u, false, r.id()));
        assertEquals(BusinessException.ALREADY_CANCELLED, ex.getCode());
        assertEquals(0, booking.getEvent(e.id()).reserved(), "la capacite ne doit pas etre liberee deux fois");
    }

    @Test
    void cannotCancelSomeoneElsesReservation() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob");
        EventDTO e = TestSupport.event(booking, "Droits", 2);
        ReservationDTO r = booking.reserve(a, e.id());
        BusinessException ex = assertThrows(BusinessException.class, () -> booking.cancelReservation(b, false, r.id()));
        assertEquals(BusinessException.FORBIDDEN, ex.getCode());
    }

    @Test
    void fullEventRefusesAndWaitlistIsFifoWithOffer() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob"),
                c = TestSupport.user(auth, "Carol"), d = TestSupport.user(auth, "Dave");
        EventDTO e = TestSupport.event(booking, "Scenario", 2);
        ReservationDTO ra = booking.reserve(a, e.id());
        booking.reserve(b, e.id());
        assertTrue(booking.getEvent(e.id()).isFull());

        BusinessException full = assertThrows(BusinessException.class, () -> booking.reserve(c, e.id()));
        assertEquals(BusinessException.EVENT_FULL, full.getCode());

        WaitlistDTO wc = booking.joinWaitlist(c, e.id());
        WaitlistDTO wd = booking.joinWaitlist(d, e.id());
        assertEquals(1, wc.position());
        assertEquals(2, wd.position());

        booking.cancelReservation(a, false, ra.id());
        // la place est reservee pour le premier inscrit (Carol), pas pour Dave
        assertEquals(2, booking.getEvent(e.id()).reserved());
        WaitlistDTO offerC = booking.myWaitlist(c).get(0);
        assertEquals(WaitStatus.OFFERED, offerC.status());
        assertEquals(WaitStatus.WAITING, booking.myWaitlist(d).get(0).status());
        assertTrue(booking.myNotifications(c).stream().anyMatch(n -> n.type().equals("WAITLIST_OFFER")));

        // Dave ne peut pas reserver : plus de place
        assertThrows(BusinessException.class, () -> booking.reserve(d, e.id()));

        ReservationDTO rc = booking.acceptOffer(c, offerC.id());
        assertEquals("CONFIRMED", rc.status().name());
        assertEquals(2, booking.getEvent(e.id()).reserved());
        assertEquals(WaitStatus.ACCEPTED, booking.myWaitlist(c).get(0).status());
        assertEquals(1, booking.myWaitlist(d).get(0).position());
    }

    @Test
    void expiredOfferPassesToNextInLine() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob"), c = TestSupport.user(auth, "Carol");
        EventDTO e = TestSupport.event(booking, "Expiration", 1);
        ReservationDTO ra = booking.reserve(a, e.id());
        booking.joinWaitlist(b, e.id());
        booking.joinWaitlist(c, e.id());
        booking.cancelReservation(a, false, ra.id());
        assertEquals(WaitStatus.OFFERED, booking.myWaitlist(b).get(0).status());

        Thread.sleep(1300); // delai d'offre = 1 s
        assertEquals(1, booking.expireOffers());
        assertEquals(WaitStatus.EXPIRED, booking.myWaitlist(b).get(0).status());
        assertEquals(WaitStatus.OFFERED, booking.myWaitlist(c).get(0).status(), "l'offre passe au suivant");
        assertEquals(1, booking.getEvent(e.id()).reserved());

        WaitlistDTO expired = booking.myWaitlist(b).get(0);
        BusinessException ex = assertThrows(BusinessException.class, () -> booking.acceptOffer(b, expired.id()));
        assertEquals(BusinessException.OFFER_EXPIRED, ex.getCode());
    }

    @Test
    void declineOfferPassesToNext() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob"), c = TestSupport.user(auth, "Carol");
        EventDTO e = TestSupport.event(booking, "Refus", 1);
        ReservationDTO ra = booking.reserve(a, e.id());
        booking.joinWaitlist(b, e.id());
        booking.joinWaitlist(c, e.id());
        booking.cancelReservation(a, false, ra.id());
        booking.declineOffer(b, booking.myWaitlist(b).get(0).id());
        assertEquals(WaitStatus.OFFERED, booking.myWaitlist(c).get(0).status());
    }

    @Test
    void cannotJoinWaitlistWhenSeatsAvailable() throws Exception {
        long a = TestSupport.user(auth, "Alice");
        EventDTO e = TestSupport.event(booking, "Libre", 3);
        BusinessException ex = assertThrows(BusinessException.class, () -> booking.joinWaitlist(a, e.id()));
        assertEquals(BusinessException.INVALID, ex.getCode());
    }

    @Test
    void increasingCapacityOffersSeatsToWaitingUsers() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob");
        EventDTO e = TestSupport.event(booking, "Extension", 1);
        booking.reserve(a, e.id());
        booking.joinWaitlist(b, e.id());
        booking.updateEvent(new EventDTO(e.id(), e.title(), e.description(), e.category(), e.location(),
                e.startsAt(), 2, 0, e.status()));
        assertEquals(WaitStatus.OFFERED, booking.myWaitlist(b).get(0).status());
    }

    @Test
    void capacityCannotDropBelowReservedAndInputIsValidated() throws Exception {
        long a = TestSupport.user(auth, "Alice");
        EventDTO e = TestSupport.event(booking, "Validation", 3);
        booking.reserve(a, e.id());
        EventDTO tooSmall = new EventDTO(e.id(), e.title(), "", e.category(), e.location(), e.startsAt(), 0, 0, e.status());
        assertEquals(BusinessException.INVALID, assertThrows(BusinessException.class, () -> booking.updateEvent(tooSmall)).getCode());
        EventDTO below = new EventDTO(e.id(), e.title(), "", e.category(), e.location(), e.startsAt(), 1, 0, e.status());
        assertDoesNotThrow(() -> booking.updateEvent(below));
        assertEquals(BusinessException.INVALID,
                assertThrows(BusinessException.class, () -> booking.createEvent(
                        new EventDTO(0, " ", "", "X", "Y", e.startsAt(), 5, 0, e.status()))).getCode());
    }

    @Test
    void cancellingEventCancelsReservationsAndNotifies() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob");
        EventDTO e = TestSupport.event(booking, "Annule", 1);
        booking.reserve(a, e.id());
        booking.joinWaitlist(b, e.id());
        booking.setEventStatus(e.id(), com.eventmaster.common.dto.Enums.EventStatus.CANCELLED);
        assertEquals(0, booking.getEvent(e.id()).reserved());
        assertEquals("CANCELLED", booking.myReservations(a).get(0).status().name());
        assertTrue(booking.myNotifications(a).stream().anyMatch(n -> n.type().equals("EVENT_CANCELLED")));
        assertTrue(booking.myNotifications(b).stream().anyMatch(n -> n.type().equals("EVENT_CANCELLED")));
    }

    @Test
    void reminderIsSentOnceBeforeTheEvent() throws Exception {
        long a = TestSupport.user(auth, "Alice");
        EventDTO soon = booking.createEvent(new EventDTO(0, "Bientot", "", "Test", "Sfax",
                java.time.LocalDateTime.now().plusHours(3), 5, 0, com.eventmaster.common.dto.Enums.EventStatus.PUBLISHED));
        EventDTO later = TestSupport.event(booking, "Dans trois jours", 5);
        booking.reserve(a, soon.id());
        booking.reserve(a, later.id());
        assertEquals(1, booking.sendReminders(24), "seul l'evenement imminent declenche un rappel");
        assertEquals(0, booking.sendReminders(24), "le rappel n'est envoye qu'une fois");
        assertTrue(booking.myNotifications(a).stream().anyMatch(n -> n.type().equals("REMINDER")));
    }

    @Test
    void searchAndFilter() throws Exception {
        TestSupport.event(booking, "Concert Rock", 5);
        booking.createEvent(new EventDTO(0, "Atelier Java", "", "Atelier", "Salle 1",
                java.time.LocalDateTime.now().plusDays(1), 10, 0, com.eventmaster.common.dto.Enums.EventStatus.PUBLISHED));
        assertEquals(1, booking.listEvents("java", null, "date").size());
        assertEquals(1, booking.listEvents(null, "Atelier", "date").size());
        assertEquals(2, booking.listEvents("", "Toutes", "title").size());
    }

    @Test
    void statsAreConsistent() throws Exception {
        long a = TestSupport.user(auth, "Alice"), b = TestSupport.user(auth, "Bob");
        EventDTO e = TestSupport.event(booking, "Stats", 2);
        booking.reserve(a, e.id());
        ReservationDTO rb = booking.reserve(b, e.id());
        booking.cancelReservation(b, false, rb.id());
        StatsDTO s = booking.stats();
        assertEquals(2, s.totalReservations());
        assertEquals(1, s.activeReservations());
        assertEquals(1, s.cancelledReservations());
        assertEquals(0.5, s.perEvent().get(0).fillRate(), 1e-9);
    }

    @Test
    void passwordsAreHashedAndLoginWorks() throws Exception {
        auth.register("Alice", "alice@test.local", "secret123");
        String stored = db.tx(c -> Dao.Users.findByEmail(c, "alice@test.local").orElseThrow().passwordHash());
        assertFalse(stored.contains("secret123"));
        assertTrue(stored.startsWith("pbkdf2$"));
        SessionDTO s = auth.login("alice@test.local", "secret123");
        assertEquals("USER", s.user().role());
        assertThrows(BusinessException.class, () -> auth.login("alice@test.local", "wrong"));
        assertThrows(BusinessException.class, () -> auth.register("Dup", "ALICE@test.local", "secret123"));
    }

    private int countRows(String sql) throws Exception {
        return db.tx(c -> {
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) { rs.next(); return rs.getInt(1); }
        });
    }
}
