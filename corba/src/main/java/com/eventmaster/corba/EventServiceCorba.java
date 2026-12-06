package com.eventmaster.corba;

import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.common.service.EventService;
import com.eventmaster.corba.gen.*;

import java.rmi.RemoteException;

/**
 * Servant CORBA : delegue chaque appel a l'implementation metier {@link EventService} (la meme que celle
 * exposee en RMI) et traduit DTO <-> structures IDL, et {@link BusinessException} -> exception IDL BusinessError.
 * Aucune logique metier ici : RMI et CORBA partagent exactement les memes regles (transactions, roles, JMS).
 */
public class EventServiceCorba extends EventServicePOA {
    private final EventService svc;

    public EventServiceCorba(EventService svc) { this.svc = svc; }

    @FunctionalInterface private interface Call<T> { T run() throws Exception; }
    @FunctionalInterface private interface VoidCall { void run() throws Exception; }

    private static <T> T call(Call<T> c) throws BusinessError {
        try {
            return c.run();
        } catch (BusinessException e) {
            throw new BusinessError(e.getCode(), e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new BusinessError(BusinessException.INVALID, "Valeur invalide : " + e.getMessage());
        } catch (RemoteException e) {
            throw new BusinessError(BusinessException.DB_ERROR, "Erreur interne du serveur.");
        } catch (Exception e) {
            throw new BusinessError(BusinessException.DB_ERROR, "Erreur interne du serveur.");
        }
    }

    private static void run(VoidCall c) throws BusinessError { call(() -> { c.run(); return null; }); }

    @Override public String ping() { return call0(svc::ping); }

    private static String call0(Call<String> c) {
        try { return c.run(); } catch (Exception e) { return "error"; }
    }

    @Override public UserInfo register(String name, String email, String password) throws BusinessError {
        return call(() -> Mapper.user(svc.register(name, email, password)));
    }
    @Override public Session login(String email, String password) throws BusinessError {
        return call(() -> Mapper.session(svc.login(email, password)));
    }
    @Override public void logout(String token) {
        try { svc.logout(token); } catch (Exception ignored) { }
    }

    @Override public Event[] listEvents(String search, String category, String sort) throws BusinessError {
        return call(() -> Mapper.events(svc.listEvents(blank(search), blank(category), blank(sort))));
    }
    @Override public Event getEvent(long eventId) throws BusinessError { return call(() -> Mapper.event(svc.getEvent(eventId))); }
    @Override public String[] listCategories() {
        try { return svc.listCategories().toArray(new String[0]); } catch (Exception e) { return new String[0]; }
    }

    @Override public WeatherInfo weatherForecast(long eventId) throws BusinessError {
        return call(() -> Mapper.weather(svc.weatherForecast(eventId)));
    }

    @Override public Reservation reserve(String token, long eventId) throws BusinessError {
        return call(() -> Mapper.reservation(svc.reserve(token, eventId)));
    }
    @Override public void cancelReservation(String token, long id) throws BusinessError { run(() -> svc.cancelReservation(token, id)); }
    @Override public Reservation[] myReservations(String token) throws BusinessError {
        return call(() -> Mapper.reservations(svc.myReservations(token)));
    }

    @Override public WaitlistEntry joinWaitlist(String token, long eventId) throws BusinessError {
        return call(() -> Mapper.waitlist(svc.joinWaitlist(token, eventId)));
    }
    @Override public void leaveWaitlist(String token, long entryId) throws BusinessError { run(() -> svc.leaveWaitlist(token, entryId)); }
    @Override public WaitlistEntry[] myWaitlist(String token) throws BusinessError {
        return call(() -> Mapper.waitlist(svc.myWaitlist(token)));
    }
    @Override public Reservation acceptOffer(String token, long entryId) throws BusinessError {
        return call(() -> Mapper.reservation(svc.acceptOffer(token, entryId)));
    }
    @Override public void declineOffer(String token, long entryId) throws BusinessError { run(() -> svc.declineOffer(token, entryId)); }

    @Override public Notification[] myNotifications(String token) throws BusinessError {
        return call(() -> Mapper.notifications(svc.myNotifications(token)));
    }
    @Override public void markNotificationRead(String token, long id) throws BusinessError { run(() -> svc.markNotificationRead(token, id)); }
    @Override public void markAllNotificationsRead(String token) throws BusinessError { run(() -> svc.markAllNotificationsRead(token)); }

    @Override public Event[] adminListEvents(String token) throws BusinessError { return call(() -> Mapper.events(svc.adminListEvents(token))); }
    @Override public Event createEvent(String token, Event ev) throws BusinessError {
        return call(() -> Mapper.event(svc.createEvent(token, Mapper.event(ev))));
    }
    @Override public Event updateEvent(String token, Event ev) throws BusinessError {
        return call(() -> Mapper.event(svc.updateEvent(token, Mapper.event(ev))));
    }
    @Override public Event setEventStatus(String token, long eventId, String status) throws BusinessError {
        return call(() -> Mapper.event(svc.setEventStatus(token, eventId, EventStatus.valueOf(status))));
    }
    @Override public Reservation[] eventReservations(String token, long eventId) throws BusinessError {
        return call(() -> Mapper.reservations(svc.eventReservations(token, eventId)));
    }
    @Override public WaitlistEntry[] eventWaitlist(String token, long eventId) throws BusinessError {
        return call(() -> Mapper.waitlist(svc.eventWaitlist(token, eventId)));
    }
    @Override public StatsInfo stats(String token) throws BusinessError { return call(() -> Mapper.stats(svc.stats(token))); }

    /** IDL : string vide = pas de filtre ; cote metier, null = pas de filtre. */
    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
}
