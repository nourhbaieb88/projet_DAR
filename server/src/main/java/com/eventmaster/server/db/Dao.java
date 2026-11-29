package com.eventmaster.server.db;

import com.eventmaster.common.dto.Dtos.*;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.dto.Enums.ReservationStatus;
import com.eventmaster.common.dto.Enums.WaitStatus;
import com.eventmaster.common.service.BusinessException;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Acces aux tables (requetes SQL parametrees uniquement -> pas d'injection SQL). */
public final class Dao {
    private Dao() {}

    private static LocalDateTime ts(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, LocalDateTime.class);
    }

    // ------------------------------------------------------------------ USERS
    public record UserRow(long id, String name, String email, String passwordHash, String role) {
        public UserDTO toDto() { return new UserDTO(id, name, email, role); }
    }

    public static final class Users {
        private Users() {}

        private static UserRow map(ResultSet rs) throws SQLException {
            return new UserRow(rs.getLong("id"), rs.getString("name"), rs.getString("email"),
                    rs.getString("password_hash"), rs.getString("role"));
        }

        public static Optional<UserRow> findByEmail(Connection c, String email) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE LOWER(email) = LOWER(?)")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.of(map(rs)) : Optional.empty(); }
            }
        }

        public static Optional<UserRow> findById(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.of(map(rs)) : Optional.empty(); }
            }
        }

        public static long insert(Connection c, String name, String email, String hash, String role) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO users(name,email,password_hash,role,created_at) VALUES (?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, email);
                ps.setString(3, hash);
                ps.setString(4, role);
                ps.setObject(5, LocalDateTime.now());
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        public static long count(Connection c) throws SQLException {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users")) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    // ----------------------------------------------------------------- EVENTS
    public static final class Events {
        private Events() {}

        private static EventDTO map(ResultSet rs) throws SQLException {
            return new EventDTO(rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                    rs.getString("category"), rs.getString("location"), ts(rs, "starts_at"),
                    rs.getInt("capacity"), rs.getInt("reserved"), EventStatus.valueOf(rs.getString("status")));
        }

        public static Optional<EventDTO> find(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM events WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Optional.of(map(rs)) : Optional.empty(); }
            }
        }

        /** Verrouille la ligne de l'evenement jusqu'a la fin de la transaction (serialise les operations). */
        public static EventDTO lock(Connection c, long id) throws SQLException, BusinessException {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM events WHERE id = ? FOR UPDATE")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new BusinessException(BusinessException.NOT_FOUND, "Evenement introuvable.");
                    return map(rs);
                }
            }
        }

        public static List<EventDTO> search(Connection c, String search, String category, String sort,
                                            boolean includeAll) throws SQLException {
            StringBuilder sql = new StringBuilder("SELECT * FROM events WHERE 1=1");
            List<Object> args = new ArrayList<>();
            if (!includeAll) sql.append(" AND status = 'PUBLISHED'");
            if (search != null && !search.isBlank()) {
                sql.append(" AND (LOWER(title) LIKE ? OR LOWER(location) LIKE ? OR LOWER(description) LIKE ?)");
                String like = "%" + search.trim().toLowerCase() + "%";
                args.add(like); args.add(like); args.add(like);
            }
            if (category != null && !category.isBlank() && !"Toutes".equalsIgnoreCase(category)) {
                sql.append(" AND category = ?");
                args.add(category);
            }
            String order = switch (sort == null ? "date" : sort) {
                case "title" -> "LOWER(title)";
                case "availability" -> "(capacity - reserved) DESC, starts_at";
                default -> "starts_at";
            };
            sql.append(" ORDER BY ").append(order);
            try (PreparedStatement ps = c.prepareStatement(sql.toString())) {
                for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    List<EventDTO> out = new ArrayList<>();
                    while (rs.next()) out.add(map(rs));
                    return out;
                }
            }
        }

        public static List<String> categories(Connection c) throws SQLException {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT DISTINCT category FROM events WHERE status='PUBLISHED' ORDER BY category")) {
                List<String> out = new ArrayList<>();
                while (rs.next()) out.add(rs.getString(1));
                return out;
            }
        }

        public static long insert(Connection c, EventDTO e) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO events(title,description,category,location,starts_at,capacity,reserved,status) VALUES (?,?,?,?,?,?,0,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, e.title());
                ps.setString(2, e.description() == null ? "" : e.description());
                ps.setString(3, e.category());
                ps.setString(4, e.location());
                ps.setObject(5, e.startsAt());
                ps.setInt(6, e.capacity());
                ps.setString(7, e.status().name());
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        public static void update(Connection c, EventDTO e) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE events SET title=?, description=?, category=?, location=?, starts_at=?, capacity=? WHERE id=?")) {
                ps.setString(1, e.title());
                ps.setString(2, e.description() == null ? "" : e.description());
                ps.setString(3, e.category());
                ps.setString(4, e.location());
                ps.setObject(5, e.startsAt());
                ps.setInt(6, e.capacity());
                ps.setLong(7, e.id());
                ps.executeUpdate();
            }
        }

        public static void setStatus(Connection c, long id, EventStatus status, boolean resetReserved) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE events SET status = ?, reserved = CASE WHEN ? THEN 0 ELSE reserved END WHERE id = ?")) {
                ps.setString(1, status.name());
                ps.setBoolean(2, resetReserved);
                ps.setLong(3, id);
                ps.executeUpdate();
            }
        }

        /** Mise a jour conditionnelle atomique : prend une place seulement s'il en reste. @return 1 si OK, 0 si complet. */
        public static int tryTake(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE events SET reserved = reserved + 1 WHERE id = ? AND status = 'PUBLISHED' AND reserved < capacity")) {
                ps.setLong(1, id);
                return ps.executeUpdate();
            }
        }

        public static void release(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE events SET reserved = reserved - 1 WHERE id = ? AND reserved > 0")) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
        }
    }

    // ----------------------------------------------------------- RESERVATIONS
    public static final class Reservations {
        private Reservations() {}

        private static final String BASE = "SELECT r.*, u.name AS uname, e.title AS etitle FROM reservations r "
                + "JOIN users u ON u.id = r.user_id JOIN events e ON e.id = r.event_id ";
        private static final SecureRandom RNG = new SecureRandom();
        private static final String ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

        private static ReservationDTO map(ResultSet rs) throws SQLException {
            return new ReservationDTO(rs.getLong("id"), rs.getString("reference"), rs.getLong("user_id"),
                    rs.getString("uname"), rs.getLong("event_id"), rs.getString("etitle"),
                    ReservationStatus.valueOf(rs.getString("status")), ts(rs, "created_at"), ts(rs, "cancelled_at"));
        }

        private static List<ReservationDTO> list(Connection c, String where, Object... args) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(BASE + where)) {
                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                try (ResultSet rs = ps.executeQuery()) {
                    List<ReservationDTO> out = new ArrayList<>();
                    while (rs.next()) out.add(map(rs));
                    return out;
                }
            }
        }

        public static Optional<ReservationDTO> find(Connection c, long id) throws SQLException {
            return list(c, "WHERE r.id = ?", id).stream().findFirst();
        }

        public static List<ReservationDTO> byUser(Connection c, long userId) throws SQLException {
            return list(c, "WHERE r.user_id = ? ORDER BY r.created_at DESC", userId);
        }

        public static List<ReservationDTO> byEvent(Connection c, long eventId) throws SQLException {
            return list(c, "WHERE r.event_id = ? ORDER BY r.created_at", eventId);
        }

        public static List<ReservationDTO> activeByEvent(Connection c, long eventId) throws SQLException {
            return list(c, "WHERE r.event_id = ? AND r.status = 'CONFIRMED'", eventId);
        }

        public static boolean hasActive(Connection c, long userId, long eventId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM reservations WHERE user_id=? AND event_id=? AND status='CONFIRMED'")) {
                ps.setLong(1, userId);
                ps.setLong(2, eventId);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getLong(1) > 0; }
            }
        }

        public static long insert(Connection c, long userId, long eventId) throws SQLException {
            StringBuilder ref = new StringBuilder("EM-");
            for (int i = 0; i < 8; i++) ref.append(ALPHA.charAt(RNG.nextInt(ALPHA.length())));
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO reservations(reference,user_id,event_id,quantity,status,active,created_at) VALUES (?,?,?,1,'CONFIRMED',1,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, ref.toString());
                ps.setLong(2, userId);
                ps.setLong(3, eventId);
                ps.setObject(4, LocalDateTime.now());
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        /** Annulation conditionnelle : ne reussit qu'une seule fois. @return nombre de lignes modifiees (0 = deja annulee). */
        public static int cancel(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE reservations SET status='CANCELLED', active=NULL, cancelled_at=? WHERE id=? AND status='CONFIRMED'")) {
                ps.setObject(1, LocalDateTime.now());
                ps.setLong(2, id);
                return ps.executeUpdate();
            }
        }

        public static void markReminded(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("UPDATE reservations SET reminded = TRUE WHERE id = ?")) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
        }

        /** Reservations confirmees dont l'evenement commence avant {@code limit} et sans rappel envoye. */
        public static List<ReservationDTO> dueReminders(Connection c, LocalDateTime now, LocalDateTime limit) throws SQLException {
            return list(c, "WHERE r.status='CONFIRMED' AND r.reminded = FALSE AND e.status='PUBLISHED' "
                    + "AND e.starts_at > ? AND e.starts_at <= ?", now, limit);
        }
    }

    // --------------------------------------------------------------- WAITLIST
    public static final class Waitlist {
        private Waitlist() {}

        private static final String BASE = "SELECT w.*, e.title AS etitle, "
                + "CASE WHEN w.status = 'WAITING' THEN (SELECT COUNT(*) FROM waitlist_entries w2 "
                + "WHERE w2.event_id = w.event_id AND w2.status = 'WAITING' AND w2.id <= w.id) ELSE 0 END AS pos "
                + "FROM waitlist_entries w JOIN events e ON e.id = w.event_id ";

        public record Row(long id, long userId, long eventId, WaitStatus status, LocalDateTime offerExpiresAt) {}

        private static WaitlistDTO map(ResultSet rs) throws SQLException {
            return new WaitlistDTO(rs.getLong("id"), rs.getLong("event_id"), rs.getString("etitle"),
                    rs.getInt("pos"), WaitStatus.valueOf(rs.getString("status")), ts(rs, "created_at"),
                    ts(rs, "offer_expires_at"));
        }

        private static List<WaitlistDTO> list(Connection c, String where, Object... args) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(BASE + where)) {
                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                try (ResultSet rs = ps.executeQuery()) {
                    List<WaitlistDTO> out = new ArrayList<>();
                    while (rs.next()) out.add(map(rs));
                    return out;
                }
            }
        }

        public static Optional<Row> row(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM waitlist_entries WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return Optional.empty();
                    return Optional.of(new Row(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("event_id"),
                            WaitStatus.valueOf(rs.getString("status")), ts(rs, "offer_expires_at")));
                }
            }
        }

        public static Optional<WaitlistDTO> find(Connection c, long id) throws SQLException {
            return list(c, "WHERE w.id = ?", id).stream().findFirst();
        }

        public static List<WaitlistDTO> byUser(Connection c, long userId) throws SQLException {
            return list(c, "WHERE w.user_id = ? ORDER BY w.created_at DESC", userId);
        }

        public static List<WaitlistDTO> byEvent(Connection c, long eventId) throws SQLException {
            return list(c, "WHERE w.event_id = ? AND w.status IN ('WAITING','OFFERED') ORDER BY w.id", eventId);
        }

        public static boolean hasActive(Connection c, long userId, long eventId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM waitlist_entries WHERE user_id=? AND event_id=? AND status IN ('WAITING','OFFERED')")) {
                ps.setLong(1, userId);
                ps.setLong(2, eventId);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getLong(1) > 0; }
            }
        }

        public static long insert(Connection c, long userId, long eventId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO waitlist_entries(user_id,event_id,status,active,created_at) VALUES (?,?,'WAITING',1,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, userId);
                ps.setLong(2, eventId);
                ps.setObject(3, LocalDateTime.now());
                ps.executeUpdate();
                try (ResultSet k = ps.getGeneratedKeys()) { k.next(); return k.getLong(1); }
            }
        }

        /** Premier inscrit en attente (ordre FIFO strict par identifiant). */
        public static Optional<Row> firstWaiting(Connection c, long eventId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id FROM waitlist_entries WHERE event_id = ? AND status = 'WAITING' ORDER BY id LIMIT 1")) {
                ps.setLong(1, eventId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? row(c, rs.getLong(1)) : Optional.empty(); }
            }
        }

        public static void setStatus(Connection c, long id, WaitStatus status, LocalDateTime offerExpires) throws SQLException {
            boolean active = status == WaitStatus.WAITING || status == WaitStatus.OFFERED;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE waitlist_entries SET status = ?, active = ?, offer_expires_at = ? WHERE id = ?")) {
                ps.setString(1, status.name());
                if (active) ps.setInt(2, 1); else ps.setNull(2, java.sql.Types.TINYINT);
                ps.setObject(3, offerExpires);
                ps.setLong(4, id);
                ps.executeUpdate();
            }
        }

        public static List<Row> expiredOffers(Connection c, LocalDateTime now) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id FROM waitlist_entries WHERE status = 'OFFERED' AND offer_expires_at < ?")) {
                ps.setObject(1, now);
                List<Long> ids = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) ids.add(rs.getLong(1)); }
                List<Row> out = new ArrayList<>();
                for (long id : ids) row(c, id).ifPresent(out::add);
                return out;
            }
        }

        public static List<Row> openEntries(Connection c, long eventId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id FROM waitlist_entries WHERE event_id = ? AND status IN ('WAITING','OFFERED')")) {
                ps.setLong(1, eventId);
                List<Long> ids = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) ids.add(rs.getLong(1)); }
                List<Row> out = new ArrayList<>();
                for (long id : ids) row(c, id).ifPresent(out::add);
                return out;
            }
        }
    }

    // ---------------------------------------------------------- NOTIFICATIONS
    public record PendingNotification(long id, String msgId, long userId, Long eventId, String type, String title,
                                      String message) {}

    public static final class Notifications {
        private Notifications() {}

        /** Ecrit la notification dans la transaction metier (outbox). @return msgId unique. */
        public static String insert(Connection c, long userId, Long eventId, String type, String title, String message)
                throws SQLException {
            String msgId = UUID.randomUUID().toString();
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO notifications(msg_id,user_id,event_id,type,title,message,created_at) VALUES (?,?,?,?,?,?,?)")) {
                ps.setString(1, msgId);
                ps.setLong(2, userId);
                if (eventId == null) ps.setNull(3, java.sql.Types.BIGINT); else ps.setLong(3, eventId);
                ps.setString(4, type);
                ps.setString(5, title);
                ps.setString(6, message.length() > 590 ? message.substring(0, 590) : message);
                ps.setObject(7, LocalDateTime.now());
                ps.executeUpdate();
            }
            return msgId;
        }

        public static List<PendingNotification> pending(Connection c, int limit) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM notifications WHERE published_at IS NULL ORDER BY id LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    List<PendingNotification> out = new ArrayList<>();
                    while (rs.next()) {
                        long ev = rs.getLong("event_id");
                        out.add(new PendingNotification(rs.getLong("id"), rs.getString("msg_id"), rs.getLong("user_id"),
                                rs.wasNull() ? null : ev, rs.getString("type"), rs.getString("title"),
                                rs.getString("message")));
                    }
                    return out;
                }
            }
        }

        public static void markPublished(Connection c, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement("UPDATE notifications SET published_at = ? WHERE id = ?")) {
                ps.setObject(1, LocalDateTime.now());
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        }

        public static List<NotificationDTO> byUser(Connection c, long userId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT * FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT 200")) {
                ps.setLong(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    List<NotificationDTO> out = new ArrayList<>();
                    while (rs.next()) {
                        out.add(new NotificationDTO(rs.getLong("id"), rs.getString("msg_id"), rs.getString("type"),
                                rs.getString("title"), rs.getString("message"), ts(rs, "created_at"),
                                rs.getObject("read_at") != null));
                    }
                    return out;
                }
            }
        }

        public static void markRead(Connection c, long userId, long id) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE notifications SET read_at = ? WHERE id = ? AND user_id = ? AND read_at IS NULL")) {
                ps.setObject(1, LocalDateTime.now());
                ps.setLong(2, id);
                ps.setLong(3, userId);
                ps.executeUpdate();
            }
        }

        public static void markAllRead(Connection c, long userId) throws SQLException {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL")) {
                ps.setObject(1, LocalDateTime.now());
                ps.setLong(2, userId);
                ps.executeUpdate();
            }
        }
    }
}
