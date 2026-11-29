package com.eventmaster.client.net;

import com.eventmaster.common.service.EventService;

import java.util.List;

/** Parametres de connexion : --host=localhost --port=1099 --broker=tcp://localhost:61616 */
public record ClientConfig(String host, int port, String brokerUrl, boolean demo) {

    public static ClientConfig parse(List<String> args) {
        String host = "localhost";
        int port = EventService.DEFAULT_PORT;
        String broker = null;
        boolean demo = false;
        for (String a : args) {
            if (a.startsWith("--host=")) host = a.substring(7);
            else if (a.startsWith("--port=")) port = Integer.parseInt(a.substring(7));
            else if (a.startsWith("--broker=")) broker = a.substring(9);
            else if (a.equals("--demo")) demo = true;
        }
        if (broker == null) broker = "tcp://" + host + ":61616";
        return new ClientConfig(host, port, broker, demo);
    }
}
