package com.eventmaster.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jms.Connection;
import javax.jms.DeliveryMode;
import javax.jms.JMSException;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;
import javax.naming.NamingException;

/**
 * Producteur JMS cote serveur. Les ressources sont recuperees par JNDI.
 * Connexion paresseuse + reconnexion automatique a l'envoi suivant si le broker etait indisponible.
 * Le message est envoye (session ouverte) avant fermeture : la session reste ouverte tant que le publisher vit.
 */
public class NotificationPublisher implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(NotificationPublisher.class);

    private final String brokerUrl;
    private JndiResources res;
    private Connection connection;
    private Session session;
    private MessageProducer queueProducer;
    private MessageProducer topicProducer;

    /** @param brokerUrl URL du broker (ex. tcp://localhost:61616) ; enveloppee en failover borne. */
    public NotificationPublisher(String brokerUrl) {
        this.brokerUrl = boundedFailover(brokerUrl);
    }

    static String boundedFailover(String url) {
        if (url.startsWith("failover:")) return url;
        return "failover:(" + url + ")?timeout=3000&maxReconnectAttempts=1&startupMaxReconnectAttempts=1&initialReconnectDelay=300";
    }

    private void connectIfNeeded() throws JMSException, NamingException {
        if (connection != null) return;
        if (res == null) res = JndiResources.lookup(brokerUrl);
        Connection c = res.connectionFactory.createConnection();
        try {
            c.start();
            session = c.createSession(false, Session.AUTO_ACKNOWLEDGE);
            queueProducer = session.createProducer(res.notificationsQueue);
            queueProducer.setDeliveryMode(DeliveryMode.PERSISTENT);
            topicProducer = session.createProducer(res.eventsTopic);
            topicProducer.setDeliveryMode(DeliveryMode.NON_PERSISTENT);
            connection = c;
            log.info("[JMS] Producer connecte au broker");
        } catch (JMSException e) {
            try { c.close(); } catch (JMSException ignored) { }
            throw e;
        }
    }

    /** Notification privee -> Queue eventmaster.notifications (destinataire = userId). */
    public synchronized void publishPrivate(EventMessage m) throws JMSException {
        send(m, true);
    }

    /** Annonce publique (sans donnee personnelle) -> Topic eventmaster.events. */
    public synchronized void publishPublic(EventMessage m) throws JMSException {
        send(m, false);
    }

    private void send(EventMessage m, boolean priv) throws JMSException {
        try {
            connectIfNeeded();
            TextMessage msg = session.createTextMessage(m.body() == null ? "" : m.body());
            msg.setStringProperty("msgId", m.msgId());
            msg.setStringProperty("type", m.type());
            msg.setStringProperty("title", m.title() == null ? "" : m.title());
            if (m.userId() != null) msg.setLongProperty("userId", m.userId());
            if (m.eventId() != null) msg.setLongProperty("eventId", m.eventId());
            if (m.available() != null) msg.setIntProperty("available", m.available());
            if (m.status() != null) msg.setStringProperty("status", m.status());
            (priv ? queueProducer : topicProducer).send(msg);
            log.info("[JMS] PUBLISH {} {} type={} msgId={}", priv ? "Queue" : "Topic",
                    priv ? "user=" + m.userId() : "event=" + m.eventId(), m.type(), m.msgId());
        } catch (JMSException | NamingException | RuntimeException e) {
            resetConnection();
            if (e instanceof JMSException je) throw je;
            JMSException wrapped = new JMSException("Publication JMS impossible : " + e.getMessage());
            wrapped.setLinkedException(e);
            throw wrapped;
        }
    }

    private void resetConnection() {
        try { if (connection != null) connection.close(); } catch (Exception ignored) { }
        connection = null;
        session = null;
        queueProducer = null;
        topicProducer = null;
    }

    @Override
    public synchronized void close() { resetConnection(); }
}
