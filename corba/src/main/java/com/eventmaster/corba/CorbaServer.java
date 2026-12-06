package com.eventmaster.corba;

import com.eventmaster.common.service.EventService;
import org.omg.CORBA.ORB;
import org.omg.PortableServer.POA;
import org.omg.PortableServer.POAHelper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Demarre un ORB JacORB (IIOP), active le servant {@link EventServiceCorba} et publie son IOR
 * (fichier texte + journal) pour que n'importe quel client CORBA (C++, Python...) puisse s'y connecter.
 */
public final class CorbaServer implements AutoCloseable {
    private final ORB orb;
    private final Thread loop;
    private final String ior;

    private CorbaServer(ORB orb, Thread loop, String ior) { this.orb = orb; this.loop = loop; this.ior = ior; }

    public String ior() { return ior; }

    /**
     * @param port      port IIOP d'ecoute (0 = aleatoire)
     * @param host      adresse annoncee dans l'IOR (null = adresse locale detectee par l'ORB)
     * @param iorFile   fichier ou ecrire l'IOR (null = pas de fichier)
     */
    public static CorbaServer start(EventService service, int port, String host, Path iorFile) throws Exception {
        System.setProperty("javax.rmi.CORBA.StubClass", RmiStubDelegate.class.getName());
        Properties p = new Properties();
        p.setProperty("org.omg.CORBA.ORBClass", "org.jacorb.orb.ORB");
        p.setProperty("org.omg.CORBA.ORBSingletonClass", "org.jacorb.orb.ORBSingleton");
        if (port > 0) p.setProperty("OAPort", String.valueOf(port));
        if (host != null && !host.isBlank()) p.setProperty("jacorb.ior_proxy_host", host);
        ORB orb = ORB.init(new String[0], p);
        POA root = POAHelper.narrow(orb.resolve_initial_references("RootPOA"));
        root.the_POAManager().activate();
        org.omg.CORBA.Object ref = root.servant_to_reference(new EventServiceCorba(service));
        String ior = orb.object_to_string(ref);
        if (iorFile != null) {
            if (iorFile.getParent() != null) Files.createDirectories(iorFile.getParent());
            Files.write(iorFile, ior.getBytes(StandardCharsets.US_ASCII));
        }
        Thread t = new Thread(orb::run, "corba-orb");
        t.setDaemon(true);
        t.start();
        return new CorbaServer(orb, t, ior);
    }

    @Override public void close() {
        try { orb.shutdown(true); } catch (Exception ignored) { }
    }

}
