package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.common.service.EventService;
import com.eventmaster.messaging.EventMessage;
import com.eventmaster.messaging.JndiResources;
import com.eventmaster.messaging.NotificationPublisher;
import com.eventmaster.messaging.NotificationSubscriber;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.rmi.EventServiceImpl;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BookingService;
import com.eventmaster.server.service.NotificationDispatcher;
import org.apache.activemq.broker.BrokerService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration bout en bout : vrai Registry RMI + vrai broker ActiveMQ + lookup JNDI + consommateurs JMS asynchrones.
 * Rejoue le scenario de demonstration : 2 places, 3 clients, annulation, offre JMS, acceptation.
 */
class RmiJmsIntegrationTest {
    static BrokerService broker;
    static String brokerUrl;
    static NotificationDispatcher dispatcher;
    static EventService service;
    static EventServiceImpl impl;
    static Registry registry;

    @BeforeAll
    static void start() throws Exception {
        brokerUrl = "tcp://127.0.0.1:" + TestSupport.freePort();
        broker = new BrokerService();
        broker.setBrokerName("test-" + System.nanoTime());
        broker.setPersistent(false);
        broker.setUseJmx(false);
        broker.addConnector(brokerUrl);
        broker.start();

        Database db = TestSupport.newDb();
        BookingService booking = TestSupport.booking(db, Duration.ofSeconds(30));
        AuthService auth = new AuthService(db);
        dispatcher = new NotificationDispatcher(db, new NotificationPublisher(brokerUrl));
        booking.setPostCommit(dispatcher);
        auth.registerWithRole("Admin", "admin@test.local", "adminpass", "ADMIN");
        auth.register("Alice", "alice@test.local", "alicepass");
        auth.register("Bob", "bob@test.local", "bobpass");
        auth.register("Carol", "carol@test.local", "carolpass");

        impl = new EventServiceImpl(auth, booking);
        EventService stub = (EventService) UnicastRemoteObject.exportObject(impl, 0);
        int port = TestSupport.freePort();
        registry = LocateRegistry.createRegistry(port);
        registry.rebind(EventService.BIND_NAME, stub);
        // le client retrouve le service via le Registry (lookup RMI)
        service = (EventService) LocateRegistry.getRegistry("127.0.0.1", port).lookup(EventService.BIND_NAME);
    }

    @AfterAll
    static void stop() throws Exception {
        dispatcher.close();
        UnicastRemoteObject.unexportObject(impl, true);
        UnicastRemoteObject.unexportObject(registry, true);
        broker.stop();
    }

    @Test
    void jndiLookupReturnsConnectionFactoryAndDestinations() throws Exception {
        JndiResources r = JndiResources.lookup(brokerUrl);
        assertNotNull(r.connectionFactory);
        assertEquals("eventmaster.events", r.eventsTopic.getTopicName());
        assertEquals("eventmaster.notifications", r.notificationsQueue.getQueueName());
    }

    @Test
    void pingThroughRegistry() throws Exception {
        assertEquals("pong", service.ping());
    }

    @Test
    void privateQueueMessageReachesOnlyItsRecipientAndTopicReachesAll() throws Exception {
        BlockingQueue<EventMessage> forOne = new LinkedBlockingQueue<>();
        BlockingQueue<EventMessage> forTwo = new LinkedBlockingQueue<>();
        BlockingQueue<EventMessage> topicSeen = new LinkedBlockingQueue<>();
        NotificationSubscriber s1 = new NotificationSubscriber(brokerUrl, 9001, forOne::add, topicSeen::add, null);
        NotificationSubscriber s2 = new NotificationSubscriber(brokerUrl, 9002, forTwo::add, m -> { }, null);
        s1.start();
        s2.start();
        Thread.sleep(2500);
        try (NotificationPublisher pub = new NotificationPublisher(brokerUrl)) {
            pub.publishPrivate(new EventMessage("m-1", "TEST", "Bonjour", "pour 9001", 9001L, 1L, null, null));
            pub.publishPublic(new EventMessage("m-2", EventMessage.T_AVAILABILITY, "Event", "1 place", null, 1L, 1, "PUBLISHED"));
        }
        EventMessage got = forOne.poll(10, TimeUnit.SECONDS);
        assertNotNull(got, "le destinataire doit recevoir sa notification");
        assertEquals("m-1", got.msgId());
        assertNotNull(topicSeen.poll(10, TimeUnit.SECONDS), "le Topic public doit etre recu");
        assertNull(forTwo.poll(1500, TimeUnit.MILLISECONDS), "un autre utilisateur ne doit pas recevoir la notification privee");
        s1.close();
        s2.close();
    }

