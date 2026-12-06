package com.eventmaster.corba;

import com.eventmaster.common.dto.Dtos;
import com.eventmaster.corba.gen.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;

/** Conversion DTO Java (records RMI) <-> structures IDL. Dates en ISO-8601, vide = absente. */
final class Mapper {
    private Mapper() {}

    static String iso(LocalDateTime d) { return d == null ? "" : d.toString(); }

    static LocalDateTime date(String s) { return s == null || s.isBlank() ? null : LocalDateTime.parse(s); }

    static <A, B> B[] arr(List<A> in, Function<A, B> f, B[] out) {
        for (int i = 0; i < out.length; i++) out[i] = f.apply(in.get(i));
        return out;
    }

    static UserInfo user(Dtos.UserDTO u) { return new UserInfo(u.id(), u.name(), u.email(), u.role()); }

    static Session session(Dtos.SessionDTO s) { return new Session(s.token(), user(s.user())); }

    static Event event(Dtos.EventDTO e) {
        return new Event(e.id(), e.title(), nz(e.description()), nz(e.category()), nz(e.location()),
                iso(e.startsAt()), e.capacity(), e.reserved(), e.status().name());
    }

    static Dtos.EventDTO event(Event e) {
        return new Dtos.EventDTO(e.id, e.title, e.description, e.category, e.location, date(e.startsAt),
                e.capacity, e.reserved, com.eventmaster.common.dto.Enums.EventStatus.valueOf(e.status));
    }

    static WeatherInfo weather(Dtos.WeatherDTO w) {
        return new WeatherInfo(w.city(), w.date(), w.tempMin(), w.tempMax(), w.rainProbability(), w.description(), w.source());
    }

    static Reservation reservation(Dtos.ReservationDTO r) {
        return new Reservation(r.id(), r.reference(), r.userId(), nz(r.userName()), r.eventId(), nz(r.eventTitle()),
                r.status().name(), iso(r.createdAt()), iso(r.cancelledAt()));
    }

    static WaitlistEntry waitlist(Dtos.WaitlistDTO w) {
        return new WaitlistEntry(w.id(), w.eventId(), nz(w.eventTitle()), w.position(), w.status().name(),
                iso(w.createdAt()), iso(w.offerExpiresAt()));
    }

    static Notification notification(Dtos.NotificationDTO n) {
        return new Notification(n.id(), nz(n.msgId()), nz(n.type()), nz(n.title()), nz(n.message()),
                iso(n.createdAt()), n.read());
    }

    static StatsInfo stats(Dtos.StatsDTO s) {
        EventStat[] per = arr(s.perEvent(), e -> new EventStat(e.eventId(), e.title(), e.capacity(), e.reserved(),
                e.totalReservations(), e.cancelled(), e.waiting(), e.fillRate()), new EventStat[s.perEvent().size()]);
        return new StatsInfo(s.events(), s.publishedEvents(), s.totalReservations(), s.activeReservations(),
                s.cancelledReservations(), s.waiting(), s.averageFillRate(), per);
    }

    static Event[] events(List<Dtos.EventDTO> l) { return arr(l, Mapper::event, new Event[l.size()]); }
    static Reservation[] reservations(List<Dtos.ReservationDTO> l) { return arr(l, Mapper::reservation, new Reservation[l.size()]); }
    static WaitlistEntry[] waitlist(List<Dtos.WaitlistDTO> l) { return arr(l, Mapper::waitlist, new WaitlistEntry[l.size()]); }
    static Notification[] notifications(List<Dtos.NotificationDTO> l) { return arr(l, Mapper::notification, new Notification[l.size()]); }

    private static String nz(String s) { return s == null ? "" : s; }

}
