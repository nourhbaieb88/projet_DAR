package com.eventmaster.client.net;

import com.eventmaster.common.dto.Dtos.SessionDTO;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.common.service.EventService;
import com.eventmaster.messaging.EventMessage;
import com.eventmaster.messaging.NotificationSubscriber;

import java.rmi.ConnectException;
import java.rmi.NoSuchObjectException;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.util.function.Consumer;

/** Acces au serveur : stub RMI (via le Registry), session et abonnement JMS de l'utilisateur connecte. */
public class Backend {
    @FunctionalInterface
    public interface Rmi<T> { T run(EventService service) throws Exception; }

    private final ClientConfig config;
    private volatile EventService service;
    private volatile SessionDTO session;
    private NotificationSubscriber jms;

    public Backend(ClientConfig config) { this.config = config; }

    public ClientConfig config() { return config; }
    public SessionDTO session() { return session; }
    public String token() { return session == null ? null : session.token(); }
    public boolean isLoggedIn() { return session != null; }
    public boolean isAdmin() { return session != null && session.user().isAdmin(); }

    /** Lookup RMI : Registry -> stub du service distant. */
    private synchronized EventService connect() throws RemoteException, NotBoundException {
        var registry = config.tls()
                ? LocateRegistry.getRegistry(config.host(), config.port(), new javax.rmi.ssl.SslRMIClientSocketFactory())
                : LocateRegistry.getRegistry(config.host(), config.port());
        service = (EventService) registry.lookup(EventService.BIND_NAME);
        return service;
    }

    private EventService stub() throws RemoteException, NotBoundException {
        EventService s = service;
        return s != null ? s : connect();
    }

    /** Appel distant ; une seule reconnexion si le stub est perime (serveur redemarre). */
    public <T> T call(Rmi<T> rmi) throws Exception {
        try {
            return rmi.run(stub());
        } catch (ConnectException | NoSuchObjectException e) {
            return rmi.run(connect());
        }
    }

    public SessionDTO login(String email, String password) throws Exception {
        SessionDTO s = call(svc -> svc.login(email, password));
        this.session = s;
        return s;
    }

    public void startJms(Consumer<EventMessage> onPrivate, Consumer<EventMessage> onPublic, Consumer<String> onStatus) {
        stopJms();
        if (session == null) return;
        jms = new NotificationSubscriber(config.brokerUrl(), session.user().id(), onPrivate, onPublic, onStatus);
        jms.start();
    }

    public void stopJms() {
        if (jms != null) { jms.close(); jms = null; }
    }

    public void logout() {
        stopJms();
        SessionDTO s = session;
        session = null;
        if (s != null) {
            try { stub().logout(s.token()); } catch (Exception ignored) { }
        }
    }

    /** Message lisible pour l'utilisateur. */
    public static String describe(Throwable t) {
        if (t instanceof BusinessException be) return be.getMessage();
        Throwable root = t;
        while (root.getCause() != null) root = root.getCause();
        if (root instanceof ConnectException || t instanceof ConnectException || root instanceof NotBoundException
                || root instanceof java.net.ConnectException || root instanceof java.net.UnknownHostException)
            return "Serveur injoignable. Vérifiez que le serveur EventMaster est démarré.";
        if (t instanceof RemoteException) return "Erreur de communication avec le serveur.";
        return t.getMessage() == null ? t.toString() : t.getMessage();
    }
}
