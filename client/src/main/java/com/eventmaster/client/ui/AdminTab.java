package com.eventmaster.client.ui;

import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Espace administrateur : gestion des evenements, participants, liste d'attente et statistiques. */
public class AdminTab extends TabPane {
    private final MainView main;
    private final Backend backend;

    // ----- evenements
    private final ObservableList<EventDTO> events = FXCollections.observableArrayList();
    private final TableView<EventDTO> table = new TableView<>(events);
    private final TextField title = new TextField();
    private final ComboBox<String> category = new ComboBox<>();
    private final TextField location = new TextField();
    private final DatePicker date = new DatePicker(LocalDate.now().plusDays(7));
    private final Spinner<Integer> hour = new Spinner<>(0, 23, 18);
    private final Spinner<Integer> minute = new Spinner<>(0, 55, 0, 5);
    private final Spinner<Integer> capacity = new Spinner<>(1, 100000, 50);
    private final TextArea description = new TextArea();
    private final Button createBtn = new Button("Créer l'événement");
    private final Button saveBtn = new Button("Enregistrer les modifications");
    private final Button publishBtn = new Button("Publier");
    private final Button cancelEventBtn = new Button("Annuler l'événement");
    private final Label formTitle = new Label("Nouvel événement");

    // ----- participants
    private final ComboBox<EventDTO> eventPicker = new ComboBox<>(events);
    private final ObservableList<ReservationDTO> participants = FXCollections.observableArrayList();
    private final ObservableList<WaitlistDTO> waiting = FXCollections.observableArrayList();

    // ----- statistiques
    private final HBox statCards = new HBox(14);
    private final ObservableList<EventStat> statRows = FXCollections.observableArrayList();
    private final XYChart.Series<String, Number> fillSeries = new XYChart.Series<>();

    public AdminTab(MainView main, Backend backend) {
        this.main = main;
        this.backend = backend;
        setTabClosingPolicy(TabClosingPolicy.UNAVAILABLE);
        Tab t1 = new Tab("Événements", buildEvents());
        Tab t2 = new Tab("Participants et attente", buildParticipants());
        Tab t3 = new Tab("Statistiques", buildStats());
        getTabs().addAll(t1, t2, t3);
        t3.setOnSelectionChanged(e -> { if (t3.isSelected()) refreshStats(); });
    }

