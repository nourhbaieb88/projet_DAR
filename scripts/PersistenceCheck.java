import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.service.EventService;

import java.rmi.registry.LocateRegistry;
import java.util.List;

/** Verifie, via RMI, que les donnees sont retrouvees apres un redemarrage du serveur.
 *  Usage : java -cp server/target/eventmaster-server.jar scripts/PersistenceCheck.java [host] [port] */
public class PersistenceCheck {
    public static void main(String[] a) throws Exception {
        String host = a.length > 0 ? a[0] : "localhost";
        int port = a.length > 1 ? Integer.parseInt(a[1]) : 1099;
        EventService svc = (EventService) LocateRegistry.getRegistry(host, port).lookup(EventService.BIND_NAME);
        List<EventDTO> events = svc.listEvents(null, null, "date");
        System.out.println("Service RMI joint : " + svc.ping() + " - " + events.size() + " evenement(s) retrouve(s) apres redemarrage");
        for (EventDTO e : events) System.out.printf("  #%d %-40s %d/%d places%n", e.id(), e.title(), e.reserved(), e.capacity());
        var s = svc.login("carol@eventmaster.local", "Demo2026!");
        var res = svc.myReservations(s.token());
        System.out.println("Reservations de Carol apres redemarrage : " + res.size() + " -> " + res.get(0).reference() + " " + res.get(0).status());
        System.out.println("Notifications de Carol conservees : " + svc.myNotifications(s.token()).size());
    }
}
