package com.eventmaster.server.service;

import com.eventmaster.common.dto.Dtos.WeatherDTO;
import com.eventmaster.common.service.BusinessException;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client de l'API externe Open-Meteo (gratuite, sans cle) : geocodage de la ville puis prevision du jour de l'evenement.
 * Seul le NOM DE VILLE et la DATE quittent le serveur : aucune donnee personnelle. Resultats mis en cache 30 minutes.
 * Le transport HTTP est injectable (tests sans reseau).
 */
public class WeatherService {
    public static final String SOURCE = "Open-Meteo";
    /** Open-Meteo ne prevoit qu'a 16 jours. */
    public static final int MAX_DAYS = 15;
    private static final Duration TTL = Duration.ofMinutes(30);

    private record Cached(WeatherDTO value, long at) {}

    private final Function<URI, String> http;
    private final String city;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public WeatherService(String city) { this(city, WeatherService::httpGet); }

    public WeatherService(String city, Function<URI, String> http) { this.city = city; this.http = http; }

    public WeatherDTO forecast(LocalDate day) throws BusinessException {
        LocalDate today = LocalDate.now();
        if (day.isBefore(today) || day.isAfter(today.plusDays(MAX_DAYS))) {
            throw new BusinessException(BusinessException.NOT_AVAILABLE,
                    "Prevision indisponible : l'evenement est hors de la fenetre de " + (MAX_DAYS + 1) + " jours.");
        }
        String key = city + "|" + day;
        Cached c = cache.get(key);
        if (c != null && System.currentTimeMillis() - c.at() < TTL.toMillis()) return c.value();
        try {
            String geo = http.apply(URI.create("https://geocoding-api.open-meteo.com/v1/search?count=1&language=fr&name="
                    + URLEncoder.encode(city, StandardCharsets.UTF_8)));
            Double lat = number(geo, "latitude"), lon = number(geo, "longitude");
            if (lat == null || lon == null) throw new BusinessException(BusinessException.NOT_FOUND, "Ville inconnue : " + city);
            String body = http.apply(URI.create("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code"
                    + "&timezone=auto&start_date=" + day + "&end_date=" + day));
            Double max = first(body, "temperature_2m_max"), min = first(body, "temperature_2m_min");
            Double rain = first(body, "precipitation_probability_max"), code = first(body, "weather_code");
            if (max == null || min == null) throw new BusinessException(BusinessException.NOT_AVAILABLE, "Reponse meteo inexploitable.");
            WeatherDTO w = new WeatherDTO(city, day.toString(), min, max, rain == null ? 0 : (int) Math.round(rain),
                    describe(code == null ? -1 : code.intValue()), SOURCE);
            cache.put(key, new Cached(w, System.currentTimeMillis()));
            return w;
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BusinessException(BusinessException.NOT_AVAILABLE, "Service meteo indisponible, reessayez plus tard.");
        }
    }

    /** Premier nombre d'un tableau JSON "nom":[12.3,...] ou d'une valeur "nom":12.3 (suffisant pour ces reponses). */
    static Double first(String json, String name) { return number(json, name); }

    static Double number(String json, String name) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\\[?\\s*(-?\\d+(?:\\.\\d+)?)").matcher(json == null ? "" : json);
        return m.find() ? Double.valueOf(m.group(1)) : null;
    }

    /** Codes WMO -> libelle francais. */
    static String describe(int code) {
        if (code == 0) return "Ciel degage";
        if (code <= 2) return "Peu nuageux";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 51 && code <= 57) return "Bruine";
        if (code >= 61 && code <= 67) return "Pluie";
        if (code >= 71 && code <= 77) return "Neige";
        if (code >= 80 && code <= 82) return "Averses";
        if (code >= 95) return "Orage";
        return "Variable";
    }

    private static String httpGet(URI uri) {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
            HttpResponse<String> r = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(6))
                    .header("Accept", "application/json").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
            return r.body();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
