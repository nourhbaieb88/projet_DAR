package com.eventmaster.server.service;

import com.eventmaster.common.dto.Dtos.SessionDTO;
import com.eventmaster.common.dto.Dtos.UserDTO;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.db.Dao;
import com.eventmaster.server.db.Database;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Inscription, connexion et sessions (jetons aleatoires). Les roles sont controles ici, cote serveur. */
public class AuthService {
    public record Session(long userId, String name, String role, Instant expiresAt) {
        public boolean isAdmin() { return "ADMIN".equals(role); }
    }

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final long TTL_SECONDS = 8 * 3600;
    // hash factice pour lisser le temps de reponse quand l'e-mail est inconnu
    private static final String DUMMY_HASH = PasswordHasher.hash("dummy-password");

    private final Database db;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom rng = new SecureRandom();

    public AuthService(Database db) { this.db = db; }

    public UserDTO register(String name, String email, String password) throws BusinessException {
        return registerWithRole(name, email, password, "USER");
    }

    public UserDTO registerWithRole(String name, String email, String password, String role) throws BusinessException {
        if (name == null || name.isBlank() || name.length() > 100)
            throw new BusinessException(BusinessException.INVALID, "Nom invalide (1 a 100 caracteres).");
        if (email == null || !EMAIL.matcher(email.trim()).matches() || email.length() > 150)
            throw new BusinessException(BusinessException.INVALID, "Adresse e-mail invalide.");
        if (password == null || password.length() < 6 || password.length() > 100)
            throw new BusinessException(BusinessException.INVALID, "Mot de passe : 6 caracteres minimum.");
        String mail = email.trim().toLowerCase();
        String hash = PasswordHasher.hash(password);
        try {
            return db.tx(c -> {
                if (Dao.Users.findByEmail(c, mail).isPresent())
                    throw new BusinessException(BusinessException.INVALID, "Cette adresse e-mail est deja utilisee.");
                long id = Dao.Users.insert(c, name.trim(), mail, hash, role);
                return new UserDTO(id, name.trim(), mail, role);
            });
        } catch (BusinessException e) {
            if (BusinessException.ALREADY_RESERVED.equals(e.getCode()))
                throw new BusinessException(BusinessException.INVALID, "Cette adresse e-mail est deja utilisee.");
            throw e;
        }
    }

    public SessionDTO login(String email, String password) throws BusinessException {
        if (email == null || password == null)
            throw new BusinessException(BusinessException.UNAUTHENTICATED, "Identifiants invalides.");
        Optional<Dao.UserRow> row = db.tx(c -> Dao.Users.findByEmail(c, email.trim()));
        boolean ok = PasswordHasher.verify(password, row.map(Dao.UserRow::passwordHash).orElse(DUMMY_HASH));
        if (row.isEmpty() || !ok)
            throw new BusinessException(BusinessException.UNAUTHENTICATED, "E-mail ou mot de passe incorrect.");
        Dao.UserRow u = row.get();
        byte[] raw = new byte[32];
        rng.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        sessions.put(token, new Session(u.id(), u.name(), u.role(), Instant.now().plusSeconds(TTL_SECONDS)));
        return new SessionDTO(token, u.toDto());
    }

    public void logout(String token) {
        if (token != null) sessions.remove(token);
    }

    public Session require(String token) throws BusinessException {
        Session s = token == null ? null : sessions.get(token);
        if (s == null || s.expiresAt().isBefore(Instant.now())) {
            if (token != null) sessions.remove(token);
            throw new BusinessException(BusinessException.UNAUTHENTICATED, "Session expiree : reconnectez-vous.");
        }
        return s;
    }

    public Session requireAdmin(String token) throws BusinessException {
        Session s = require(token);
        if (!s.isAdmin())
            throw new BusinessException(BusinessException.FORBIDDEN, "Operation reservee aux administrateurs.");
        return s;
    }
}
