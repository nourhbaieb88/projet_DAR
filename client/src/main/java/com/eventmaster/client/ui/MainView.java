package com.eventmaster.client.ui;

import com.eventmaster.client.ClientWindow;
import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.ReservationStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;
import com.eventmaster.messaging.EventMessage;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fenetre principale : catalogue, mes reservations, liste d'attente, notifications et administration.
 * Les notifications JMS arrivent sur un thread JMS : elles sont rebasculees sur le thread JavaFX
 * (Platform.runLater) ; la base reste la source de verite (rechargement via RMI).
 */
public class MainView extends BorderPane {
    private final ClientWindow window;
    private final Backend backend;

    final ObservableList<ReservationDTO> reservations = FXCollections.observableArrayList();
    final ObservableList<WaitlistDTO> waitlist = FXCollections.observableArrayList();
    final ObservableList<NotificationDTO> notifications = FXCollections.observableArrayList();

    private final Banner banner = new Banner();
    private final Label jmsStatus = new Label("JMS : -");
    private final Label rmiStatus = new Label();
    private final TabPane tabs = new TabPane();
    private final Label bellBadge = new Label();
    private StackPane bell;
    private long lastUnread = -1;
    private final Set<String> toasted = ConcurrentHashMap.newKeySet();

    public final CatalogueTab catalogue;
    public final ReservationsTab reservationsTab;
    public final WaitlistTab waitlistTab;
    public final NotificationsTab notificationsTab;
    public final AdminTab adminTab;

    private final Tab tCatalogue, tReservations, tWaitlist, tNotifications, tAdmin;

