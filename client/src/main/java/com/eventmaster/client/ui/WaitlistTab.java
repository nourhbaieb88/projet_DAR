package com.eventmaster.client.ui;

import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.WaitlistDTO;
import com.eventmaster.common.dto.Enums.WaitStatus;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Liste d'attente : position FIFO, offres de place avec compte a rebours, acceptation / refus. */
public class WaitlistTab extends VBox {
    private final MainView main;
    private final Backend backend;
    private final TableView<WaitlistDTO> table;
    private final Button accept = new Button("Accepter l'offre");
    private final Button decline = new Button("Refuser l'offre");
    private final Button leave = new Button("Quitter la liste");
    private final Timeline ticker;

    @SuppressWarnings("unchecked")
    public WaitlistTab(MainView main, Backend backend) {
        this.main = main;
        this.backend = backend;
        table = new TableView<>(main.waitlist);

        TableColumn<WaitlistDTO, String> cEvent = new TableColumn<>("Événement");
        cEvent.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().eventTitle()));
        cEvent.setPrefWidth(300);
        TableColumn<WaitlistDTO, String> cPos = new TableColumn<>("Position");
        cPos.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().status() == WaitStatus.WAITING ? "#" + c.getValue().position() : "-"));
        cPos.setPrefWidth(80);
        TableColumn<WaitlistDTO, WaitlistDTO> cState = new TableColumn<>("Statut");
        cState.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        cState.setPrefWidth(140);
        cState.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(WaitlistDTO w, boolean empty) {
                super.updateItem(w, empty);
                if (empty || w == null) { setGraphic(null); return; }
                String kind = switch (w.status()) {
                    case OFFERED -> "warn";
                    case ACCEPTED -> "ok";
                    case WAITING -> "info";
                    default -> "danger";
                };
                setGraphic(Fmt.badge(Fmt.waitStatus(w.status()), kind));
            }
        });
        TableColumn<WaitlistDTO, String> cOffer = new TableColumn<>("Délai d'acceptation");
        cOffer.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().status() == WaitStatus.OFFERED
                        ? "jusqu'à " + c.getValue().offerExpiresAt().format(Fmt.TIME) + "  (" + Fmt.remaining(c.getValue().offerExpiresAt()) + ")"
                        : ""));
        cOffer.setPrefWidth(240);
        table.getColumns().addAll(cEvent, cPos, cState, cOffer);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("Aucune inscription en liste d'attente."));
        VBox.setVgrow(table, Priority.ALWAYS);

        accept.getStyleClass().add("success");
        decline.getStyleClass().add("ghost");
        leave.getStyleClass().add("ghost");
        accept.setOnAction(e -> sel(this::accept));
        decline.setOnAction(e -> sel(this::decline));
        leave.setOnAction(e -> sel(this::leave));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());
        main.waitlist.addListener((javafx.collections.ListChangeListener<WaitlistDTO>) c -> {
            // une offre vient d'arriver : on la selectionne pour que "Accepter" soit immediatement actif
            main.waitlist.stream().filter(w -> w.status() == WaitStatus.OFFERED).findFirst()
                    .ifPresent(w -> table.getSelectionModel().select(w));
            updateButtons();
        });
        updateButtons();

        // le compte a rebours se met a jour chaque seconde
        ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            if (main.waitlist.stream().anyMatch(w -> w.status() == WaitStatus.OFFERED)) {
                table.refresh();
                main.catalogue.updateDetail();
            }
        }));
        ticker.setCycleCount(Timeline.INDEFINITE);
        ticker.play();

        Label title = new Label("Ma liste d'attente et mes offres");
        title.getStyleClass().add("h2");
        Label hint = new Label("Quand une place se libère, la première personne en attente recoit une offre "
                + "avec un délai. Sans reponse, l'offre passe à la personne suivante.");
        hint.getStyleClass().add("muted");
        hint.setWrapText(true);
        setSpacing(10);
        setPadding(new Insets(14));
        getChildren().addAll(title, hint, table, new HBox(10, accept, decline, leave));
    }

    public void stop() { ticker.stop(); }

    private void sel(java.util.function.Consumer<WaitlistDTO> action) {
        WaitlistDTO w = table.getSelectionModel().getSelectedItem();
        if (w != null) action.accept(w);
    }

    private void updateButtons() {
        WaitlistDTO w = table.getSelectionModel().getSelectedItem();
        boolean offered = w != null && w.status() == WaitStatus.OFFERED;
        accept.setDisable(!offered);
        decline.setDisable(!offered);
        leave.setDisable(w == null || w.status() != WaitStatus.WAITING);
    }

    public void accept(WaitlistDTO w) {
        Async.run(() -> backend.call(s -> s.acceptOffer(backend.token(), w.id())), r -> {
            main.banner().ok("Offre acceptée : réservation " + r.reference() + " confirmée.");
            main.refreshAll();
        }, err -> { main.fail(err); main.refreshAll(); });
    }

    private void decline(WaitlistDTO w) {
        Async.run(() -> backend.call(s -> { s.declineOffer(backend.token(), w.id()); return null; }), r -> {
            main.banner().info("Offre refusée : la place est proposée à la personne suivante.");
            main.refreshAll();
        }, err -> { main.fail(err); main.refreshAll(); });
    }

    private void leave(WaitlistDTO w) {
        Async.run(() -> backend.call(s -> { s.leaveWaitlist(backend.token(), w.id()); return null; }), r -> {
            main.banner().info("Vous avez quitte la liste d'attente.");
            main.refreshAll();
        }, err -> { main.fail(err); main.refreshAll(); });
    }

    /** Pilotage (demonstration) : accepte la premiere offre en cours. */
    public void acceptFirstOffer() {
        main.waitlist.stream().filter(w -> w.status() == WaitStatus.OFFERED).findFirst()
                .ifPresent(w -> { table.getSelectionModel().select(w); accept(w); });
    }
}
