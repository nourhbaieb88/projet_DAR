package com.eventmaster.common.service;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Interface distante RMI du serveur metier EventMaster.
 * Toutes les methodes protegees prennent le jeton de session obtenu par {@link #login}.
 * Les droits (USER / ADMIN) sont controles cote serveur.
 */
public interface EventService extends Remote {
    String BIND_NAME = "EventMasterService";
    int DEFAULT_PORT = 1099;

    String ping() throws RemoteException;

    // ---- Authentification ----
    UserDTO register(String name, String email, String password) throws RemoteException, BusinessException;
    SessionDTO login(String email, String password) throws RemoteException, BusinessException;
    void logout(String token) throws RemoteException;

    // ---- Catalogue (public) ----
    List<EventDTO> listEvents(String search, String category, String sort) throws RemoteException, BusinessException;
    EventDTO getEvent(long eventId) throws RemoteException, BusinessException;
    List<String> listCategories() throws RemoteException;

    /** Meteo prevue le jour de l'evenement (API externe Open-Meteo appelee par le serveur). */
    WeatherDTO weatherForecast(long eventId) throws RemoteException, BusinessException;

    // ---- Reservations ----
    ReservationDTO reserve(String token, long eventId) throws RemoteException, BusinessException;
    void cancelReservation(String token, long reservationId) throws RemoteException, BusinessException;
    List<ReservationDTO> myReservations(String token) throws RemoteException, BusinessException;

    // ---- Liste d'attente et offres ----
    WaitlistDTO joinWaitlist(String token, long eventId) throws RemoteException, BusinessException;
    void leaveWaitlist(String token, long entryId) throws RemoteException, BusinessException;
    List<WaitlistDTO> myWaitlist(String token) throws RemoteException, BusinessException;
    ReservationDTO acceptOffer(String token, long entryId) throws RemoteException, BusinessException;
    void declineOffer(String token, long entryId) throws RemoteException, BusinessException;

    // ---- Notifications ----
    List<NotificationDTO> myNotifications(String token) throws RemoteException, BusinessException;
    void markNotificationRead(String token, long notificationId) throws RemoteException, BusinessException;
    void markAllNotificationsRead(String token) throws RemoteException, BusinessException;

    // ---- Administration ----
    List<EventDTO> adminListEvents(String token) throws RemoteException, BusinessException;
    EventDTO createEvent(String token, EventDTO event) throws RemoteException, BusinessException;
    EventDTO updateEvent(String token, EventDTO event) throws RemoteException, BusinessException;
    EventDTO setEventStatus(String token, long eventId, EventStatus status) throws RemoteException, BusinessException;
    List<ReservationDTO> eventReservations(String token, long eventId) throws RemoteException, BusinessException;
    List<WaitlistDTO> eventWaitlist(String token, long eventId) throws RemoteException, BusinessException;
    StatsDTO stats(String token) throws RemoteException, BusinessException;
}
