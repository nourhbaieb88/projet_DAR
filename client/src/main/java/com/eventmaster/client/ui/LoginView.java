package com.eventmaster.client.ui;

import com.eventmaster.client.ClientWindow;
import com.eventmaster.client.net.Async;
import com.eventmaster.client.net.Backend;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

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

        Label brand = new Label("EventMaster");
        brand.getStyleClass().add("brand");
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

        VBox card = new VBox(12, brand, tagline, subtitle, name, email, password, error, submit, toggle, guest);
        card.getStyleClass().add("card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMaxWidth(380);
        card.setPadding(new Insets(28));
        getChildren().add(card);
        setAlignment(Pos.CENTER);
        setMode(false);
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
