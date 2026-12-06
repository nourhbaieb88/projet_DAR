package com.eventmaster.server;

import com.eventmaster.common.dto.Dtos.WeatherDTO;
import com.eventmaster.common.service.BusinessException;
import com.eventmaster.server.service.WeatherService;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** API meteo externe : reponses Open-Meteo simulees (aucun reseau), format identique a la vraie API. */
class WeatherServiceTest {
    static final String GEO = "{\"results\":[{\"id\":2467454,\"name\":\"Sfax\",\"latitude\":34.74056,\"longitude\":10.76028}]}";
    static String forecast(String day) {
        return "{\"latitude\":34.71,\"daily_units\":{\"temperature_2m_max\":\"°C\",\"weather_code\":\"wmo code\"},"
                + "\"daily\":{\"time\":[\"" + day + "\"],\"temperature_2m_max\":[19.1],\"temperature_2m_min\":[10.8],"
                + "\"precipitation_probability_max\":[4],\"weather_code\":[3]}}";
    }

    @Test
    void lirePrevisionEtMettreEnCache() throws Exception {
        LocalDate day = LocalDate.now().plusDays(3);
        List<URI> calls = new ArrayList<>();
        WeatherService ws = new WeatherService("Sfax", uri -> {
            calls.add(uri);
            return uri.getHost().startsWith("geocoding") ? GEO : forecast(day.toString());
        });
        WeatherDTO w = ws.forecast(day);
        assertEquals("Sfax", w.city());
        assertEquals(10.8, w.tempMin());
        assertEquals(19.1, w.tempMax());
        assertEquals(4, w.rainProbability());
        assertEquals("Couvert", w.description());
        assertEquals("Open-Meteo", w.source());
        assertTrue(calls.get(1).toString().contains("latitude=34.74056"));
        assertTrue(calls.get(1).toString().contains("start_date=" + day));

        ws.forecast(day);                       // 2e appel : cache, aucun nouvel appel HTTP
        assertEquals(2, calls.size());
    }

    @Test
    void dateHorsFenetreRefusee() {
        WeatherService ws = new WeatherService("Sfax", uri -> { fail("pas d'appel reseau attendu"); return ""; });
        BusinessException e = assertThrows(BusinessException.class, () -> ws.forecast(LocalDate.now().plusDays(40)));
        assertEquals(BusinessException.NOT_AVAILABLE, e.getCode());
        assertThrows(BusinessException.class, () -> ws.forecast(LocalDate.now().minusDays(1)));
    }

    @Test
    void panneReseauDevientErreurMetier() {
        WeatherService ws = new WeatherService("Sfax", uri -> { throw new IllegalStateException("timeout"); });
        BusinessException e = assertThrows(BusinessException.class, () -> ws.forecast(LocalDate.now().plusDays(1)));
        assertEquals(BusinessException.NOT_AVAILABLE, e.getCode());
    }

    @Test
    void villeInconnue() {
        WeatherService ws = new WeatherService("Nullepart", uri -> "{\"generationtime_ms\":0.1}");
        assertEquals(BusinessException.NOT_FOUND,
                assertThrows(BusinessException.class, () -> ws.forecast(LocalDate.now().plusDays(1))).getCode());
    }
}
