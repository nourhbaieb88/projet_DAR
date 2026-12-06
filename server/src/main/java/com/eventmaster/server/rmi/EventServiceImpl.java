package com.eventmaster.server.rmi;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.common.service.EventService;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.AuthService.Session;
import com.eventmaster.server.service.BookingService;
import com.eventmaster.server.service.WeatherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.RemoteException;
import java.util.List;

/**
 * Facade RMI : authentifie l'appelant, controle son role (cote serveur) puis delegue au metier.
 * Les methodes sont executees par le pool de threads RMI : tout l'etat partage est protege par la base.
 */
public class EventServiceImpl implements EventService {
    private static final Logger log = LoggerFactory.getLogger(EventServiceImpl.class);

    private final AuthService auth;
    private final BookingService booking;

    private final WeatherService weather;

    public EventServiceImpl(AuthService auth, BookingService booking) {
        this(auth, booking, new WeatherService(System.getProperty("em.weather.city", "Sfax")));
    }

    public EventServiceImpl(AuthService auth, BookingService booking, WeatherService weather) {
        this.auth = auth;
        this.booking = booking;
        this.weather = weather;
    }

    private static <T> T guard(String op, java.util.concurrent.Callable<T> body) throws BusinessException {
        try {
            return body.call();
        } catch (BusinessException e) {
            log.info("[RMI] {} refuse : {} ({})", op, e.getMessage(), e.getCode());
            throw e;
        } catch (RuntimeException e) {
            log.error("[RMI] {} erreur interne", op, e);
            throw new BusinessException(BusinessException.DB_ERROR, "Erreur interne du serveur.");
        } catch (Exception e) {
            throw new BusinessException(BusinessException.DB_ERROR, "Erreur interne du serveur.");
        }
    }

    @Override public String ping() { return "pong"; }

    @Override
    public UserDTO register(String name, String email, String password) throws BusinessException {
        return guard("register", () -> {
            log.info("[RMI] register({})", email);
            return auth.register(name, email, password);
        });
    }

    @Override
    public SessionDTO login(String email, String password) throws BusinessException {
        return guard("login", () -> {
            SessionDTO s = auth.login(email, password);
            log.info("[RMI] login({}) role={}", s.user().email(), s.user().role());
            return s;
        });
    }

    @Override public void logout(String token) { auth.logout(token); }

    @Override
    public List<EventDTO> listEvents(String search, String category, String sort) throws BusinessException {
        return guard("listEvents", () -> booking.listEvents(search, category, sort));
    }

    @Override
    public EventDTO getEvent(long eventId) throws BusinessException {
        return guard("getEvent", () -> booking.getEvent(eventId));
    }

    @Override
    public List<String> listCategories() throws RemoteException {
        try {
            return booking.categories();
        } catch (BusinessException e) {
            throw new RemoteException(e.getMessage());
        }
    }

    @Override
    public WeatherDTO weatherForecast(long eventId) throws BusinessException {
        return guard("weatherForecast", () -> weather.forecast(booking.getEvent(eventId).startsAt().toLocalDate()));
    }

    @Override
    public ReservationDTO reserve(String token, long eventId) throws BusinessException {
        return guard("réserve", () -> {
            Session s = auth.require(token);
            log.info("[RMI] réserve(user={}, event={})", s.name(), eventId);
            return booking.reserve(s.userId(), eventId);
        });
    }

    @Override
    public void cancelReservation(String token, long reservationId) throws BusinessException {
        guard("cancelReservation", () -> {
            Session s = auth.require(token);
            log.info("[RMI] cancelReservation(user={}, réservation={})", s.name(), reservationId);
            booking.cancelReservation(s.userId(), s.isAdmin(), reservationId);
            return null;
        });
    }

    @Override
    public List<ReservationDTO> myReservations(String token) throws BusinessException {
        return guard("myReservations", () -> booking.myReservations(auth.require(token).userId()));
    }

    @Override
    public WaitlistDTO joinWaitlist(String token, long eventId) throws BusinessException {
        return guard("joinWaitlist", () -> {
            Session s = auth.require(token);
            log.info("[RMI] joinWaitlist(user={}, event={})", s.name(), eventId);
            return booking.joinWaitlist(s.userId(), eventId);
        });
    }

    @Override
    public void leaveWaitlist(String token, long entryId) throws BusinessException {
        guard("leaveWaitlist", () -> {
            booking.leaveWaitlist(auth.require(token).userId(), entryId);
            return null;
        });
    }

    @Override
    public List<WaitlistDTO> myWaitlist(String token) throws BusinessException {
        return guard("myWaitlist", () -> booking.myWaitlist(auth.require(token).userId()));
    }

    @Override
    public ReservationDTO acceptOffer(String token, long entryId) throws BusinessException {
        return guard("acceptOffer", () -> {
            Session s = auth.require(token);
            log.info("[RMI] acceptOffer(user={}, entry={})", s.name(), entryId);
            return booking.acceptOffer(s.userId(), entryId);
        });
    }

    @Override
    public void declineOffer(String token, long entryId) throws BusinessException {
        guard("declineOffer", () -> {
            booking.declineOffer(auth.require(token).userId(), entryId);
            return null;
        });
    }

    @Override
    public List<NotificationDTO> myNotifications(String token) throws BusinessException {
        return guard("myNotifications", () -> booking.myNotifications(auth.require(token).userId()));
    }

    @Override
    public void markNotificationRead(String token, long notificationId) throws BusinessException {
        guard("markNotificationRead", () -> {
            booking.markRead(auth.require(token).userId(), notificationId);
            return null;
        });
    }

    @Override
    public void markAllNotificationsRead(String token) throws BusinessException {
        guard("markAllNotificationsRead", () -> {
            booking.markAllRead(auth.require(token).userId());
            return null;
        });
    }

    // ---------------------------------------------------------- administration
    @Override
    public List<EventDTO> adminListEvents(String token) throws BusinessException {
        return guard("adminListEvents", () -> {
            auth.requireAdmin(token);
            return booking.listAllEvents();
        });
    }

    @Override
    public EventDTO createEvent(String token, EventDTO event) throws BusinessException {
        return guard("createEvent", () -> {
            Session s = auth.requireAdmin(token);
            log.info("[RMI] createEvent(admin={}, title={})", s.name(), event == null ? null : event.title());
            return booking.createEvent(event);
        });
    }

    @Override
    public EventDTO updateEvent(String token, EventDTO event) throws BusinessException {
        return guard("updateEvent", () -> {
            auth.requireAdmin(token);
            return booking.updateEvent(event);
        });
    }

    @Override
    public EventDTO setEventStatus(String token, long eventId, EventStatus status) throws BusinessException {
        return guard("setEventStatus", () -> {
            auth.requireAdmin(token);
            return booking.setEventStatus(eventId, status);
        });
    }

    @Override
    public List<ReservationDTO> eventReservations(String token, long eventId) throws BusinessException {
        return guard("eventReservations", () -> {
            auth.requireAdmin(token);
            return booking.eventReservations(eventId);
        });
    }

    @Override
    public List<WaitlistDTO> eventWaitlist(String token, long eventId) throws BusinessException {
        return guard("eventWaitlist", () -> {
            auth.requireAdmin(token);
            return booking.eventWaitlist(eventId);
        });
    }

    @Override
    public StatsDTO stats(String token) throws BusinessException {
        return guard("stats", () -> {
            auth.requireAdmin(token);
            return booking.stats();
        });
    }
}
