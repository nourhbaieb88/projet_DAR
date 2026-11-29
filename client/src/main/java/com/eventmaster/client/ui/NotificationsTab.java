package com.eventmaster.client.ui;

import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import com.eventmaster.common.dto.Dtos.NotificationDTO;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Centre de notifications : historique persistant (en base) + arrivees en direct via JMS. */
public class NotificationsTab extends VBox {
    public NotificationsTab(MainView main, Backend backend) {
        ListView<NotificationDTO> list = new ListView<>(main.notifications);
        list.setPlaceholder(new Label("Aucune notification pour le moment."));
        list.setCellFactory(l -> new ListCell<>() {
            @Override protected void updateItem(NotificationDTO n, boolean empty) {
                super.updateItem(n, empty);
                getStyleClass().remove("notif-unread");
                if (empty || n == null) { setGraphic(null); setText(null); return; }
                Label title = new Label(n.title());
                title.setStyle("-fx-font-weight: bold;");
                Label time = new Label(Fmt.date(n.createdAt()));
                time.getStyleClass().add("muted");
                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                Label msg = new Label(n.message());
                msg.setWrapText(true);
                msg.setMaxWidth(800);
                VBox box = new VBox(2, new HBox(8, n.read() ? new Label(" ") : Fmt.badge("NOUVEAU", "info"), title, sp, time), msg);
                box.getStyleClass().add("notif-cell");
                setGraphic(box);
                if (!n.read()) getStyleClass().add("notif-unread");
            }
        });
        list.setOnMouseClicked(e -> {
            NotificationDTO n = list.getSelectionModel().getSelectedItem();
            if (n != null && !n.read()) {
                Async.run(() -> backend.call(s -> { s.markNotificationRead(backend.token(), n.id()); return null; }),
                        r -> main.refreshMine(), main::fail);
            }
        });
        VBox.setVgrow(list, Priority.ALWAYS);

        Button markAll = new Button("Tout marquer comme lu");
        markAll.getStyleClass().add("ghost");
        markAll.setOnAction(e -> Async.run(() -> backend.call(s -> { s.markAllNotificationsRead(backend.token()); return null; }),
                r -> main.refreshMine(), main::fail));
        Label title = new Label("Centre de notifications");
        title.getStyleClass().add("h2");
        Label hint = new Label("Les notifications arrivent en direct (JMS) sans rafraîchir l'écran ; "
                + "l'historique est conservé en base et retrouvé après reconnexion.");
        hint.getStyleClass().add("muted");
        hint.setWrapText(true);
        setSpacing(10);
        setPadding(new Insets(14));
        getChildren().addAll(title, hint, list, markAll);
    }
}
