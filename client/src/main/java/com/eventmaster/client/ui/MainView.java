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
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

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

        setTop(new VBox(buildHeader(), banner));
        setCenter(tabs);
        BorderPane.setMargin(tabs, new Insets(12));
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
