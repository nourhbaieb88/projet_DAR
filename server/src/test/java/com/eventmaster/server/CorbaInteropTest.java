package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.corba.CorbaServer;
import com.eventmaster.corba.gen.*;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.rmi.EventServiceImpl;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BookingService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.omg.CORBA.ORB;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Appels CORBA reels (GIOP/IIOP sur socket, pas d'appel local) vers le servant qui delegue au metier.
 * Le client utilise uniquement les souches generees depuis l'IDL : c'est le meme contrat que voit un client C++.
 */
class CorbaInteropTest {
    static CorbaServer server;
    static ORB clientOrb;
    static EventService client;
    static long eventId;

    @BeforeAll
    static void start() throws Exception {
        Database db = TestSupport.newDb();
        BookingService booking = TestSupport.booking(db, Duration.ofSeconds(30));
        AuthService auth = new AuthService(db);
        auth.registerWithRole("Admin", "admin@test.local", "adminpass", "ADMIN");
        auth.register("Alice", "alice@test.local", "alicepass");
        EventDTO ev = booking.createEvent(new EventDTO(0, "Concert CORBA", "desc", "Musique", "Sfax",
                LocalDateTime.now().plusDays(3), 1, 0, EventStatus.PUBLISHED));
        eventId = ev.id();

        server = CorbaServer.start(new EventServiceImpl(auth, booking), TestSupport.freePort(), "127.0.0.1", null);
        Properties p = new Properties();
        p.setProperty("org.omg.CORBA.ORBClass", "org.jacorb.orb.ORB");
        p.setProperty("org.omg.CORBA.ORBSingletonClass", "org.jacorb.orb.ORBSingleton");
        clientOrb = ORB.init(new String[0], p);
        client = EventServiceHelper.narrow(clientOrb.string_to_object(server.ior()));
    }

    @AfterAll
    static void stop() {
        clientOrb.shutdown(true);
        server.close();
    }

    @Test
    void pingEtCatalogue() throws Exception {
        assertEquals("pong", client.ping());
        Event[] events = client.listEvents("", "", "");
        assertEquals(1, events.length);
        assertEquals("Concert CORBA", events[0].title);
        assertEquals("PUBLISHED", events[0].status);
        assertEquals(1, client.getEvent(eventId).capacity);
        assertTrue(java.util.Arrays.asList(client.listCategories()).contains("Musique"));
    }

    @Test
    void erreurMetierDevientExceptionIdl() {
        BusinessError e = assertThrows(BusinessError.class, () -> client.login("alice@test.local", "mauvais"));
        assertFalse(e.code.isEmpty());
        BusinessError nf = assertThrows(BusinessError.class, () -> client.getEvent(999_999));
        assertEquals("NOT_FOUND", nf.code);
    }

    @Test
    void reservationEtRefusDeLaDerniereplace() throws Exception {
        Session alice = client.login("alice@test.local", "alicepass");
        assertEquals("alice@test.local", alice.user.email);
        Reservation r = client.reserve(alice.token, eventId);
        assertEquals("CONFIRMED", r.status);
        assertEquals(1, client.myReservations(alice.token).length);

        // la place est prise : refus metier, puis liste d'attente, le tout via CORBA
        Session admin = client.login("admin@test.local", "adminpass");
        BusinessError full = assertThrows(BusinessError.class, () -> client.reserve(admin.token, eventId));
        assertEquals("EVENT_FULL", full.code);
        WaitlistEntry w = client.joinWaitlist(admin.token, eventId);
        assertEquals(1, w.position);
        assertEquals("WAITING", w.status);

        // controle de role cote serveur
        BusinessError forbidden = assertThrows(BusinessError.class, () -> client.stats(alice.token));
        assertEquals("FORBIDDEN", forbidden.code);
        assertTrue(client.stats(admin.token).events >= 1);
    }
}
