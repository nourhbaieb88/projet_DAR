package com.eventmaster.client.ui;

import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.dto.Enums.ReservationStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;
import javafx.scene.control.Label;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Formatage et libelles francais. */
public final class Fmt {
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    public static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Fmt() {}

    public static String date(LocalDateTime d) { return d == null ? "" : d.format(DATE_TIME); }

    public static String eventStatus(EventStatus s) {
        return switch (s) { case DRAFT -> "Brouillon"; case PUBLISHED -> "Publié"; case CANCELLED -> "Annulé"; };
    }

    public static String reservationStatus(ReservationStatus s) {
        return s == ReservationStatus.CONFIRMED ? "Confirmée" : "Annulée";
    }

    public static String waitStatus(WaitStatus s) {
        return switch (s) {
            case WAITING -> "En attente";
            case OFFERED -> "Offre en cours";
            case ACCEPTED -> "Acceptée";
            case DECLINED -> "Refusée";
            case EXPIRED -> "Expirée";
            case LEFT -> "Quittée";
        };
    }

    /** Disponibilite lisible d'un evenement. */
    public static String availability(EventDTO e) {
        if (e.status() == EventStatus.CANCELLED) return "Annulé";
        if (e.status() == EventStatus.DRAFT) return "Brouillon";
        return e.isFull() ? "Complet" : e.available() + " place(s)";
    }

    public static String remaining(LocalDateTime expires) {
        if (expires == null) return "";
        long s = Duration.between(LocalDateTime.now(), expires).getSeconds();
        if (s <= 0) return "expirée";
        return String.format("%d:%02d restant", s / 60, s % 60);
    }

    public static Label badge(String text, String kind) {
        Label l = new Label(text);
        l.getStyleClass().addAll("badge", "badge-" + kind);
        return l;
    }
}
