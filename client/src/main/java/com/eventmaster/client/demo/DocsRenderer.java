package com.eventmaster.client.demo;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.control.Label;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Rendu des diapositives (titre, architecture, preuves, conclusion) en PNG. */
public class DocsRenderer extends Application {
    private static final double W = 1920, H = 1080;
    private static final String FONT = "-fx-font-family: 'Segoe UI';";

    @Override
    public void start(Stage stage) throws Exception {
        List<String> a = getParameters().getRaw();
        Path out = Path.of(a.get(0));
        Files.createDirectories(out);
        List<String> log = a.size() > 1 ? Files.readAllLines(Path.of(a.get(1))) : List.of();
        List<String> tests = a.size() > 2 ? Files.readAllLines(Path.of(a.get(2))) : List.of();

        save(titleSlide(), out.resolve("slide-1-titre.png"));
        save(architectureSlide(), out.resolve("slide-2-architecture.png"));
        save(evidenceSlide(log, tests), out.resolve("slide-3-preuves.png"));
        save(conclusionSlide(), out.resolve("slide-4-conclusion.png"));
        Platform.exit();
    }

    // ------------------------------------------------------------------ helpers
    private static Label label(String text, double size, String color, boolean bold) {
        Label l = new Label(text);
        l.setStyle(FONT + "-fx-font-size:" + size + "px; -fx-text-fill:" + color + ";" + (bold ? "-fx-font-weight:bold;" : ""));
        l.setWrapText(true);
        return l;
    }

    private static Pane base(String bg) {
        Pane p = new Pane();
        p.setPrefSize(W, H);
        p.setStyle("-fx-background-color:" + bg + ";");
        return p;
    }

    private static VBox box(double x, double y, double w, double h, String title, String fill, String border,
                            String... lines) {
        VBox b = new VBox(5);
        b.setPrefSize(w, h);
        b.setMinSize(w, h);
        b.setMaxSize(w, h);
        b.setPadding(new Insets(12, 14, 12, 14));
        b.setStyle("-fx-background-color:" + fill + "; -fx-background-radius:14; -fx-border-radius:14; -fx-border-color:"
                + border + "; -fx-border-width:2.5;");
        b.getChildren().add(label(title, 23, "#1e1b4b", true));
        for (String s : lines) b.getChildren().add(label(s, 17, "#374151", false));
        b.relocate(x, y);
        return b;
    }

    private static void arrow(Pane p, double x1, double y1, double x2, double y2, String color, boolean dashed) {
        Line l = new Line(x1, y1, x2, y2);
        l.setStroke(Color.web(color));
        l.setStrokeWidth(4);
        if (dashed) l.getStrokeDashArray().addAll(10d, 8d);
        p.getChildren().add(l);
        double ang = Math.atan2(y2 - y1, x2 - x1), s = 16;
        Polygon head = new Polygon(x2, y2,
                x2 - s * Math.cos(ang - 0.4), y2 - s * Math.sin(ang - 0.4),
                x2 - s * Math.cos(ang + 0.4), y2 - s * Math.sin(ang + 0.4));
        head.setFill(Color.web(color));
        p.getChildren().add(head);
    }

    private static void polyline(Pane p, String color, boolean dashed, double... pts) {
        for (int i = 0; i + 3 < pts.length; i += 2) {
            boolean last = i + 4 >= pts.length;
            if (last) arrow(p, pts[i], pts[i + 1], pts[i + 2], pts[i + 3], color, dashed);
            else {
                Line l = new Line(pts[i], pts[i + 1], pts[i + 2], pts[i + 3]);
                l.setStroke(Color.web(color));
                l.setStrokeWidth(4);
                if (dashed) l.getStrokeDashArray().addAll(10d, 8d);
                p.getChildren().add(l);
            }
        }
    }

    private static void tag(Pane p, double x, double y, String text, String color) {
        Label l = label(text, 18, "white", true);
        l.setStyle(l.getStyle() + "-fx-background-color:" + color + "; -fx-background-radius:12; -fx-padding:3 12 3 12;");
        l.setWrapText(false);
        l.relocate(x, y);
        p.getChildren().add(l);
    }