    @Test
    void fullDemoScenarioOverRmiAndJms() throws Exception {
        SessionDTO admin = service.login("admin@test.local", "adminpass");
        SessionDTO a = service.login("alice@test.local", "alicepass");
        SessionDTO b = service.login("bob@test.local", "bobpass");
        SessionDTO c = service.login("carol@test.local", "carolpass");

        BlockingQueue<EventMessage> carolInbox = new LinkedBlockingQueue<>();
        NotificationSubscriber carolJms = new NotificationSubscriber(brokerUrl, c.user().id(), carolInbox::add, m -> { }, null);
        carolJms.start();
        Thread.sleep(2500);

        EventDTO e = service.createEvent(admin.token(), new EventDTO(0, "Demo 2 places", "d", "Demo", "Sfax",
                LocalDateTime.now().plusDays(2), 2, 0, EventStatus.PUBLISHED));
        ReservationDTO ra = service.reserve(a.token(), e.id());
        service.reserve(b.token(), e.id());
        assertEquals(0, service.getEvent(e.id()).available());

        BusinessException full = assertThrows(BusinessException.class, () -> service.reserve(c.token(), e.id()));
        assertEquals(BusinessException.EVENT_FULL, full.getCode());
        service.joinWaitlist(c.token(), e.id());

        service.cancelReservation(a.token(), ra.id());

        // Carol recoit l'offre de facon asynchrone via JMS (Queue + selecteur)
        EventMessage offer = null;
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            EventMessage m = carolInbox.poll(500, TimeUnit.MILLISECONDS);
            if (m != null && "WAITLIST_OFFER".equals(m.type())) { offer = m; break; }
        }
        assertNotNull(offer, "notification JMS d'offre attendue");
        final String offerMsgId = offer.msgId();

        WaitlistDTO entry = service.myWaitlist(c.token()).get(0);
        ReservationDTO rc = service.acceptOffer(c.token(), entry.id());
        assertEquals("CONFIRMED", rc.status().name());
        assertEquals(2, service.getEvent(e.id()).reserved());
        List<NotificationDTO> history = service.myNotifications(c.token());
        assertTrue(history.stream().anyMatch(n -> n.type().equals("WAITLIST_OFFER")));
        assertTrue(history.stream().anyMatch(n -> n.msgId().equals(offerMsgId)), "meme msgId en base et en JMS (anti-doublon)");
        carolJms.close();
    }

    @Test
    void nonAdminIsRefusedOnServerSide() throws Exception {
        SessionDTO a = service.login("alice@test.local", "alicepass");
        EventDTO ev = new EventDTO(0, "Pirate", "", "X", "Y", LocalDateTime.now().plusDays(1), 5, 0, EventStatus.PUBLISHED);
        assertEquals(BusinessException.FORBIDDEN,
                assertThrows(BusinessException.class, () -> service.createEvent(a.token(), ev)).getCode());
        assertEquals(BusinessException.FORBIDDEN,
                assertThrows(BusinessException.class, () -> service.stats(a.token())).getCode());
        assertEquals(BusinessException.UNAUTHENTICATED,
                assertThrows(BusinessException.class, () -> service.myReservations("faux-jeton")).getCode());
    }

    @Test
    void notificationsStayUnpublishedWhileBrokerIsDownThenAreRepublished() throws Exception {
        // base + broker dedies : on arrete le broker, on reserve, puis on le relance
        String url = "tcp://127.0.0.1:" + TestSupport.freePort();
        BrokerService b1 = newBroker(url);
        Database db = TestSupport.newDb();
        BookingService booking = TestSupport.booking(db, Duration.ofSeconds(30));
        AuthService auth = new AuthService(db);
        NotificationDispatcher d = new NotificationDispatcher(db, new NotificationPublisher(url));
        booking.setPostCommit(id -> { });
        long u = auth.register("Zed", "zed@test.local", "zedpass1").id();
        EventDTO ev = TestSupport.event(booking, "Outbox", 3);

        b1.stop();
        b1.waitUntilStopped();
        booking.reserve(u, ev.id());
        assertEquals(0, d.flush(), "broker arrete : rien n'est publie");
        assertEquals(1, booking.myNotifications(u).size(), "la notification reste en base (aucune perte)");

        BrokerService b2 = newBroker(url);
        BlockingQueue<EventMessage> inbox = new LinkedBlockingQueue<>();
        NotificationSubscriber sub = new NotificationSubscriber(url, u, inbox::add, m -> { }, null);
        sub.start();
        Thread.sleep(2500);
        int sent = 0;
        for (int i = 0; i < 5 && sent == 0; i++) { sent = d.flush(); if (sent == 0) Thread.sleep(1000); }
        assertEquals(1, sent, "reprise automatique apres retour du broker");
        assertNotNull(inbox.poll(10, TimeUnit.SECONDS));
        sub.close();
        d.close();
        b2.stop();
    }

    private static BrokerService newBroker(String url) throws Exception {
        BrokerService b = new BrokerService();
        b.setBrokerName("t-" + System.nanoTime());
        b.setPersistent(false);
        b.setUseJmx(false);
        b.addConnector(url);
        b.start();
        return b;
    }
}
