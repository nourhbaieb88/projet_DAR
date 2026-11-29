package com.eventmaster.client.demo;

import com.eventmaster.client.ClientWindow;
import com.eventmaster.client.net.ClientConfig;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.time.LocalDateTime;

/**
 * Mode démonstration ( --demo ) : ouvre 4 vraies fenetres clientes (administrateur + Alice, Bob, Carol)
 * et rejoue le scenario du cahier des charges en pilotant l'interface reelle (memes boutons, memes appels
 * RMI, memes notifications JMS). Aucun resultat n'est simule : tout passe par le serveur.
 * Prerequis : serveur demarre sur une base vierge (comptes de démonstration crees au premier lancement).
 */
public class DemoRunner {
    static final String TITLE = "Soirée Demo EventMaster";

    private final ClientConfig config;
    private final Timeline timeline = new Timeline();

    public DemoRunner(ClientConfig config) { this.config = config; }

    private void at(long ms, Runnable r) {
        timeline.getKeyFrames().add(new KeyFrame(Duration.millis(ms), e -> {
            try { r.run(); } catch (RuntimeException ex) { ex.printStackTrace(); }
        }));
    }

    public void run(Stage primary) {
        Rectangle2D b = Screen.getPrimary().getVisualBounds();
        // fond sombre derriere les 4 fenetres (video propre)
        Stage backdrop = new Stage(javafx.stage.StageStyle.UNDECORATED);
        backdrop.setX(b.getMinX());
        backdrop.setY(b.getMinY());
        backdrop.setWidth(b.getWidth());
        backdrop.setHeight(b.getHeight());
        backdrop.setScene(new javafx.scene.Scene(new javafx.scene.layout.Pane(), b.getWidth(), b.getHeight(),
                javafx.scene.paint.Color.web("#111827")));
        backdrop.setAlwaysOnTop(true);
        backdrop.show();
        double w = b.getWidth() / 2, h = b.getHeight() / 2;
        ClientWindow admin = window(primary, b.getMinX(), b.getMinY(), w, h);
        ClientWindow alice = window(new Stage(), b.getMinX() + w, b.getMinY(), w, h);
        ClientWindow bob = window(new Stage(), b.getMinX(), b.getMinY() + h, w, h);
        ClientWindow carol = window(new Stage(), b.getMinX() + w, b.getMinY() + h, w, h);

        at(1500, () -> admin.login().autoLogin("admin@eventmaster.local", "Admin2026!"));
        at(3500, () -> admin.main().showTab("Administration"));
        at(4500, () -> admin.main().adminTab.fillAndCreate(TITLE, "Conférence", "Salle B12 - Faculté des Sciences de Sfax",
                LocalDateTime.now().plusDays(3).withHour(18).withMinute(0), 2,
                "Événement de démonstration : 2 places seulement."));

        at(7000, () -> alice.login().autoLogin("alice@eventmaster.local", "Demo2026!"));
        at(7600, () -> bob.login().autoLogin("bob@eventmaster.local", "Demo2026!"));
        at(8200, () -> carol.login().autoLogin("carol@eventmaster.local", "Demo2026!"));
        at(10500, () -> { for (ClientWindow c : new ClientWindow[] {alice, bob, carol}) c.main().catalogue.selectByTitle(TITLE); });

        at(12500, () -> alice.main().catalogue.reserve());
        at(15500, () -> bob.main().catalogue.reserve());
        // le troisieme client tente de reserver : refuse (evenement complet), puis rejoint la liste d'attente
        at(19000, () -> carol.main().catalogue.reserve());
        at(22000, () -> carol.main().catalogue.joinWaitlist());
        at(25000, () -> carol.main().showTab("Liste d'attente"));

        at(27000, () -> alice.main().showTab("Mes réservations"));
        at(29000, () -> alice.main().reservationsTab.cancelFirstActive());   // libere une place -> offre a Carol via JMS
        at(37500, () -> carol.main().waitlistTab.acceptFirstOffer());
        at(40500, () -> carol.main().showTab("Mes réservations"));
        at(43000, () -> carol.main().showTab("Notifications"));

        at(45500, () -> { admin.main().adminTab.showSubTab(1); admin.main().adminTab.selectByTitle(TITLE); });
        at(49500, () -> admin.main().adminTab.showSubTab(2));
        at(54500, () -> System.out.println("[DEMO] scenario termine"));

        System.out.println("[DEMO] t0=" + System.currentTimeMillis());
        timeline.play();
    }

    private ClientWindow window(Stage stage, double x, double y, double w, double h) {
        stage.setX(x);
        stage.setY(y);
        stage.setWidth(w);
        stage.setHeight(h);
        ClientWindow cw = new ClientWindow(stage, config);
        stage.setAlwaysOnTop(true); // la demo reste visible meme si une autre application prend le focus
        cw.showLogin();
        stage.setX(x);
        stage.setY(y);
        return cw;
    }
}
