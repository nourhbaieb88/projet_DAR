package com.eventmaster.client.ui;

import com.eventmaster.client.ClientWindow;
import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import javafx.animation.Animation;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.layout.VBox;
import java.util.ArrayList;
import java.util.List;

/** Ecran de connexion / inscription (le mot de passe n'est jamais affiche). */
public class LoginView extends StackPane {
    private final ClientWindow window;
    private final Backend backend;
    private final TextField name = new TextField();
    private final TextField email = new TextField();
    private final PasswordField password = new PasswordField();
    private final Label error = new Label();
    private final Label subtitle = new Label();
    private final Button submit = new Button();
    private final Button toggle = new Button();
    private boolean registerMode;

    public LoginView(ClientWindow window, Backend backend) {
        this.window = window;
        this.backend = backend;

        Label logo = new Label("E");
        logo.getStyleClass().add("logo");
        Label brand = new Label("EventMaster");
        brand.getStyleClass().add("brand");
        HBox brandRow = new HBox(12, logo, brand);
        brandRow.setAlignment(Pos.CENTER_LEFT);
        Label tagline = new Label("Réservation intelligente d'événements");
        tagline.getStyleClass().add("muted");
        subtitle.getStyleClass().add("h2");

        name.setPromptText("Nom complet");
        email.setPromptText("Adresse e-mail");
        password.setPromptText("Mot de passe");
        error.setWrapText(true);
        error.setStyle("-fx-text-fill: #dc2626;");
        error.setMaxWidth(320);

        submit.getStyleClass().add("primary");
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        submit.setOnAction(e -> submit());

        toggle.getStyleClass().add("link-button");
        toggle.setOnAction(e -> setMode(!registerMode));

        Button guest = new Button("Continuer en visiteur (catalogue seul)");
        guest.getStyleClass().add("ghost");
        guest.setMaxWidth(Double.MAX_VALUE);
        guest.setOnAction(e -> window.showMain());

        VBox card = new VBox(12, brandRow, tagline, subtitle, name, email, password, error, submit, toggle, guest);
        card.getStyleClass().add("card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMaxWidth(380);
        card.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        card.setPadding(new Insets(30));
        card.getStyleClass().add("login-card");

        // decor : bulles translucides qui flottent lentement derriere la carte
        Pane bubbles = new Pane();
        bubbles.setMouseTransparent(true);
        double[][] spec = {{0.12, 0.2, 150, 38, 26, 9}, {0.82, 0.25, 110, -30, 34, 11}, {0.70, 0.78, 190, 26, -30, 13},
                {0.18, 0.80, 90, -22, -28, 8}, {0.50, 0.08, 60, 20, 24, 7}};
        List<Animation> loops = new ArrayList<>();
        for (double[] s : spec) {
            Circle c = new Circle(s[2] / 2, Color.web("#ffffff", 0.16));
            c.centerXProperty().bind(widthProperty().multiply(s[0]));
            c.centerYProperty().bind(heightProperty().multiply(s[1]));
            bubbles.getChildren().add(c);
            loops.add(Motion.floatLoop(c, s[3], s[4], s[5]));
        }
        // les animations infinies s'arretent quand l'ecran quitte la scene
        sceneProperty().addListener((o, a, b) -> { if (b == null) loops.forEach(Animation::stop); });

        getStyleClass().add("login-root");
        getChildren().addAll(bubbles, card);
        setAlignment(Pos.CENTER);
        setMode(false);
        Motion.fadeIn(card, 550, 28);
    }

    private void setMode(boolean register) {
        registerMode = register;
        name.setVisible(register);
        name.setManaged(register);
        subtitle.setText(register ? "Créer un compte" : "Connexion");
        submit.setText(register ? "Créer mon compte" : "Se connecter");
        toggle.setText(register ? "J'ai déjà un compte" : "Pas de compte ? S'inscrire");
        error.setText("");
    }

    private void submit() {
        String mail = email.getText().trim();
        String pwd = password.getText();
        String nm = name.getText().trim();
        error.setText("");
        submit.setDisable(true);
        boolean reg = registerMode;
        Async.run(() -> {
            if (reg) backend.call(s -> s.register(nm, mail, pwd));
            return backend.login(mail, pwd);
        }, session -> {
            submit.setDisable(false);
            window.showMain();
        }, err -> {
            submit.setDisable(false);
            error.setText(Backend.describe(err));
        });
    }

    /** Utilise par le mode demonstration : remplit le formulaire et valide. */
    public void autoLogin(String mail, String pwd) {
        setMode(false);
        email.setText(mail);
        password.setText(pwd);
        submit.fire();
    }
}
