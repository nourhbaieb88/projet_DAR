package com.eventmaster.client;

import com.eventmaster.client.net.Backend;
import com.eventmaster.client.net.ClientConfig;
import com.eventmaster.client.ui.LoginView;
import com.eventmaster.client.ui.MainView;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Une fenetre client (un utilisateur). Plusieurs fenetres = plusieurs clients simultanes. */
public class ClientWindow {
    private final Stage stage;
    private final ClientConfig config;
    private Backend backend;
    private LoginView login;
    private MainView main;

    public ClientWindow(Stage stage, ClientConfig config) {
        this.stage = stage;
        this.config = config;
        this.backend = new Backend(config);
        stage.setTitle("EventMaster");
        stage.setOnCloseRequest(e -> backend.logout());
    }

    public Stage stage() { return stage; }
    public LoginView login() { return login; }
    public MainView main() { return main; }
    public Backend backend() { return backend; }

    private void setRoot(javafx.scene.Parent root, double w, double h) {
        Scene scene = stage.getScene();
        if (scene == null) {
            scene = new Scene(root, w, h);
            scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
            com.eventmaster.client.ui.Motion.install(scene);
            stage.setScene(scene);
        } else {
            scene.setRoot(root);
        }
        // fenetres reduites (ex. 4 clients cote a cote) : style compact
        if (config.demo() || scene.getWidth() < 1000) root.getStyleClass().add("compact");
    }

    public void showLogin() {
        if (main != null) { main.dispose(); main = null; }
        backend.logout();
        backend = new Backend(config);
        login = new LoginView(this, backend);
        stage.setTitle("EventMaster - Connexion");
        setRoot(login, stage.getScene() == null ? 1100 : stage.getScene().getWidth(),
                stage.getScene() == null ? 720 : stage.getScene().getHeight());
        stage.show();
    }

    public void showMain() {
        main = new MainView(this, backend);
        String who = backend.isLoggedIn() ? backend.session().user().name()
                + (backend.isAdmin() ? " (admin)" : "") : "visiteur";
        stage.setTitle("EventMaster - " + who);
        setRoot(main, stage.getScene() == null ? 1100 : stage.getScene().getWidth(),
                stage.getScene() == null ? 720 : stage.getScene().getHeight());
        stage.show();
        main.start();
    }
}
