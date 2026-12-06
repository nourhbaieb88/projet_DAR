package com.eventmaster.client.ui;

import javafx.animation.*;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.util.Duration;

/**
 * Notifications FLOTTANTES (toasts) empilees en haut a droite : glissement + fondu a l'apparition, barre de temps,
 * pause au survol, fermeture au clic. Meme API que l'ancien bandeau (info / ok / error / live), utilisee par tous les ecrans.
 * La notification JMS en direct (offre de place) pulse pour attirer l'attention.
 */
public class Banner extends VBox {
    private static final int MAX = 4;
    private static final String BELL = "M12 2 C8 2 6 5 6 8 L6 12 L4 16 L20 16 L18 12 L18 8 C18 5 16 2 12 2 Z "
            + "M10 18 C10 19.5 11 21 12 21 C13 21 14 19.5 14 18 Z";

    public Banner() {
        setSpacing(10);
        setAlignment(Pos.TOP_RIGHT);
        setPadding(new Insets(14, 18, 0, 18));
        setPickOnBounds(false);            // les zones vides laissent passer les clics vers l'interface
        setMaxWidth(400);
        setMaxHeight(Region.USE_PREF_SIZE);
    }

    public void dismiss() { new java.util.ArrayList<>(getChildren()).forEach(n -> remove(n, false)); }

    public void info(String msg) { show("info", "", msg, 5); }
    public void ok(String msg) { show("ok", "", msg, 5); }
    public void error(String msg) { show("error", "Erreur", msg, 8); }
    /** Notification recue en direct par JMS. */
    public void live(String title, String msg) { show("live", title, msg, 10); }

    private void show(String kind, String title, String msg, double seconds) {
        // meme message deja affiche : on le remplace au lieu de l'empiler
        for (Node n : new java.util.ArrayList<>(getChildren())) {
            if (msg.equals(n.getProperties().get("msg"))) remove(n, false);
        }
        while (getChildren().size() >= MAX) remove(getChildren().get(0), false);

        Node icon = icon(kind);
        Label t = new Label(title);
        t.getStyleClass().add("toast-title");
        Label m = new Label(msg);
        m.getStyleClass().add("toast-text");
        m.setWrapText(true);
        VBox texts = new VBox(2);
        if (!title.isBlank()) texts.getChildren().add(t);
        texts.getChildren().add(m);
        HBox.setHgrow(texts, Priority.ALWAYS);
        Button close = new Button("×");
        close.getStyleClass().add("toast-close");
        close.setMinWidth(Region.USE_PREF_SIZE);
        close.setMinHeight(Region.USE_PREF_SIZE);
        HBox row = new HBox(12, icon, texts, close);
        row.setAlignment(Pos.CENTER_LEFT);

        Region bar = new Region();
        bar.getStyleClass().addAll("toast-bar", "toast-bar-" + kind);
        bar.setPrefHeight(3);
        bar.setMaxHeight(3);
        StackPane barBox = new StackPane(bar);
        barBox.setAlignment(Pos.CENTER_LEFT);
        VBox card = new VBox(8, row, barBox);
        card.getStyleClass().addAll("toast", "toast-" + kind);
        card.setPrefWidth(360);
        card.setMaxWidth(360);
        card.getProperties().put("msg", msg);

        DoubleProperty left = new SimpleDoubleProperty(1);                 // temps restant : 1 -> 0
        bar.maxWidthProperty().bind(barBox.widthProperty().multiply(left));
        Timeline life = new Timeline(new KeyFrame(Duration.seconds(seconds), new KeyValue(left, 0.0, Interpolator.LINEAR)));
        life.setOnFinished(e -> remove(card, true));
        card.setOnMouseEntered(e -> life.pause());
        card.setOnMouseExited(e -> life.play());
        close.setOnAction(e -> remove(card, true));
        card.getProperties().put("life", life);
        if ("live".equals(kind)) card.getProperties().put("pulse", Motion.pulse(icon, 1.18, 0.7));

        getChildren().add(card);
        card.setOpacity(0);
        card.setTranslateX(60);
        FadeTransition f = new FadeTransition(Duration.millis(280), card);
        f.setToValue(1);
        TranslateTransition tr = new TranslateTransition(Duration.millis(320), card);
        tr.setToX(0);
        tr.setInterpolator(Interpolator.EASE_OUT);
        new ParallelTransition(f, tr).play();
        life.play();
    }

    private void remove(Node card, boolean animated) {
        if (!getChildren().contains(card)) return;
        if (card.getProperties().get("life") instanceof Animation a) a.stop();
        if (card.getProperties().get("pulse") instanceof Animation a) a.stop();
        if (!animated) { getChildren().remove(card); return; }
        FadeTransition f = new FadeTransition(Duration.millis(220), card);
        f.setToValue(0);
        TranslateTransition tr = new TranslateTransition(Duration.millis(220), card);
        tr.setToX(60);
        ParallelTransition p = new ParallelTransition(f, tr);
        p.setOnFinished(e -> getChildren().remove(card));
        p.play();
    }

    private static Node icon(String kind) {
        Color c = switch (kind) {
            case "ok" -> Color.web("#16a34a");
            case "error" -> Color.web("#dc2626");
            case "live" -> Color.web("#f59e0b");
            default -> Color.web("#4f46e5");
        };
        Circle disc = new Circle(16, c);
        Node glyph;
        switch (kind) {
            case "ok" -> {
                SVGPath p = new SVGPath();
                p.setContent("M-6 0 L-2 5 L6 -5");
                p.setFill(null);
                p.setStroke(Color.WHITE);
                p.setStrokeWidth(2.6);
                p.setStrokeLineCap(StrokeLineCap.ROUND);
                glyph = p;
            }
            case "live" -> {
                SVGPath p = new SVGPath();
                p.setContent(BELL);
                p.setFill(Color.WHITE);
                p.setScaleX(0.62);
                p.setScaleY(0.62);
                glyph = p;
            }
            default -> {
                Label l = new Label("error".equals(kind) ? "!" : "i");
                l.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 16px;");
                glyph = l;
            }
        }
        StackPane s = new StackPane(disc, glyph);
        s.setMinSize(32, 32);
        s.setMaxSize(32, 32);
        return s;
    }
}
