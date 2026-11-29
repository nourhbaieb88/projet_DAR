package com.eventmaster.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jms.ConnectionFactory;
import javax.jms.Queue;
import javax.jms.Topic;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Hashtable;
import java.util.Properties;

/**
 * Role de JNDI dans EventMaster : le code metier ne connait ni la classe de la ConnectionFactory
 * ni le nom physique des destinations. Il fait un lookup dans l'annuaire JNDI configure par
 * jndi.properties (provider ActiveMQ) et recupere ConnectionFactory, Topic et Queue.
 */
public final class JndiResources {
    private static final Logger log = LoggerFactory.getLogger(JndiResources.class);

    public static final String CONNECTION_FACTORY = "ConnectionFactory";
    public static final String EVENTS_TOPIC = "EventsTopic";
    public static final String NOTIFICATIONS_QUEUE = "NotificationsQueue";

    public final ConnectionFactory connectionFactory;
    public final Topic eventsTopic;
    public final Queue notificationsQueue;

    private JndiResources(ConnectionFactory cf, Topic t, Queue q) {
        this.connectionFactory = cf;
        this.eventsTopic = t;
        this.notificationsQueue = q;
    }

    /** Construit l'environnement JNDI : jndi.properties + URL du broker surchargee. */
    static Hashtable<String, Object> environment(String brokerUrl) {
        Properties p = new Properties();
        try (InputStream in = JndiResources.class.getResourceAsStream("/jndi.properties")) {
            if (in == null) throw new IllegalStateException("jndi.properties introuvable dans le classpath");
            p.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Lecture de jndi.properties impossible", e);
        }
        Hashtable<String, Object> env = new Hashtable<>();
        p.forEach((k, v) -> env.put(k.toString(), v.toString()));
        if (brokerUrl != null && !brokerUrl.isBlank()) {
            env.put(Context.PROVIDER_URL, brokerUrl);
        }
        return env;
    }

    /** Lookup JNDI de la ConnectionFactory et des deux destinations. */
    public static JndiResources lookup(String brokerUrl) throws NamingException {
        Hashtable<String, Object> env = environment(brokerUrl);
        log.info("[JNDI] InitialContext factory={} provider={}", env.get(Context.INITIAL_CONTEXT_FACTORY),
                env.get(Context.PROVIDER_URL));
        Context ctx = new InitialContext(env);
        try {
            ConnectionFactory cf = (ConnectionFactory) ctx.lookup(CONNECTION_FACTORY);
            log.info("[JNDI] lookup('{}') OK -> {}", CONNECTION_FACTORY, cf.getClass().getSimpleName());
            Topic topic = (Topic) ctx.lookup(EVENTS_TOPIC);
            log.info("[JNDI] lookup('{}') OK -> topic {}", EVENTS_TOPIC, safeName(topic));
            Queue queue = (Queue) ctx.lookup(NOTIFICATIONS_QUEUE);
            log.info("[JNDI] lookup('{}') OK -> queue {}", NOTIFICATIONS_QUEUE, safeName(queue));
            return new JndiResources(cf, topic, queue);
        } finally {
            ctx.close();
        }
    }

    private static String safeName(Object dest) {
        try {
            if (dest instanceof Topic t) return t.getTopicName();
            if (dest instanceof Queue q) return q.getQueueName();
        } catch (Exception ignored) { }
        return String.valueOf(dest);
    }
}
