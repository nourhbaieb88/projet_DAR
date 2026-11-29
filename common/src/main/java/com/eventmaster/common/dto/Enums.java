package com.eventmaster.common.dto;

/** Constantes d'etat partagees entre client et serveur (serialisables par RMI). */
public final class Enums {
    private Enums() {}

    public enum EventStatus { DRAFT, PUBLISHED, CANCELLED }

    public enum ReservationStatus { CONFIRMED, CANCELLED }

    /** WAITING -> OFFERED -> ACCEPTED | DECLINED | EXPIRED ; WAITING -> LEFT. */
    public enum WaitStatus { WAITING, OFFERED, ACCEPTED, DECLINED, EXPIRED, LEFT }
}
