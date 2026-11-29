package com.eventmaster.client;

import javafx.application.Application;

/** Classe de lancement (necessaire pour le jar autonome : le main ne doit pas heriter d'Application). */
public final class Launcher {
    public static void main(String[] args) {
        Application.launch(ClientApp.class, args);
    }

    private Launcher() {}
}
