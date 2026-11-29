package com.eventmaster.client.ui;

import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/** Bandeau de message non bloquant (info, succes, erreur, notification en direct JMS). */
public class Banner extends HBox {
    private final Label title = new Label();
    private final Label text = new Label();
    private final PauseTransition hide = new PauseTransition(Duration.seconds(9));

    public Banner() {
        getStyleClass().add("banner");
        title.getStyleClass().add("banner-title");
        text.setWrapText(true);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = new Button("x");
        close.getStyleClass().add("ghost");
        close.setOnAction(e -> dismiss());
        getChildren().addAll(title, text, spacer, close);
        setPadding(new Insets(8, 18, 8, 18));
        hide.setOnFinished(e -> dismiss());
        dismiss();
    }

    public void dismiss() {
        setVisible(false);
        setManaged(false);
    }

    private void show(String style, String t, String msg) {
        getStyleClass().removeAll("banner-info", "banner-ok", "banner-error", "banner-live");
        getStyleClass().add(style);
        title.setText(t);
        text.setText(msg);
        setVisible(true);
        setManaged(true);
        hide.playFromStart();
    }

    public void info(String msg) { show("banner-info", "", msg); }
    public void ok(String msg) { show("banner-ok", "", msg); }
    public void error(String msg) { show("banner-error", "Erreur : ", msg); }
    /** Notification recue en direct par JMS. */
    public void live(String title, String msg) { show("banner-live", "🔔 " + title + " - ", msg); }
}
