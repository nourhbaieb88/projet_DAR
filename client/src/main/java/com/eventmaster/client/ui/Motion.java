package com.eventmaster.client.ui;

import javafx.animation.*;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ProgressBar;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

/** Petites animations reutilisables (apparition, survol, barre de progression, pulsation, flottement). */
public final class Motion {
    private Motion() {}

    /** Apparition en fondu avec un leger glissement vertical (dy &gt; 0 : monte depuis le bas). */
    public static void fadeIn(Node n, double ms, double dy) {
        if (n == null) return;
        n.setOpacity(0);
        n.setTranslateY(dy);
        FadeTransition f = new FadeTransition(Duration.millis(ms), n);
        f.setToValue(1);
        TranslateTransition t = new TranslateTransition(Duration.millis(ms), n);
        t.setToY(0);
        t.setInterpolator(Interpolator.EASE_OUT);
        new ParallelTransition(f, t).play();
    }

    /** Survol des boutons : leger agrandissement + remontee (un seul filtre sur la scene couvre tous les boutons, meme futurs). */
    public static void install(Scene scene) {
        scene.addEventFilter(MouseEvent.MOUSE_ENTERED_TARGET, e -> hover(e.getTarget(), true));
        scene.addEventFilter(MouseEvent.MOUSE_EXITED_TARGET, e -> hover(e.getTarget(), false));
    }

    private static void hover(Object target, boolean in) {
        if (!(target instanceof Button b) || b.getStyleClass().contains("link-button") || b.isDisabled()) return;
        if (!in && b.getScaleX() == 1.0) return;
        Object old = b.getProperties().get("em-hover");
        if (old instanceof Animation a) a.stop();
        double s = in ? 1.04 : 1.0;
        ScaleTransition st = new ScaleTransition(Duration.millis(140), b);
        st.setToX(s);
        st.setToY(s);
        TranslateTransition tt = new TranslateTransition(Duration.millis(140), b);
        tt.setToY(in ? -1.5 : 0);
        ParallelTransition p = new ParallelTransition(st, tt);
        b.getProperties().put("em-hover", p);
        p.play();
    }

    /** Fait glisser une ProgressBar vers sa nouvelle valeur au lieu de sauter. */
    public static void animateProgress(ProgressBar bar, double target) {
        double from = bar.getProgress() < 0 ? 0 : bar.getProgress();
        Object old = bar.getProperties().get("em-progress");
        if (old instanceof Animation a) a.stop();
        Timeline tl = new Timeline(new KeyFrame(Duration.millis(450),
                new KeyValue(bar.progressProperty(), target, Interpolator.EASE_BOTH)));
        bar.setProgress(from);
        bar.getProperties().put("em-progress", tl);
        tl.play();
    }

    /** Pulsation continue (attire l'oeil : offre en direct, nouvelle notification). */
    public static Animation pulse(Node n, double scale, double seconds) {
        ScaleTransition st = new ScaleTransition(Duration.seconds(seconds), n);
        st.setToX(scale);
        st.setToY(scale);
        st.setAutoReverse(true);
        st.setCycleCount(Animation.INDEFINITE);
        st.setInterpolator(Interpolator.EASE_BOTH);
        st.play();
        return st;
    }

    /** Impulsion courte (rebond) jouee une fois. */
    public static void pop(Node n) {
        ScaleTransition st = new ScaleTransition(Duration.millis(260), n);
        st.setFromX(1);
        st.setFromY(1);
        st.setToX(1.35);
        st.setToY(1.35);
        st.setAutoReverse(true);
        st.setCycleCount(2);
        st.setInterpolator(Interpolator.EASE_OUT);
        st.play();
    }

    /** Flottement lent et perpetuel (decor de l'ecran de connexion). */
    public static Animation floatLoop(Node n, double dx, double dy, double seconds) {
        TranslateTransition t = new TranslateTransition(Duration.seconds(seconds), n);
        t.setByX(dx);
        t.setByY(dy);
        t.setAutoReverse(true);
        t.setCycleCount(Animation.INDEFINITE);
        t.setInterpolator(Interpolator.EASE_BOTH);
        t.play();
        return t;
    }
}
