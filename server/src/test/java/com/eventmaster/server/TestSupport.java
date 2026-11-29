package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.EventDTO;
import com.eventmaster.common.dto.Enums.EventStatus;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.db.Database;
import com.eventmaster.server.service.AuthService;
import com.eventmaster.server.service.BookingService;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

final class TestSupport {
    private TestSupport() {}

    static Database newDb() { return Database.inMemory("t" + UUID.randomUUID().toString().replace("-", "")); }

    static BookingService booking(Database db, Duration offer) { return new BookingService(db, offer); }

    static EventDTO event(BookingService b, String title, int capacity) throws BusinessException {
        return b.createEvent(new EventDTO(0, title, "desc", "Test", "Sfax", LocalDateTime.now().plusDays(3),
                capacity, 0, EventStatus.PUBLISHED));
    }

    static long user(AuthService auth, String name) throws BusinessException {
        return auth.register(name, name.toLowerCase() + "@test.local", "secret123").id();
    }

    static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) { return s.getLocalPort(); }
    }
}
