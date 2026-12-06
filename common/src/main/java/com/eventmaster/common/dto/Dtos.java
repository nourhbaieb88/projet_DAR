package com.eventmaster.common.dto;

import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.dto.Enums.ReservationStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/** DTO transmis par RMI : tous les types sont Serializable (records immuables). */
public final class Dtos {
    private Dtos() {}

    public record UserDTO(long id, String name, String email, String role) implements Serializable {
        public boolean isAdmin() { return "ADMIN".equals(role); }
    }

    public record SessionDTO(String token, UserDTO user) implements Serializable {}

    public record EventDTO(long id, String title, String description, String category, String location,
                           LocalDateTime startsAt, int capacity, int reserved, EventStatus status)
            implements Serializable {
        public int available() { return Math.max(0, capacity - reserved); }
        public boolean isFull() { return reserved >= capacity; }
    }

    public record ReservationDTO(long id, String reference, long userId, String userName, long eventId,
                                 String eventTitle, ReservationStatus status, LocalDateTime createdAt,
                                 LocalDateTime cancelledAt) implements Serializable {}

    public record WaitlistDTO(long id, long eventId, String eventTitle, int position, WaitStatus status,
                              LocalDateTime createdAt, LocalDateTime offerExpiresAt) implements Serializable {}

    public record NotificationDTO(long id, String msgId, String type, String title, String message,
                                  LocalDateTime createdAt, boolean read) implements Serializable {}

    public record EventStat(long eventId, String title, int capacity, int reserved, long totalReservations,
                            long cancelled, int waiting, double fillRate) implements Serializable {}

    public record StatsDTO(int events, int publishedEvents, long totalReservations, long activeReservations,
                           long cancelledReservations, int waiting, double averageFillRate,
                           List<EventStat> perEvent) implements Serializable {}

    /** Prevision meteo du jour de l'evenement, obtenue par l'API externe Open-Meteo (cote serveur). */
    public record WeatherDTO(String city, String date, double tempMin, double tempMax, int rainProbability,
                             String description, String source) implements Serializable {}
}