    // ============================================================ evenements
    @SuppressWarnings("unchecked")
    private SplitPane buildEvents() {
        TableColumn<EventDTO, String> cTitle = new TableColumn<>("Événement");
        cTitle.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));
        cTitle.setPrefWidth(240);
        TableColumn<EventDTO, String> cDate = new TableColumn<>("Date");
        cDate.setCellValueFactory(c -> new SimpleStringProperty(Fmt.date(c.getValue().startsAt())));
        cDate.setPrefWidth(125);
        TableColumn<EventDTO, String> cSeats = new TableColumn<>("Places");
        cSeats.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().reserved() + " / " + c.getValue().capacity()));
        cSeats.setPrefWidth(70);
        TableColumn<EventDTO, EventDTO> cState = new TableColumn<>("Etat");
        cState.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        cState.setPrefWidth(100);
        cState.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(EventDTO e, boolean empty) {
                super.updateItem(e, empty);
                if (empty || e == null) { setGraphic(null); return; }
                setGraphic(Fmt.badge(Fmt.eventStatus(e.status()), switch (e.status()) {
                    case PUBLISHED -> e.isFull() ? "warn" : "ok";
                    case DRAFT -> "info";
                    case CANCELLED -> "danger";
                }));
            }
        });
        table.getColumns().addAll(cTitle, cDate, cSeats, cState);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getSelectionModel().selectedItemProperty().addListener((o, a, e) -> load(e));
        VBox.setVgrow(table, Priority.ALWAYS);
        Button newBtn = new Button("Nouvel événement");
        newBtn.getStyleClass().add("ghost");
        newBtn.setOnAction(e -> { table.getSelectionModel().clearSelection(); load(null); });
        VBox left = new VBox(10, table, newBtn);
        left.setPadding(new Insets(12));

        category.setEditable(true);
        category.getItems().addAll("Conférence", "Atelier", "Culture", "Concours", "Sport", "Autre");
        category.setValue("Conférence");
        title.setPromptText("Titre");
        location.setPromptText("Lieu");
        description.setPromptText("Description");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        hour.setEditable(true);
        minute.setEditable(true);
        capacity.setEditable(true);
        hour.setPrefWidth(70);
        minute.setPrefWidth(70);
        capacity.setPrefWidth(110);
        formTitle.getStyleClass().add("h2");

        createBtn.getStyleClass().add("primary");
        createBtn.setOnAction(e -> create());
        saveBtn.getStyleClass().add("primary");
        saveBtn.setOnAction(e -> save());
        publishBtn.getStyleClass().add("success");
        publishBtn.setOnAction(e -> togglePublish());
        cancelEventBtn.getStyleClass().add("danger");
        cancelEventBtn.setOnAction(e -> cancelEvent());

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.addRow(0, new Label("Titre"), title);
        g.addRow(1, new Label("Catégorie"), category);
        g.addRow(2, new Label("Lieu"), location);
        g.addRow(3, new Label("Date"), date);
        g.addRow(4, new Label("Heure"), new HBox(6, hour, new Label("h"), minute));
        g.addRow(5, new Label("Capacité"), capacity);
        g.addRow(6, new Label("Description"), description);
        ColumnConstraints c0 = new ColumnConstraints(80);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c0, c1);
        title.setMaxWidth(Double.MAX_VALUE);
        location.setMaxWidth(Double.MAX_VALUE);
        category.setMaxWidth(Double.MAX_VALUE);
        date.setMaxWidth(Double.MAX_VALUE);

        FlowPane buttons = new FlowPane(8, 8, createBtn, saveBtn, publishBtn, cancelEventBtn);
        VBox form = new VBox(12, formTitle, g, buttons);
        form.getStyleClass().add("card");
        VBox right = new VBox(form);
        right.setPadding(new Insets(12));

        SplitPane sp = new SplitPane(left, right);
        sp.setDividerPositions(0.52);
        load(null);
        return sp;
    }

    private void load(EventDTO e) {
        boolean isNew = e == null;
        formTitle.setText(isNew ? "Nouvel événement" : "Événement #" + e.id());
        createBtn.setDisable(!isNew);
        saveBtn.setDisable(isNew || e.status() == EventStatus.CANCELLED);
        publishBtn.setDisable(isNew || e.status() == EventStatus.CANCELLED);
        cancelEventBtn.setDisable(isNew || e.status() == EventStatus.CANCELLED);
        if (isNew) {
            publishBtn.setText("Publier");
            title.clear(); location.clear(); description.clear();
            category.setValue("Conférence");
            date.setValue(LocalDate.now().plusDays(7));
            hour.getValueFactory().setValue(18);
            minute.getValueFactory().setValue(0);
            capacity.getValueFactory().setValue(50);
            return;
        }
        publishBtn.setText(e.status() == EventStatus.PUBLISHED ? "Mettre en brouillon" : "Publier");
        title.setText(e.title());
        category.setValue(e.category());
        location.setText(e.location());
        description.setText(e.description());
        date.setValue(e.startsAt().toLocalDate());
        hour.getValueFactory().setValue(e.startsAt().getHour());
        minute.getValueFactory().setValue(e.startsAt().getMinute() / 5 * 5);
        capacity.getValueFactory().setValue(e.capacity());
    }

    private Optional<EventDTO> read(long id, EventStatus status) {
        try {
            commitSpinners();
            if (date.getValue() == null) throw new IllegalArgumentException("Date obligatoire.");
            LocalDateTime when = date.getValue().atTime(hour.getValue(), minute.getValue());
            String cat = category.getEditor().getText() == null || category.getEditor().getText().isBlank()
                    ? category.getValue() : category.getEditor().getText();
            return Optional.of(new EventDTO(id, title.getText(), description.getText(), cat, location.getText(),
                    when, capacity.getValue(), 0, status));
        } catch (RuntimeException ex) {
            main.banner().error("Formulaire invalide : " + (ex.getMessage() == null ? "verifiez les champs" : ex.getMessage()));
            return Optional.empty();
        }
    }

    private void commitSpinners() {
        for (Spinner<Integer> s : List.of(hour, minute, capacity)) {
            String text = s.getEditor().getText();
            try {
                s.getValueFactory().setValue(Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) { }
        }
    }

    private void create() {
        read(0, EventStatus.PUBLISHED).ifPresent(ev ->
                Async.run(() -> backend.call(s -> s.createEvent(backend.token(), ev)), created -> {
                    main.banner().ok("Événement créé : " + created.title() + " (" + created.capacity() + " places)");
                    main.refreshAll();
                    load(null);
                }, main::fail));
    }

    private void save() {
        EventDTO cur = table.getSelectionModel().getSelectedItem();
        if (cur == null) return;
        read(cur.id(), cur.status()).ifPresent(ev ->
                Async.run(() -> backend.call(s -> s.updateEvent(backend.token(), ev)), u -> {
                    main.banner().ok("Événement modifié.");
                    main.refreshAll();
                }, main::fail));
    }

    private void togglePublish() {
        EventDTO cur = table.getSelectionModel().getSelectedItem();
        if (cur == null) return;
        EventStatus target = cur.status() == EventStatus.PUBLISHED ? EventStatus.DRAFT : EventStatus.PUBLISHED;
        Async.run(() -> backend.call(s -> s.setEventStatus(backend.token(), cur.id(), target)), u -> {
            main.banner().ok("Événement " + Fmt.eventStatus(u.status()).toLowerCase() + ".");
            main.refreshAll();
        }, main::fail);
    }

    private void cancelEvent() {
        EventDTO cur = table.getSelectionModel().getSelectedItem();
        if (cur == null) return;
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                "Annuler \"" + cur.title() + "\" ? Toutes les réservations seront annulees et les participants notifies.",
                ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Annulation de l'événement");
        Optional<ButtonType> r = a.showAndWait();
        if (r.isEmpty() || r.get() != ButtonType.YES) return;
        Async.run(() -> backend.call(s -> s.setEventStatus(backend.token(), cur.id(), EventStatus.CANCELLED)), u -> {
            main.banner().info("Événement annulé ; participants notifies.");
            main.refreshAll();
        }, main::fail);
    }

    // =========================================================== participants
    @SuppressWarnings("unchecked")
    private VBox buildParticipants() {
        eventPicker.setPromptText("Choisir un événement");
        eventPicker.setPrefWidth(420);
        eventPicker.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(EventDTO e) { return e == null ? "" : e.title() + "  (" + e.reserved() + "/" + e.capacity() + ")"; }
            @Override public EventDTO fromString(String s) { return null; }
        });
        eventPicker.valueProperty().addListener((o, a, e) -> loadParticipants(e));

        TableView<ReservationDTO> tr = new TableView<>(participants);
        TableColumn<ReservationDTO, String> c1 = new TableColumn<>("Référence");
        c1.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().reference()));
        TableColumn<ReservationDTO, String> c2 = new TableColumn<>("Participant");
        c2.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().userName()));
        TableColumn<ReservationDTO, String> c3 = new TableColumn<>("Statut");
        c3.setCellValueFactory(c -> new SimpleStringProperty(Fmt.reservationStatus(c.getValue().status())));
        TableColumn<ReservationDTO, String> c4 = new TableColumn<>("Date");
        c4.setCellValueFactory(c -> new SimpleStringProperty(Fmt.date(c.getValue().createdAt())));
        tr.getColumns().addAll(c1, c2, c3, c4);
        tr.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tr.setPlaceholder(new Label("Aucune réservation."));

        TableView<WaitlistDTO> tw = new TableView<>(waiting);
        TableColumn<WaitlistDTO, String> w1 = new TableColumn<>("Position");
        w1.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().position() > 0 ? "#" + c.getValue().position() : "-"));
        TableColumn<WaitlistDTO, String> w2 = new TableColumn<>("Statut");
        w2.setCellValueFactory(c -> new SimpleStringProperty(Fmt.waitStatus(c.getValue().status())));
        TableColumn<WaitlistDTO, String> w3 = new TableColumn<>("Offre jusqu'à");
        w3.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().offerExpiresAt() == null ? "" : c.getValue().offerExpiresAt().format(Fmt.TIME)));
        tw.getColumns().addAll(w1, w2, w3);
        tw.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tw.setPlaceholder(new Label("Liste d'attente vide."));

        Label l1 = new Label("Réservations");
        l1.getStyleClass().add("h2");
        Label l2 = new Label("Liste d'attente (FIFO)");
        l2.getStyleClass().add("h2");
        VBox a = new VBox(8, l1, tr);
        VBox b = new VBox(8, l2, tw);
        VBox.setVgrow(tr, Priority.ALWAYS);
        VBox.setVgrow(tw, Priority.ALWAYS);
        SplitPane sp = new SplitPane(a, b);
        sp.setDividerPositions(0.6);
        VBox.setVgrow(sp, Priority.ALWAYS);
        VBox box = new VBox(10, eventPicker, sp);
        box.setPadding(new Insets(12));
        return box;
    }

    private void loadParticipants(EventDTO e) {
        if (e == null) { participants.clear(); waiting.clear(); return; }
        Async.run(() -> new Object[] {
                backend.call(s -> s.eventReservations(backend.token(), e.id())),
                backend.call(s -> s.eventWaitlist(backend.token(), e.id()))
        }, r -> {
            @SuppressWarnings("unchecked") List<ReservationDTO> p = (List<ReservationDTO>) r[0];
            @SuppressWarnings("unchecked") List<WaitlistDTO> w = (List<WaitlistDTO>) r[1];
            participants.setAll(p);
            waiting.setAll(w);
        }, main::fail);
    }

    // ============================================================ statistiques
    @SuppressWarnings("unchecked")
    private VBox buildStats() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis(0, 100, 20);
        y.setLabel("Taux de remplissage (%)");
        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setTitle("Fréquentation par événement");
        chart.getData().add(fillSeries);
        chart.setPrefHeight(260);

        TableView<EventStat> t = new TableView<>(statRows);
        TableColumn<EventStat, String> c1 = new TableColumn<>("Événement (les plus demandes en premier)");
        c1.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));
        c1.setPrefWidth(300);
        TableColumn<EventStat, String> c2 = new TableColumn<>("Réservations");
        c2.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().totalReservations())));
        TableColumn<EventStat, String> c3 = new TableColumn<>("Annulees");
        c3.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().cancelled())));
        TableColumn<EventStat, String> c4 = new TableColumn<>("En attente");
        c4.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().waiting())));
        TableColumn<EventStat, String> c5 = new TableColumn<>("Remplissage");
        c5.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().reserved() + "/" + c.getValue().capacity() + "  (" + Math.round(c.getValue().fillRate() * 100) + " %)"));
        t.getColumns().addAll(c1, c2, c3, c4, c5);
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(t, Priority.ALWAYS);

        Button refresh = new Button("Actualiser");
        refresh.getStyleClass().add("ghost");
        refresh.setOnAction(e -> refreshStats());
        statCards.setAlignment(Pos.CENTER_LEFT);
        chart.setPrefHeight(200);
        x.setTickLabelRotation(0);
        SplitPane lower = new SplitPane(chart, t);
        lower.setDividerPositions(0.5);
        VBox.setVgrow(lower, Priority.ALWAYS);
        VBox box = new VBox(10, new HBox(12, statCards, refresh), lower);
        box.setPadding(new Insets(12));
        return box;
    }

    private static VBox card(String value, String label) {
        Label v = new Label(value);
        v.getStyleClass().add("stat-value");
        Label l = new Label(label);
        l.getStyleClass().add("muted");
        VBox b = new VBox(2, v, l);
        b.getStyleClass().add("stat-card");
        return b;
    }

    private void refreshStats() {
        Async.run(() -> backend.call(s -> s.stats(backend.token())), st -> {
            statCards.getChildren().setAll(
                    card(String.valueOf(st.publishedEvents()), "événements publiés"),
                    card(String.valueOf(st.activeReservations()), "réservations actives"),
                    card(String.valueOf(st.cancelledReservations()), "annulations"),
                    card(String.valueOf(st.waiting()), "en liste d'attente"),
                    card(Math.round(st.averageFillRate() * 100) + " %", "remplissage moyen"));
            statRows.setAll(st.perEvent());
            fillSeries.getData().clear();
            st.perEvent().stream().limit(8).forEach(es -> fillSeries.getData().add(
                    new XYChart.Data<>(es.title().length() > 11 ? es.title().substring(0, 10) + "." : es.title(),
                            Math.round(es.fillRate() * 100))));
        }, main::fail);
    }

    // ================================================================ donnees
    public void refresh() {
        EventDTO sel = table.getSelectionModel().getSelectedItem();
        EventDTO picked = eventPicker.getValue();
        Async.run(() -> backend.call(s -> s.adminListEvents(backend.token())), list -> {
            events.setAll(list);
            if (sel != null) list.stream().filter(e -> e.id() == sel.id()).findFirst()
                    .ifPresent(e -> table.getSelectionModel().select(e));
            if (picked != null) list.stream().filter(e -> e.id() == picked.id()).findFirst()
                    .ifPresent(e -> { eventPicker.setValue(e); loadParticipants(e); });
            refreshStats();
        }, main::fail);
    }

    /** Rafraichissement leger (annonce publique JMS) : liste + participants sans toucher au formulaire. */
    public void refreshQuiet() {
        refresh();
    }

    // ------------------------------------------------- pilotage (mode demonstration)
    public void fillAndCreate(String t, String cat, String loc, LocalDateTime when, int cap, String desc) {
        title.setText(t);
        category.setValue(cat);
        category.getEditor().setText(cat);
        location.setText(loc);
        date.setValue(when.toLocalDate());
        hour.getValueFactory().setValue(when.getHour());
        minute.getValueFactory().setValue(when.getMinute() / 5 * 5);
        capacity.getValueFactory().setValue(cap);
        capacity.getEditor().setText(String.valueOf(cap));
        description.setText(desc);
        createBtn.fire();
    }

    public void showSubTab(int index) { getSelectionModel().select(index); }

    public void selectByTitle(String t) {
        events.stream().filter(e -> e.title().equals(t)).findFirst().ifPresent(e -> {
            table.getSelectionModel().select(e);
            eventPicker.setValue(e);
        });
    }
}