    public MainView(ClientWindow window, Backend backend) {
        this.window = window;
        this.backend = backend;

        catalogue = new CatalogueTab(this, backend);
        tCatalogue = tab("Catalogue", catalogue);
        tabs.getTabs().add(tCatalogue);

        if (backend.isLoggedIn()) {
            reservationsTab = new ReservationsTab(this, backend);
            waitlistTab = new WaitlistTab(this, backend);
            notificationsTab = new NotificationsTab(this, backend);
            tReservations = tab("Mes réservations", reservationsTab);
            tWaitlist = tab("Liste d'attente", waitlistTab);
            tNotifications = tab("Notifications", notificationsTab);
            tabs.getTabs().addAll(tReservations, tWaitlist, tNotifications);
        } else {
            reservationsTab = null; waitlistTab = null; notificationsTab = null;
            tReservations = null; tWaitlist = null; tNotifications = null;
        }
        if (backend.isAdmin()) {
            adminTab = new AdminTab(this, backend);
            tAdmin = tab("Administration", adminTab);
            tabs.getTabs().add(tAdmin);
        } else {
            adminTab = null;
            tAdmin = null;
        }

        setTop(buildHeader());
        // couche flottante : notifications (haut droite) + bouton cloche (bas droite) par-dessus les onglets
        StackPane layers = new StackPane(tabs, banner);
        StackPane.setAlignment(banner, Pos.TOP_RIGHT);
        if (backend.isLoggedIn()) {
            bell = buildBell();
            StackPane.setAlignment(bell, Pos.BOTTOM_RIGHT);
            StackPane.setMargin(bell, new Insets(0, 22, 18, 0));
            layers.getChildren().add(bell);
        }
        setCenter(layers);
        BorderPane.setMargin(layers, new Insets(12));
        // transition douce a chaque changement d'onglet
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null) Motion.fadeIn(b.getContent(), 260, 10);
        });
        Platform.runLater(() -> Motion.fadeIn(layers, 450, 14));
        HBox status = new HBox(16, rmiStatus, jmsStatus);
        status.getStyleClass().add("status-bar");
        status.setAlignment(Pos.CENTER_LEFT);
        setBottom(status);
        rmiStatus.setText("RMI : " + backend.config().host() + ":" + backend.config().port());
        rmiStatus.getStyleClass().add("muted");
        jmsStatus.getStyleClass().add("muted");
    }

    private Tab tab(String title, javafx.scene.Node content) {
        Tab t = new Tab(title, content);
        t.setClosable(false);
        return t;
    }

    private HBox buildHeader() {
        Label brand = new Label("EventMaster");
        brand.getStyleClass().add("brand-small");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(14, brand, spacer);
        bar.getStyleClass().add("header-bar");
        if (backend.isLoggedIn()) {
            UserDTO u = backend.session().user();
            Label chip = new Label(u.name() + (u.isAdmin() ? "  |  ADMIN" : ""));
            chip.getStyleClass().add("chip");
            Button logout = new Button("Déconnexion");
            logout.setOnAction(e -> window.showLogin());
            bar.getChildren().addAll(chip, logout);
        } else {
            Label chip = new Label("Visiteur");
            chip.getStyleClass().add("chip");
            Button login = new Button("Se connecter");
            login.setOnAction(e -> window.showLogin());
            bar.getChildren().addAll(chip, login);
        }
        return bar;
    }

    /** Charge les donnees initiales et demarre l'ecoute JMS. */
    public void start() {
        catalogue.refresh();
        if (backend.isLoggedIn()) {
            refreshMine();
            backend.startJms(m -> Platform.runLater(() -> onPrivate(m)), m -> Platform.runLater(() -> onPublic(m)),
                    s -> Platform.runLater(() -> jmsStatus.setText(s)));
        } else {
            jmsStatus.setText("JMS : connectez-vous pour recevoir les notifications");
        }
        if (adminTab != null) adminTab.refresh();
    }

    public void dispose() {
        backend.stopJms();
        if (waitlistTab != null) waitlistTab.stop();
    }

    // -------------------------------------------------------------- messages JMS
    private void onPrivate(EventMessage m) {
        if (toasted.add(m.msgId() == null ? String.valueOf(System.nanoTime()) : m.msgId())) {
            banner.live(m.title(), m.body());
        }
        refreshMine();
        catalogue.refresh();
        if (adminTab != null) adminTab.refresh();
    }

    private void onPublic(EventMessage m) {
        catalogue.refresh();
        if (adminTab != null) adminTab.refreshQuiet();
    }

    // ---------------------------------------------------------------- donnees
    /** Recharge mes reservations, ma liste d'attente et mes notifications. */
    public void refreshMine() {
        if (!backend.isLoggedIn()) return;
        Async.run(() -> {
            String t = backend.token();
            return new Object[] {
                    backend.call(s -> s.myReservations(t)),
                    backend.call(s -> s.myWaitlist(t)),
                    backend.call(s -> s.myNotifications(t))
            };
        }, r -> {
            @SuppressWarnings("unchecked") List<ReservationDTO> res = (List<ReservationDTO>) r[0];
            @SuppressWarnings("unchecked") List<WaitlistDTO> wl = (List<WaitlistDTO>) r[1];
            @SuppressWarnings("unchecked") List<NotificationDTO> nt = (List<NotificationDTO>) r[2];
            reservations.setAll(res);
            waitlist.setAll(wl);
            notifications.setAll(nt);
            nt.forEach(n -> toasted.add(n.msgId())); // deja connues : pas de bandeau en double
            updateTabTitles();
            catalogue.updateDetail();
        }, this::fail);
    }

    public void refreshAll() {
        refreshMine();
        catalogue.refresh();
        if (adminTab != null) adminTab.refresh();
    }

    private void updateTabTitles() {
        long active = reservations.stream().filter(r -> r.status() == ReservationStatus.CONFIRMED).count();
        long offers = waitlist.stream().filter(w -> w.status() == WaitStatus.OFFERED).count();
        long waiting = waitlist.stream().filter(w -> w.status() == WaitStatus.WAITING).count();
        long unread = notifications.stream().filter(n -> !n.read()).count();
        tReservations.setText("Mes réservations (" + active + ")");
        tWaitlist.setText("Liste d'attente (" + waiting + (offers > 0 ? ", " + offers + " offre(s) !" : "") + ")");
        tNotifications.setText("Notifications" + (unread > 0 ? " (" + unread + ")" : ""));
        updateBell(unread);
    }

    /** Bouton flottant : cloche + pastille du nombre de notifications non lues ; rebondit quand il en arrive une. */
    private StackPane buildBell() {
        SVGPath icon = new SVGPath();
        icon.setContent("M12 2 C8 2 6 5 6 8 L6 12 L4 16 L20 16 L18 12 L18 8 C18 5 16 2 12 2 Z M10 18 C10 19.5 11 21 12 21 C13 21 14 19.5 14 18 Z");
        icon.setFill(Color.WHITE);
        icon.setScaleX(1.05);
        icon.setScaleY(1.05);
        Circle disc = new Circle(26);
        disc.getStyleClass().add("fab-disc");
        bellBadge.getStyleClass().add("fab-badge");
        StackPane.setAlignment(bellBadge, Pos.TOP_RIGHT);
        StackPane fab = new StackPane(disc, icon, bellBadge);
        fab.getStyleClass().add("fab");
        fab.setMaxSize(56, 56);
        fab.setPickOnBounds(false);
        fab.setOnMouseClicked(e -> showTab("Notifications"));
        Tooltip.install(fab, new Tooltip("Notifications"));
        bellBadge.setVisible(false);
        return fab;
    }

    private void updateBell(long unread) {
        if (bell == null) return;
        bellBadge.setText(unread > 99 ? "99+" : String.valueOf(unread));
        bellBadge.setVisible(unread > 0);
        if (lastUnread >= 0 && unread > lastUnread) Motion.pop(bell);
        lastUnread = unread;
    }

    // ---------------------------------------------------------------- aides UI
    public Optional<ReservationDTO> activeReservationFor(long eventId) {
        return reservations.stream()
                .filter(r -> r.eventId() == eventId && r.status() == ReservationStatus.CONFIRMED).findFirst();
    }

    public Optional<WaitlistDTO> openWaitlistFor(long eventId) {
        return waitlist.stream().filter(w -> w.eventId() == eventId
                && (w.status() == WaitStatus.WAITING || w.status() == WaitStatus.OFFERED)).findFirst();
    }

    public Banner banner() { return banner; }

    public void fail(Throwable t) {
        banner.error(Backend.describe(t));
        if (t instanceof com.eventmaster.common.service.BusinessException be
                && com.eventmaster.common.service.BusinessException.UNAUTHENTICATED.equals(be.getCode()))
            window.showLogin();
    }

    public ClientWindow window() { return window; }

    public void showTab(String prefix) {
        for (Tab t : tabs.getTabs()) {
            if (t.getText().startsWith(prefix)) { tabs.getSelectionModel().select(t); return; }
        }
    }
}
