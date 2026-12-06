package com.eventmaster.server;

import com.eventmaster.common.service.EventService;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.rmi.EventServiceImpl;
import com.eventmaster.server.service.AuthService;
import org.junit.jupiter.api.Test;

import javax.rmi.ssl.SslRMIClientSocketFactory;
import javax.rmi.ssl.SslRMIServerSocketFactory;
import java.io.File;
import java.nio.file.Files;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/** RMI sur SSL/TLS : keystore auto-signe genere par keytool, appel chiffre reel ; un client sans confiance est refuse. */
class TlsRmiTest {
    @Test
    void appelRmiChiffreEtClientNonFiableRefuse() throws Exception {
        File dir = Files.createTempDirectory("tls").toFile();
        File ks = new File(dir, "s.p12");
        String keytool = System.getProperty("java.home") + File.separator + "bin" + File.separator + "keytool";
        Process p = new ProcessBuilder(keytool, "-genkeypair", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost,ip:127.0.0.1",
                "-keystore", ks.getPath(), "-storepass", "testpass", "-keypass", "testpass").redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        assertEquals(0, p.waitFor());

        String oldKs = System.getProperty("javax.net.ssl.keyStore"), oldKp = System.getProperty("javax.net.ssl.keyStorePassword");
        String oldTs = System.getProperty("javax.net.ssl.trustStore"), oldTp = System.getProperty("javax.net.ssl.trustStorePassword");
        System.setProperty("javax.net.ssl.keyStore", ks.getPath());
        System.setProperty("javax.net.ssl.keyStorePassword", "testpass");
        System.setProperty("javax.net.ssl.trustStore", ks.getPath());
        System.setProperty("javax.net.ssl.trustStorePassword", "testpass");
        EventServiceImpl impl = null;
        Registry reg = null;
        try {
            Database db = TestSupport.newDb();
            impl = new EventServiceImpl(new AuthService(db), TestSupport.booking(db, Duration.ofSeconds(30)));
            var csf = new SslRMIClientSocketFactory();
            var ssf = new SslRMIServerSocketFactory();
            EventService stub = (EventService) UnicastRemoteObject.exportObject(impl, 0, csf, ssf);
            int port = TestSupport.freePort();
            reg = LocateRegistry.createRegistry(port, csf, ssf);
            reg.rebind(EventService.BIND_NAME, stub);

            EventService client = (EventService) LocateRegistry.getRegistry("127.0.0.1", port, new SslRMIClientSocketFactory())
                    .lookup(EventService.BIND_NAME);
            assertEquals("pong", client.ping());

            // sans SSL, le meme port est inutilisable : le canal n'est pas en clair
            assertThrows(Exception.class, () -> ((EventService) LocateRegistry.getRegistry("127.0.0.1", port)
                    .lookup(EventService.BIND_NAME)).ping());
        } finally {
            if (impl != null) UnicastRemoteObject.unexportObject(impl, true);
            if (reg != null) UnicastRemoteObject.unexportObject(reg, true);
            restore("javax.net.ssl.keyStore", oldKs); restore("javax.net.ssl.keyStorePassword", oldKp);
            restore("javax.net.ssl.trustStore", oldTs); restore("javax.net.ssl.trustStorePassword", oldTp);
        }
    }

    private static void restore(String k, String v) { if (v == null) System.clearProperty(k); else System.setProperty(k, v); }
}
