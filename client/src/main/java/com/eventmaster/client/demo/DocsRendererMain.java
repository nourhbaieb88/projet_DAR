package com.eventmaster.client.demo;

import javafx.application.Application;

/**
 * Genere les diapositives de la video et le schema d'architecture (PNG 1920x1080).
 * Usage : java -cp eventmaster-client.jar com.eventmaster.client.demo.DocsRendererMain OUT_DIR [server.log] [tests.txt]
 */
public final class DocsRendererMain {
    public static void main(String[] args) {
        Application.launch(DocsRenderer.class, args);
    }

    private DocsRendererMain() {}
}
