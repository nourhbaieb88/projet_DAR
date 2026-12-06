package com.eventmaster.client.ui;

import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.dto.Dtos.ReservationDTO;
import com.eventmaster.common.dto.Dtos.WaitlistDTO;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;
import com.eventmaster.common.service.BusinessException;
import javafx.animation.PauseTransition;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/** Catalogue : recherche, filtres, tri, fiche detaillee, reservation et liste d'attente. */
public class CatalogueTab extends SplitPane {
    private final MainView main;
    private final Backend backend;

    private final ObservableList<EventDTO> items = FXCollections.observableArrayList();
    private final TableView<EventDTO> table = new TableView<>(items);
    private final TextField search = new TextField();
    private final ComboBox<String> category = new ComboBox<>();
    private final ComboBox<String> sort = new ComboBox<>();
    private final PauseTransition searchDelay = new PauseTransition(Duration.millis(300));
    private final AtomicLong requestSeq = new AtomicLong();
    private boolean updatingCategories;

    private final Label dTitle = new Label("Sélectionnez un événement");
    private final Label dMeta = new Label();
    private final Label dDesc = new Label();
    private final Label dSeats = new Label();
    private final ProgressBar bar = new ProgressBar(0);
    private final Label dMine = new Label();
    private final Button reserveBtn = new Button("Réserver ma place");
    private final Button waitBtn = new Button("Rejoindre la liste d'attente");
    private final Button acceptBtn = new Button("Accepter l'offre");

    public CatalogueTab(MainView main, Backend backend) {
        this.main = main;
        this.backend = backend;
        setOrientation(Orientation.HORIZONTAL);
        getItems().addAll(buildLeft(), buildDetail());
        setDividerPositions(0.66);
    }

