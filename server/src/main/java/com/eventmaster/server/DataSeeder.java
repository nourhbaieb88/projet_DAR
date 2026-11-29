package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.db.Dao;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BookingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;

/**
 * Donnees de demonstration, creees uniquement a la premiere execution (base vide).
 * Comptes de DEMO uniquement (mots de passe surchargeables par EM_ADMIN_PASSWORD / EM_DEMO_PASSWORD).
 */
public final class DataSeeder {
    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private DataSeeder() {}

    public static void seedIfEmpty(Database db, AuthService auth, BookingService booking) throws BusinessException {
        long users = db.tx(Dao.Users::count);
        if (users > 0) return;
        String adminPwd = env("EM_ADMIN_PASSWORD", "Admin2026!");
        String demoPwd = env("EM_DEMO_PASSWORD", "Demo2026!");
        auth.registerWithRole("Administrateur", "admin@eventmaster.local", adminPwd, "ADMIN");
        auth.register("Alice Martin", "alice@eventmaster.local", demoPwd);
        auth.register("Bob Durand", "bob@eventmaster.local", demoPwd);
        auth.register("Carol Ben Salah", "carol@eventmaster.local", demoPwd);

        LocalDateTime base = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0);
        create(booking, "Conference Java & Systemes Repartis", "Retours d'experience RMI, JMS et microservices.",
                "Conference", "Faculte des Sciences de Sfax", base.plusDays(7).withHour(9), 120);
        create(booking, "Atelier JavaFX : interfaces modernes", "Atelier pratique : construire une interface ergonomique.",
                "Atelier", "Salle B12 - Departement Informatique", base.plusDays(10).withHour(14), 25);
        create(booking, "Concert de printemps", "Soiree musicale avec l'orchestre universitaire.",
                "Culture", "Theatre Municipal de Sfax", base.plusDays(14).withHour(20), 300);
        create(booking, "Hackathon EventMaster 24h", "Equipes de 2 a 4 : concevez une application repartie.",
                "Concours", "Technopole de Sfax", base.plusDays(21).withHour(8), 40);
        create(booking, "Tournoi d'echecs inter-facultes", "Tournoi rapide, inscriptions limitees.",
                "Sport", "Gymnase universitaire", base.plusDays(5).withHour(10), 16);
        log.info("[SEED] donnees de demonstration creees (admin@eventmaster.local, alice/bob/carol@eventmaster.local)");
    }

    private static void create(BookingService b, String title, String desc, String cat, String loc,
                               LocalDateTime when, int capacity) throws BusinessException {
        b.createEvent(new EventDTO(0, title, desc, cat, loc, when, capacity, 0, EventStatus.PUBLISHED));
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? def : v;
    }
}