    private static void save(Node root, Path file) throws Exception {
        Scene scene = new Scene((Pane) root, W, H);
        root.applyCss();
        ((Pane) root).layout();
        WritableImage img = scene.snapshot(null);
        PixelReader pr = img.getPixelReader();
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) bi.setRGB(x, y, pr.getArgb(x, y));
        ImageIO.write(bi, "png", new File(file.toString()));
        System.out.println("ecrit : " + file);
    }

    // -------------------------------------------------------------------- slides
    private Pane titleSlide() {
        Pane p = base("linear-gradient(to bottom right, #312e81, #4f46e5 60%, #6366f1)");
        Label t = label("EventMaster", 120, "white", true);
        t.relocate(140, 190);
        Label s = label("Plateforme distribuée de réservation intelligente d'événements", 46, "#e0e7ff", false);
        s.setPrefWidth(1500);
        s.relocate(146, 340);
        VBox problem = new VBox(14,
                label("Le problème", 30, "#c7d2fe", true),
                label("•  Deux personnes veulent la dernière place : une seule doit l'obtenir.", 34, "white", false),
                label("•  Si l'événement est complet : liste d'attente équitable (FIFO) et offre limitée dans le temps.", 34, "white", false),
                label("•  Chaque client est prévenu en direct, sans rafraîchir l'écran.", 34, "white", false));
        problem.setPrefWidth(1500);
        problem.relocate(146, 480);
        HBoxLike(p, 146, 790, "Java RMI", "JMS · ActiveMQ", "JNDI", "JDBC · H2", "JavaFX");
        Label f = label("Développement d'applications réparties  —  LSI 3  —  Faculté des Sciences de Sfax  —  2026-2027",
                24, "#c7d2fe", false);
        f.relocate(146, 970);
        Label team = label("Hana Ben Hmad", 30, "white", true);
        team.relocate(146, 915);
        p.getChildren().addAll(t, s, problem, f, team);
        return p;
    }

    private static void HBoxLike(Pane p, double x, double y, String... chips) {
        double cx = x;
        for (String c : chips) {
            Label l = label(c, 30, "#1e1b4b", true);
            l.setWrapText(false);
            l.setStyle(l.getStyle() + "-fx-background-color:white; -fx-background-radius:24; -fx-padding:8 24 8 24;");
            l.relocate(cx, y);
            p.getChildren().add(l);
            cx += c.length() * 19 + 80;
        }
    }

    private Pane architectureSlide() {
        Pane p = base("#f4f5fb");
        Label t = label("Architecture : qui parle à qui, avec quelle technologie", 44, "#1e1b4b", true);
        t.relocate(70, 28);
        p.getChildren().add(t);

        // JNDI : bandeau annuaire
        VBox jndi = box(380, 125, 1160, 100, "JNDI : annuaire des ressources JMS (jndi.properties)", "#fef3c7", "#d97706",
                "lookup de  ConnectionFactory  ·  EventsTopic  ·  NotificationsQueue  (serveur ET clients : aucun nom physique dans le code)");
        p.getChildren().add(jndi);

        // clients
        String[] who = {"Alice", "Bob", "Carol"};
        for (int i = 0; i < 3; i++) {
            p.getChildren().add(box(60, 270 + i * 150, 380, 128, "Client JavaFX : " + who[i], "white", "#4f46e5",
                    "Stub RMI + listener JMS", "Appels hors du thread UI"));
        }
        // serveur
        p.getChildren().add(box(700, 270, 520, 420, "Serveur EventMaster", "#eef0fb", "#4f46e5",
                "Registry RMI :1099 + service distant EventService",
                "BookingService : réservation, annulation,",
                "  liste d'attente FIFO, offres expirantes",
                "  (transaction + verrou de ligne + UPDATE conditionnel)",
                "AuthService : PBKDF2, rôles contrôlés côté serveur",
                "NotificationDispatcher : outbox puis publication JMS",
                "après le commit, reprise si le broker est arrêté"));
        // base
        p.getChildren().add(box(1500, 270, 360, 190, "Base H2 (JDBC)", "white", "#0f766e",
                "users, events, reservations,", "waitlist_entries,", "notifications (outbox)", "contraintes CHECK / UNIQUE"));
        // broker
        p.getChildren().add(box(1500, 520, 360, 250, "Broker ActiveMQ :61616", "white", "#be123c",
                "Topic eventmaster.events", "  annonces publiques (places)", "Queue eventmaster.notifications",
                "  messages privés, sélecteur", "  userId = N, msgId unique"));

        // flux
        arrow(p, 442, 400, 698, 400, "#4f46e5", false);
        tag(p, 462, 340, "1  RMI", "#4f46e5");
        Label sync = label("appel synchrone", 16, "#4f46e5", true);
        sync.setWrapText(false);
        sync.relocate(470, 410);
        p.getChildren().add(sync);
        arrow(p, 1222, 360, 1498, 360, "#0f766e", false);
        tag(p, 1262, 300, "2  JDBC", "#0f766e");
        arrow(p, 1222, 600, 1498, 600, "#be123c", false);
        tag(p, 1235, 540, "3  JMS publish", "#be123c");
        Label after = label("après commit", 16, "#be123c", true);
        after.setWrapText(false);
        after.relocate(1262, 610);
        p.getChildren().add(after);
        polyline(p, "#be123c", true, 1500, 735, 250, 735, 250, 700);
        tag(p, 640, 745, "4  JMS push asynchrone (MessageListener)", "#be123c");
        // JNDI -> chacun
        arrow(p, 250, 268, 250, 227, "#d97706", true);
        arrow(p, 960, 268, 960, 227, "#d97706", true);
        arrow(p, 1680, 518, 1680, 400, "#d97706", true);
        polyline(p, "#d97706", true, 1680, 520, 1680, 475, 1560, 475);

        VBox legend = new VBox(8,
                label("RMI : appels synchrones (réserver, annuler, accepter une offre)  —  réponse immédiate ou refus métier.", 24, "#1f2937", false),
                label("JMS : événements asynchrones (offre de place, confirmation, annulation)  —  le serveur ne dépend pas des clients connectés.", 24, "#1f2937", false),
                label("Topic = diffusion à tous (public, sans donnée personnelle)   |   Queue = un destinataire précis (privé).", 24, "#1f2937", false));
        legend.relocate(70, 830);
        legend.setPrefWidth(1780);
        p.getChildren().add(legend);
        return p;
    }

    private Pane evidenceSlide(List<String> log, List<String> tests) {
        Pane p = base("#0f172a");
        Label t = label("Preuves : exécutions réelles", 44, "white", true);
        t.relocate(70, 28);
        VBox left = new VBox(8);
        left.setPadding(new Insets(18));
        left.setStyle("-fx-background-color:#111c33; -fx-background-radius:14; -fx-border-color:#334155; -fx-border-radius:14;");
        left.setPrefSize(900, 880);
        left.relocate(70, 120);
        left.getChildren().add(label("Tests automatisés (Maven / JUnit 5)", 28, "#a5b4fc", true));
        for (String s : tests) left.getChildren().add(mono(s, 20, s.contains("OK") || s.startsWith("22") ? "#86efac" : "#e5e7eb"));

        VBox right = new VBox(6);
        right.setPadding(new Insets(18));
        right.setStyle("-fx-background-color:#111c33; -fx-background-radius:14; -fx-border-color:#334155; -fx-border-radius:14;");
        right.setPrefSize(850, 880);
        right.relocate(1000, 120);
        right.getChildren().add(label("Journal du serveur (scénario de démonstration)", 28, "#a5b4fc", true));
        for (String s : log) right.getChildren().add(mono(s, 17, s.contains("[JMS]") ? "#fda4af" : s.contains("[JNDI]") ? "#fde68a"
                : s.contains("[RMI]") ? "#a5b4fc" : "#e5e7eb"));
        p.getChildren().addAll(t, left, right);
        return p;
    }

    private static Label mono(String text, double size, String color) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setStyle("-fx-font-family:'Consolas'; -fx-font-size:" + size + "px; -fx-text-fill:" + color + ";");
        return l;
    }

    private Pane conclusionSlide() {
        Pane p = base("linear-gradient(to bottom right, #312e81, #4f46e5)");
        Label t = label("Ce que démontre EventMaster", 60, "white", true);
        t.relocate(120, 90);
        VBox v = new VBox(22,
                label("✔  RMI : toutes les opérations métier passent par le Registry et un service distant.", 36, "white", false),
                label("✔  JMS : Topic + Queue, listeners asynchrones, outbox si le broker tombe.", 36, "white", false),
                label("✔  JNDI : lookup de la ConnectionFactory et des destinations, côté serveur et clients.", 36, "white", false),
                label("✔  JDBC : transactions, verrou de ligne, contraintes : jamais de sur-réservation (testé).", 36, "white", false),
                label("✔  JavaFX : interface complète, appels réseau hors du thread graphique.", 36, "white", false),
                label("✔  Valeur ajoutée : liste d'attente FIFO avec offre expirante, notifications en direct, statistiques.", 36, "white", false));
        v.setPrefWidth(1650);
        v.relocate(120, 230);
        Label f = label("Code, README, tests et preuves : dépôt GitHub du projet EventMaster", 30, "#c7d2fe", false);
        f.relocate(120, 940);
        p.getChildren().addAll(t, v, f);
        return p;
    }
}
