package com.eventmaster.client;

import com.eventmaster.client.net.ClientConfig;
import javafx.application.Application;
import javafx.stage.Stage;

/** Application JavaFX EventMaster. Lancer plusieurs instances pour simuler plusieurs utilisateurs. */
public class ClientApp extends Application {
    @Override
    public void start(Stage stage) {
        ClientConfig config = ClientConfig.parse(getParameters().getRaw());
        if (config.demo()) {
            new com.eventmaster.client.demo.DemoRunner(config).run(stage);
            return;
        }
        stage.setWidth(1100);
        stage.setHeight(720);
        new ClientWindow(stage, config).showLogin();
    }

    public static void main(String[] args) { launch(args); }
}
