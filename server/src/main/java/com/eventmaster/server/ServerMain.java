package com.eventmaster.server;

import com.eventmaster.common.service.EventService;
import com.eventmaster.corba.CorbaServer;
import com.eventmaster.messaging.NotificationPublisher;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.rmi.EventServiceImpl;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BackgroundJobs;
import com.eventmaster.server.service.BookingService;
import com.eventmaster.server.service.NotificationDispatcher;
import org.apache.activemq.broker.BrokerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.RMIClientSocketFactory;
import java.rmi.server.RMIServerSocketFactory;
import java.rmi.server.UnicastRemoteObject;
import javax.rmi.ssl.SslRMIClientSocketFactory;
import javax.rmi.ssl.SslRMIServerSocketFactory;
import java.time.Duration;

/**
 * Point d'entree du serveur EventMaster.
 * <pre>
 * java -jar eventmaster-server.jar [--port 1099] [--broker tcp://127.0.0.1:61616] [--no-broker]
 *                                  [--db ./data/eventmaster] [--offer-seconds 60] [--no-seed]
 *                                  [--tls]  (RMI sur SSL/TLS ; keystore via -Djavax.net.ssl.keyStore=... -Djavax.net.ssl.keyStorePassword=...)
 *                                  [--corba-port 2809] [--corba-host 127.0.0.1] [--corba-ior ./data/eventmaster.ior]
 * </pre>
 * Demarre : base JDBC (H2) -> broker JMS embarque (sauf --no-broker, ex. ActiveMQ via Docker) ->
 * publisher JMS (lookup JNDI) -> RMI Registry -> publication du service distant
 * -> (optionnel, --corba-port) ORB CORBA/IIOP exposant le meme metier aux clients non Java (C++, Python...).
 */
public final class ServerMain {
    private static final Logger log = LoggerFactory.getLogger(ServerMain.class);

    public static void main(String[] args) throws Exception {
        int port = EventService.DEFAULT_PORT;
        String brokerUrl = "tcp://127.0.0.1:61616";
        boolean embeddedBroker = true;
        boolean seed = true;
        String dbPath = "./data/eventmaster";
        long offerSeconds = Long.getLong("em.offer.seconds", 60);
        boolean tls = false;
        int corbaPort = -1;
        String corbaHost = null;
        String corbaIor = "./data/eventmaster.ior";
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--broker" -> brokerUrl = args[++i];
                case "--no-broker" -> embeddedBroker = false;
                case "--no-seed" -> seed = false;
                case "--db" -> dbPath = args[++i];
                case "--tls" -> tls = true;
                case "--corba-port" -> corbaPort = Integer.parseInt(args[++i]);
                case "--corba-host" -> corbaHost = args[++i];
                case "--corba-ior" -> corbaIor = args[++i];
                case "--offer-seconds" -> offerSeconds = Long.parseLong(args[++i]);
                default -> { System.err.println("Argument inconnu : " + args[i]); System.exit(2); }
            }
        }

        Database db = Database.file(dbPath);
        log.info("[BOOT] base de données prête : {}", dbPath);

        BrokerService broker = null;
        if (embeddedBroker) {
            broker = new BrokerService();
            broker.setBrokerName("eventmaster");
            broker.setPersistent(false);
            broker.setUseJmx(false);
            broker.setUseShutdownHook(false);
            broker.addConnector(brokerUrl);
            broker.start();
            log.info("[BOOT] broker JMS ActiveMQ démarré sur {}", brokerUrl);
        } else {
            log.info("[BOOT] broker externe attendu sur {}", brokerUrl);
        }

        NotificationPublisher publisher = new NotificationPublisher(brokerUrl);
        BookingService booking = new BookingService(db, Duration.ofSeconds(offerSeconds));
        AuthService auth = new AuthService(db);
        NotificationDispatcher dispatcher = new NotificationDispatcher(db, publisher);
        booking.setPostCommit(dispatcher);
        if (seed) DataSeeder.seedIfEmpty(db, auth, booking);

        EventServiceImpl impl = new EventServiceImpl(auth, booking);
        // TLS optionnel : le canal RMI (Registry + objet distant) est alors chiffre, le stub embarque la fabrique cliente SSL
        RMIClientSocketFactory csf = tls ? new SslRMIClientSocketFactory() : null;
        RMIServerSocketFactory ssf = tls ? new SslRMIServerSocketFactory() : null;
        EventService stub = (EventService) UnicastRemoteObject.exportObject(impl, Integer.getInteger("em.rmi.object.port", 0), csf, ssf);
        Registry registry = tls ? LocateRegistry.createRegistry(port, csf, ssf) : LocateRegistry.createRegistry(port);
        if (tls) log.info("[TLS] canal RMI chiffre (SSL/TLS) : le client doit faire confiance au certificat du serveur");
        registry.rebind(EventService.BIND_NAME, stub);
        log.info("[RMI] Registry démarré sur le port {}", port);
        log.info("[RMI] Service '{}' publié (rebind) - en attente de clients...", EventService.BIND_NAME);

        CorbaServer corba = null;
        if (corbaPort >= 0) {
            corba = CorbaServer.start(impl, corbaPort, corbaHost, Path.of(corbaIor));
            log.info("[CORBA] ORB JacORB (IIOP) demarre, IOR ecrit dans {}", corbaIor);
            log.info("[CORBA] clients non Java : lire cet IOR (ex. omniORB C++ : orb->string_to_object(\"file://...\"))");
        }

        BackgroundJobs jobs = new BackgroundJobs(booking, dispatcher, 24);
        dispatcher.flush();

        final BrokerService brokerRef = broker;
        final CorbaServer corbaRef = corba;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("[BOOT] arrêt du serveur...");
            jobs.close();
            dispatcher.close();
            if (corbaRef != null) corbaRef.close();
            try { UnicastRemoteObject.unexportObject(impl, true); } catch (Exception ignored) { }
            try { if (brokerRef != null) brokerRef.stop(); } catch (Exception ignored) { }
        }, "shutdown"));
        Thread.currentThread().join();
    }

    private ServerMain() {}
}