    @SuppressWarnings("unchecked")
    private VBox buildLeft() {
        search.setPromptText("Rechercher un événement, un lieu...");
        HBox.setHgrow(search, Priority.ALWAYS);
        category.getItems().add("Toutes");
        category.setValue("Toutes");
        sort.getItems().addAll("Date", "Titre", "Disponibilité");
        sort.setValue("Date");
        Button refresh = new Button("Actualiser");
        refresh.getStyleClass().add("ghost");
        refresh.setOnAction(e -> refresh());
        search.setMinWidth(120);
        category.setPrefWidth(105);
        sort.setPrefWidth(105);
        category.setTooltip(new Tooltip("Filtrer par catégorie"));
        sort.setTooltip(new Tooltip("Trier par"));
        HBox tools = new HBox(8, search, category, sort, refresh);
        tools.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        searchDelay.setOnFinished(e -> refresh());
        search.textProperty().addListener((o, a, b) -> searchDelay.playFromStart());
        category.valueProperty().addListener((o, a, b) -> { if (!updatingCategories) refresh(); });
        sort.valueProperty().addListener((o, a, b) -> refresh());

        TableColumn<EventDTO, String> cTitle = col("Événement", 230, e -> e.title());
        TableColumn<EventDTO, String> cCat = col("Catégorie", 90, e -> e.category());
        TableColumn<EventDTO, String> cLoc = col("Lieu", 170, e -> e.location());
        TableColumn<EventDTO, String> cDate = col("Date", 120, e -> Fmt.date(e.startsAt()));
        TableColumn<EventDTO, String> cSeats = col("Places", 80, e -> e.reserved() + " / " + e.capacity());
        TableColumn<EventDTO, EventDTO> cState = new TableColumn<>("Disponibilité");
        cState.setPrefWidth(110);
        cState.setCellValueFactory(c -> new javafx.beans.property.SimpleObjectProperty<>(c.getValue()));
        cState.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(EventDTO e, boolean empty) {
                super.updateItem(e, empty);
                if (empty || e == null) { setGraphic(null); return; }
                String kind = e.status() != EventStatus.PUBLISHED ? "danger" : e.isFull() ? "danger"
                        : e.available() <= Math.max(2, e.capacity() / 5) ? "warn" : "ok";
                setGraphic(Fmt.badge(Fmt.availability(e), kind));
            }
        });
        table.getColumns().addAll(cTitle, cCat, cLoc, cDate, cSeats, cState);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("Aucun événement ne correspond a votre recherche."));
        table.setRowFactory(t -> new TableRow<>() {
            @Override protected void updateItem(EventDTO e, boolean empty) {
                super.updateItem(e, empty);
                getStyleClass().remove("full-row");
                if (!empty && e != null && e.isFull()) getStyleClass().add("full-row");
            }
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            updateDetail();
            if (b != null && (a == null || a.id() != b.id())) Motion.fadeIn(detailCard, 240, 8);
        });
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox box = new VBox(10, tools, table);
        box.setPadding(new Insets(12));
        return box;
    }

    private static <S> TableColumn<S, String> col(String name, double w, java.util.function.Function<S, String> f) {
        TableColumn<S, String> c = new TableColumn<>(name);
        c.setPrefWidth(w);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        return c;
    }

    private final Label dWeather = new Label();
    private VBox detailCard;
    private final Map<Long, String> weatherCache = new ConcurrentHashMap<>();

    private VBox buildDetail() {
        dWeather.setWrapText(true);
        dWeather.getStyleClass().add("muted");
        dTitle.getStyleClass().add("title");
        dTitle.setWrapText(true);
        dMeta.getStyleClass().add("muted");
        dMeta.setWrapText(true);
        dDesc.setWrapText(true);
        bar.setMaxWidth(Double.MAX_VALUE);
        dMine.setWrapText(true);
        dMine.setStyle("-fx-font-weight: bold;");

        reserveBtn.getStyleClass().add("primary");
        reserveBtn.setMaxWidth(Double.MAX_VALUE);
        reserveBtn.setOnAction(e -> reserve());
        waitBtn.getStyleClass().add("warn");
        waitBtn.setMaxWidth(Double.MAX_VALUE);
        waitBtn.setOnAction(e -> joinWaitlist());
        acceptBtn.getStyleClass().add("success");
        acceptBtn.setMaxWidth(Double.MAX_VALUE);
        acceptBtn.setOnAction(e -> acceptOffer());

        VBox box = detailCard = new VBox(10, dTitle, dMeta, dWeather, dDesc, new Separator(), dSeats, bar, dMine, reserveBtn, waitBtn, acceptBtn);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(18));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox wrap = new VBox(scroll);
        wrap.setPadding(new Insets(12, 12, 12, 4));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        updateDetail();
        return wrap;
    }

    // ------------------------------------------------------------------ donnees
    public void refresh() {
        long seq = requestSeq.incrementAndGet();
        String s = search.getText();
        String cat = category.getValue();
        String sortKey = switch (sort.getValue() == null ? "Date" : sort.getValue()) {
            case "Titre" -> "title";
            case "Disponibilité" -> "availability";
            default -> "date";
        };
        EventDTO selected = table.getSelectionModel().getSelectedItem();
        Long selectedId = selected == null ? null : selected.id();
        Async.run(() -> new Object[] {
                backend.call(svc -> svc.listEvents(s, cat, sortKey)),
                backend.call(svc -> svc.listCategories())
        }, r -> {
            if (seq != requestSeq.get()) return; // une requete plus recente est en cours
            @SuppressWarnings("unchecked") List<EventDTO> events = (List<EventDTO>) r[0];
            @SuppressWarnings("unchecked") List<String> cats = (List<String>) r[1];
            items.setAll(events);
            updatingCategories = true;
            String current = category.getValue();
            List<String> all = new ArrayList<>();
            all.add("Toutes");
            all.addAll(cats);
            category.getItems().setAll(all);
            category.setValue(all.contains(current) ? current : "Toutes");
            updatingCategories = false;
            if (selectedId != null) {
                items.stream().filter(e -> e.id() == selectedId).findFirst()
                        .ifPresent(e -> table.getSelectionModel().select(e));
            }
            updateDetail();
        }, main::fail);
    }

    /** Met a jour la fiche selon l'evenement choisi et MON etat (reservation, attente, offre). */
    public void updateDetail() {
        EventDTO e = table.getSelectionModel().getSelectedItem();
        if (e != null) {
            // l'objet de la table peut etre plus recent que celui affiche : on reprend la derniere version
            e = items.stream().filter(x -> x.id() == table.getSelectionModel().getSelectedItem().id()).findFirst().orElse(e);
        }
        boolean none = e == null;
        reserveBtn.setVisible(!none);
        reserveBtn.setManaged(!none);
        if (none) {
            dTitle.setText("Sélectionnez un événement");
            dMeta.setText("");
            dWeather.setText("");
            dDesc.setText("Cliquez sur une ligne du catalogue pour voir le détail et réserver.");
            dSeats.setText("");
            bar.setProgress(0);
            dMine.setText("");
            waitBtn.setVisible(false); waitBtn.setManaged(false);
            acceptBtn.setVisible(false); acceptBtn.setManaged(false);
            return;
        }
        dTitle.setText(e.title());
        dMeta.setText(e.category() + "  |  " + e.location() + "  |  " + Fmt.date(e.startsAt()));
        showWeather(e.id());
        dDesc.setText(e.description() == null || e.description().isBlank() ? "Pas de description." : e.description());
        dSeats.setText(e.isFull() ? "Complet (" + e.capacity() + " / " + e.capacity() + " places prises)"
                : e.available() + " place(s) disponible(s) sur " + e.capacity());
        double fill = e.capacity() == 0 ? 0 : (double) e.reserved() / e.capacity();
        Motion.animateProgress(bar, fill);
        bar.getStyleClass().removeAll("ok", "warn", "full");
        bar.getStyleClass().add(e.isFull() ? "full" : fill > 0.75 ? "warn" : "ok");

        Optional<ReservationDTO> mine = main.activeReservationFor(e.id());
        Optional<WaitlistDTO> wait = main.openWaitlistFor(e.id());
        boolean open = e.status() == EventStatus.PUBLISHED;
        boolean offer = wait.isPresent() && wait.get().status() == WaitStatus.OFFERED;

        if (mine.isPresent()) dMine.setText("Vous avez une réservation confirmée : " + mine.get().reference());
        else if (offer) dMine.setText("Une place vous est proposée ! Offre : " + Fmt.remaining(wait.get().offerExpiresAt()));
        else if (wait.isPresent()) dMine.setText("Vous êtes en liste d'attente (position " + wait.get().position() + ").");
        else dMine.setText(open ? "" : "Cet événement n'est pas ouvert aux réservations.");

        reserveBtn.setDisable(!open || mine.isPresent() || wait.isPresent() || e.isFull());
        reserveBtn.setText(backend.isLoggedIn() ? "Réserver ma place" : "Se connecter pour réserver");
        if (!backend.isLoggedIn() && open) reserveBtn.setDisable(false);
        boolean canWait = open && e.isFull() && mine.isEmpty() && wait.isEmpty();
        waitBtn.setVisible(canWait && backend.isLoggedIn());
        waitBtn.setManaged(waitBtn.isVisible());
        acceptBtn.setVisible(offer);
        acceptBtn.setManaged(offer);
    }

    /** Meteo du jour de l'evenement : API externe Open-Meteo interrogee par le SERVEUR (RMI), en tache de fond, avec cache. */
    private void showWeather(long eventId) {
        String known = weatherCache.get(eventId);
        if (known != null) { dWeather.setText(known); return; }
        dWeather.setText("Météo : chargement...");
        Async.run(() -> backend.call(s -> s.weatherForecast(eventId)), w -> {
            String t = "Météo prévue à " + w.city() + " : " + w.description() + ", " + Math.round(w.tempMin()) + " à "
                    + Math.round(w.tempMax()) + " °C, pluie " + w.rainProbability() + " %  (" + w.source() + ")";
            weatherCache.put(eventId, t);
            EventDTO cur = selected();
            if (cur != null && cur.id() == eventId) dWeather.setText(t);
        }, err -> {
            String t = "Météo : " + Backend.describe(err);
            EventDTO cur = selected();
            if (cur != null && cur.id() == eventId) dWeather.setText(t);
        });
    }

    // ------------------------------------------------------------------ actions
    private EventDTO selected() { return table.getSelectionModel().getSelectedItem(); }

    public void reserve() {
        EventDTO e = selected();
        if (e == null) return;
        if (!backend.isLoggedIn()) { main.window().showLogin(); return; }
        reserveBtn.setDisable(true);
        Async.run(() -> backend.call(s -> s.reserve(backend.token(), e.id())), r -> {
            main.banner().ok("Réservation confirmée : " + r.reference());
            main.refreshAll();
        }, err -> {
            main.fail(err);
            main.refreshAll();
        });
    }

    public void joinWaitlist() {
        EventDTO e = selected();
        if (e == null) return;
        waitBtn.setDisable(true);
        Async.run(() -> backend.call(s -> s.joinWaitlist(backend.token(), e.id())), w -> {
            main.banner().ok("Vous êtes en position " + w.position() + " sur la liste d'attente.");
            main.refreshAll();
            waitBtn.setDisable(false);
        }, err -> {
            waitBtn.setDisable(false);
            main.fail(err);
            main.refreshAll();
        });
    }

    public void acceptOffer() {
        EventDTO e = selected();
        if (e == null) return;
        main.openWaitlistFor(e.id()).ifPresent(w -> main.waitlistTab.accept(w));
    }

    // ------------------------------------------------- pilotage (mode demonstration)
    public void selectByTitle(String title) {
        items.stream().filter(e -> e.title().equals(title)).findFirst().ifPresent(e -> {
            table.getSelectionModel().select(e);
            table.scrollTo(e);
        });
        updateDetail();
    }

    public void setSearch(String text) { search.setText(text); }

    public boolean isReserveEnabled() { return !reserveBtn.isDisabled(); }
}
