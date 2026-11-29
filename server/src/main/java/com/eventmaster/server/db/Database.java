package com.eventmaster.server.db;

import com.eventmaster.common.service.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Acces JDBC (H2) : une connexion par transaction, commit/rollback garantis. */
public final class Database {
    private static final Logger log = LoggerFactory.getLogger(Database.class);

    /** Travail transactionnel. */
    @FunctionalInterface
    public interface TxWork<T> {
        T run(Connection c) throws SQLException, BusinessException;
    }

    private final String url;

    public Database(String url) {
        this.url = url;
        initSchema();
    }

    /** Base fichier persistante : ./data/eventmaster (survit au redemarrage). */
    public static Database file(String path) {
        return new Database("jdbc:h2:file:" + path + ";LOCK_TIMEOUT=15000");
    }

    /** Base en memoire (tests). */
    public static Database inMemory(String name) {
        return new Database("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=15000");
    }

    private void initSchema() {
        try (InputStream in = Database.class.getResourceAsStream("/schema.sql")) {
            if (in == null) throw new IllegalStateException("schema.sql introuvable");
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection c = DriverManager.getConnection(url, "sa", ""); Statement st = c.createStatement()) {
                String noComments = sql.replaceAll("(?m)^\\s*--.*$", "");
                for (String stmt : noComments.split(";")) {
                    String s = stmt.trim();
                    if (!s.isEmpty()) st.execute(s);
                }
            }
            log.info("[DB] Schema initialise ({})", url.replaceAll(";.*", ""));
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Initialisation de la base impossible", e);
        }
    }

    /** Execute le travail dans une transaction : commit si OK, rollback sinon. */
    public <T> T tx(TxWork<T> work) throws BusinessException {
        try (Connection c = DriverManager.getConnection(url, "sa", "")) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (BusinessException | RuntimeException e) {
                rollbackQuietly(c);
                throw e;
            } catch (SQLException e) {
                rollbackQuietly(c);
                if ("23505".equals(e.getSQLState())) {
                    throw new BusinessException(BusinessException.ALREADY_RESERVED,
                            "Operation deja enregistree (doublon refuse par la base).");
                }
                log.error("[DB] erreur SQL", e);
                throw new BusinessException(BusinessException.DB_ERROR, "Erreur base de donnees : " + e.getMessage());
            }
        } catch (SQLException e) {
            log.error("[DB] connexion impossible", e);
            throw new BusinessException(BusinessException.DB_ERROR, "Base de donnees indisponible.");
        }
    }

    private static void rollbackQuietly(Connection c) {
        try { c.rollback(); } catch (SQLException ignored) { }
    }
}
