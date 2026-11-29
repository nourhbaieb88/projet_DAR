package com.eventmaster.client.ui;

import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.ReservationDTO;
import com.eventmaster.common.dto.Enums.ReservationStatus;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Optional;

/** Mes reservations (historique complet) et annulation. */
public class ReservationsTab extends VBox {
    private final MainView main;
    private final Backend backend;
    private final TableView<ReservationDTO> table;
    private final Button cancel = new Button("Annuler la réservation");

    @SuppressWarnings("unchecked")
    public ReservationsTab(MainView main, Backend backend) {
        this.main = main;
        this.backend = backend;
        table = new TableView<>(main.reservations);

        TableColumn<ReservationDTO, String> cRef = new TableColumn<>("Référence");
        cRef.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().reference()));
        cRef.setPrefWidth(120);
        TableColumn<ReservationDTO, String> cEvent = new TableColumn<>("Événement");
        cEvent.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().eventTitle()));
        cEvent.setPrefWidth(320);
        TableColumn<ReservationDTO, String> cDate = new TableColumn<>("Réservée le");
        cDate.setCellValueFactory(c -> new SimpleStringProperty(Fmt.date(c.getValue().createdAt())));
        cDate.setPrefWidth(140);
        TableColumn<ReservationDTO, ReservationDTO> cState = new TableColumn<>("Statut");
        cState.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        cState.setPrefWidth(120);
        cState.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(ReservationDTO r, boolean empty) {
                super.updateItem(r, empty);
                if (empty || r == null) { setGraphic(null); return; }
                setGraphic(Fmt.badge(Fmt.reservationStatus(r.status()),
                        r.status() == ReservationStatus.CONFIRMED ? "ok" : "danger"));
            }
        });
        table.getColumns().addAll(cRef, cEvent, cDate, cState);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("Vous n'avez encore aucune réservation. Rendez-vous dans le catalogue."));
        VBox.setVgrow(table, Priority.ALWAYS);

        cancel.getStyleClass().add("danger");
        cancel.setDisable(true);
        cancel.setOnAction(e -> {
            ReservationDTO r = table.getSelectionModel().getSelectedItem();
            if (r != null) cancel(r, true);
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, r) ->
                cancel.setDisable(r == null || r.status() != ReservationStatus.CONFIRMED));
        main.reservations.addListener((javafx.collections.ListChangeListener<ReservationDTO>) c -> {
            ReservationDTO r = table.getSelectionModel().getSelectedItem();
            cancel.setDisable(r == null || r.status() != ReservationStatus.CONFIRMED);
        });

        Label title = new Label("Mes réservations");
        title.getStyleClass().add("h2");
        HBox bar = new HBox(10, title);
        setSpacing(10);
        setPadding(new Insets(14));
        getChildren().addAll(bar, table, cancel);
    }

    public void cancel(ReservationDTO r, boolean confirm) {
        if (confirm) {
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Annuler la réservation " + r.reference() + " pour \"" + r.eventTitle() + "\" ?",
                    ButtonType.YES, ButtonType.NO);
            a.setHeaderText("Confirmer l'annulation");
            Optional<ButtonType> res = a.showAndWait();
            if (res.isEmpty() || res.get() != ButtonType.YES) return;
        }
        cancel.setDisable(true);
        Async.run(() -> { backend.call(s -> { s.cancelReservation(backend.token(), r.id()); return null; }); return r; },
                done -> {
                    main.banner().ok("Réservation " + r.reference() + " annulée.");
                    main.refreshAll();
                }, err -> { main.fail(err); main.refreshAll(); });
    }

    /** Pilotage (demonstration) : annule la premiere reservation confirmee. */
    public void cancelFirstActive() {
        main.reservations.stream().filter(r -> r.status() == ReservationStatus.CONFIRMED).findFirst()
                .ifPresent(r -> { table.getSelectionModel().select(r); cancel(r, false); });
    }
}
