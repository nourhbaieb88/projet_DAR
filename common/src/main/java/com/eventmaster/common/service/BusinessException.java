package com.eventmaster.common.service;

/**
 * Erreur metier renvoyee au client via RMI (checked, serialisable).
 * Le {@link #getCode()} permet au client de reagir (ex. EVENT_FULL -> proposer la liste d'attente).
 */
public class BusinessException extends Exception {
    private static final long serialVersionUID = 1L;

    public static final String EVENT_FULL = "EVENT_FULL";
    public static final String ALREADY_RESERVED = "ALREADY_RESERVED";
    public static final String ALREADY_CANCELLED = "ALREADY_CANCELLED";
    public static final String ALREADY_WAITING = "ALREADY_WAITING";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String UNAUTHENTICATED = "UNAUTHENTICATED";
    public static final String INVALID = "INVALID";
    public static final String OFFER_EXPIRED = "OFFER_EXPIRED";
    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";
    public static final String DB_ERROR = "DB_ERROR";

    private final String code;

    public BusinessException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() { return code; }
}
