package com.eventmaster.messaging;

import org.apache.activemq.ActiveMQConnection;
import org.apache.activemq.transport.TransportListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jms.Connection;
import javax.jms.JMSException;
import javax.jms.Message;
import javax.jms.MessageConsumer;
import javax.jms.Session;
import javax.jms.TextMessage;
import java.io.IOException;
import java.util.function.Consumer;

/**
 * Consommateur JMS cote client (listener asynchrone).
 * <ul>
 *   <li>Topic eventmaster.events : annonces publiques (disponibilite).</li>
 *   <li>Queue eventmaster.notifications avec selecteur "userId = N" : notifications privees de l'utilisateur.</li>
 * </ul>
 * La connexion utilise le transport failover d'ActiveMQ : si le broker tombe puis redemarre,
 * la connexion et les abonnements sont retablis automatiquement. Les callbacks sont appeles sur un thread JMS
 * (le client JavaFX doit donc utiliser Platform.runLater).
 */
public class NotificationSubscriber implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(NotificationSubscriber.class);

    private final String brokerUrl;
    private final long userId;
    private final Consumer<EventMessage> onPrivate;
    private final Consumer<EventMessage> onPublic;
    private final Consumer<String> onStatus;
    private volatile Connection connection;
    private volatile boolean closed;

    public NotificationSubscriber(String brokerUrl, long userId, Consumer<EventMessage> onPrivate,
                                  Consumer<EventMessage> onPublic, Consumer<String> onStatus) {
        this.brokerUrl = brokerUrl.startsWith("failover:") ? brokerUrl
                : "failover:(" + brokerUrl + ")?maxReconnectAttempts=-1&initialReconnectDelay=500&maxReconnectDelay=3000";
        this.userId = userId;
        this.onPrivate = onPrivate;
        this.onPublic = onPublic;
        this.onStatus = onStatus;
    }

    /** Demarre la connexion en arriere-plan (ne bloque jamais l'appelant, meme si le broker est arrete). */
    public void start() {
        Thread t = new Thread(this::connect, "jms-subscriber-" + userId);
        t.setDaemon(true);
        t.start();
    }

    private void connect() {
        try {
            status("JMS : connexion...");
            JndiResources res = JndiResources.lookup(brokerUrl);
            Connection c = res.connectionFactory.createConnection();
            if (c instanceof ActiveMQConnection amq) {
                amq.addTransportListener(new TransportListener() {
                    public void onCommand(Object command) { }
                    public void onException(IOException error) { status("JMS : erreur transport"); }
                    public void transportInterupted() { status("JMS : broker injoignable, reconnexion..."); }
                    public void transportResumed() { status("JMS : connecté"); }
                });
            }
            Session session = c.createSession(false, Session.AUTO_ACKNOWLEDGE);
            MessageConsumer topicConsumer = session.createConsumer(res.eventsTopic);
            topicConsumer.setMessageListener(m -> dispatch(m, onPublic));
            MessageConsumer queueConsumer = session.createConsumer(res.notificationsQueue, "userId = " + userId);
            queueConsumer.setMessageListener(m -> dispatch(m, onPrivate));
            c.start();
            connection = c;
            if (closed) { close(); return; }
            log.info("[JMS] Consumer abonne : Topic + Queue (userId = {})", userId);
            status("JMS : connecté");
        } catch (Exception e) {
            log.warn("[JMS] connexion impossible : {}", e.toString());
            status("JMS : indisponible (" + e.getMessage() + ")");
        }
    }

    private void dispatch(Message m, Consumer<EventMessage> target) {
        try {
            String body = m instanceof TextMessage tm ? tm.getText() : "";
            EventMessage em = new EventMessage(
                    m.getStringProperty("msgId"), m.getStringProperty("type"), m.getStringProperty("title"), body,
                    m.propertyExists("userId") ? m.getLongProperty("userId") : null,
                    m.propertyExists("eventId") ? m.getLongProperty("eventId") : null,
                    m.propertyExists("available") ? m.getIntProperty("available") : null,
                    m.getStringProperty("status"));
            log.info("[JMS] RECEIVE {} type={} msgId={}", em.isPrivate() ? "Queue" : "Topic", em.type(), em.msgId());
            target.accept(em);
        } catch (Exception e) {
            log.error("[JMS] message illisible", e);
        }
    }

    private void status(String s) {
        try { if (onStatus != null) onStatus.accept(s); } catch (RuntimeException ignored) { }
    }

    @Override
    public void close() {
        closed = true;
        Connection c = connection;
        connection = null;
        if (c != null) {
            try { c.close(); } catch (JMSException ignored) { }
        }
    }
}
