package com.itta.toggleme.weather.service;

import com.itta.toggleme.weather.client.KmaWeatherClient;
import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.dto.WeatherResponse.Sky;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WeatherService {

    private static final double RE = 6371.00877;
    private static final double GRID = 5.0;
    private static final double SLAT1 = Math.toRadians(30);
    private static final double SLAT2 = Math.toRadians(60);
    private static final double OLON = Math.toRadians(126);
    private static final double OLAT = Math.toRadians(38);
    private static final double XO = 43;
    private static final double YO = 136;
    private static final ZoneOffset KOREA_OFFSET = ZoneOffset.ofHours(9);
    private static final Duration SUCCESS_CACHE_TTL = Duration.ofMinutes(30);
    // 잠깐 장애로 같은 격자의 날씨 효과가 30분간 빠지지 않도록 한다.
    private static final Duration FAILURE_CACHE_TTL = Duration.ofMinutes(1);

    private final KmaWeatherClient client;
    private final Clock clock;
    private final ConcurrentHashMap<Grid, CachedWeather> cache = new ConcurrentHashMap<>();

    @Autowired
    public WeatherService(KmaWeatherClient client) {
        this(client, Clock.systemUTC());
    }

    public WeatherResponse getWeather(double lat, double lon) {
        Grid grid = toGrid(lat, lon);
        // 같은 격자의 동시 요청은 한 번만 조회하고, 실패 응답도 만료 전까지 재사용한다.
        return cache.compute(grid, (key, cached) -> {
            Instant now = clock.instant();
            if (cached != null && now.isBefore(cached.expiresAt())) {
                return cached;
            }
            WeatherResponse observation = client.getObservation(key.nx(), key.ny(), getBaseTime(now));
            WeatherResponse weather = observation;
            if (observation.observedAt() != null) {
                Sky sky = client.getSkyForecast(key.nx(), key.ny(), getForecastBaseTime(now));
                weather = new WeatherResponse(
                        observation.condition(), observation.temperature(), observation.observedAt(), sky
                );
            }
            Duration ttl = weather.sky() == null ? FAILURE_CACHE_TTL : SUCCESS_CACHE_TTL;
            return new CachedWeather(weather, clock.instant().plus(ttl));
        }).weather();
    }

    static OffsetDateTime getBaseTime(Instant instant) {
        OffsetDateTime now = instant.atOffset(KOREA_OFFSET);
        OffsetDateTime hour = now.truncatedTo(ChronoUnit.HOURS);
        return now.getMinute() < 40 ? hour.minusHours(1) : hour;
    }

    static OffsetDateTime getForecastBaseTime(Instant instant) {
        OffsetDateTime now = instant.atOffset(KOREA_OFFSET);
        OffsetDateTime forecastTime = now.truncatedTo(ChronoUnit.HOURS).withMinute(30);
        return now.getMinute() < 45 ? forecastTime.minusHours(1) : forecastTime;
    }

    // 기상청 램버트 정각원추도법으로 위경도를 5km 격자로 바꾼다.
    static Grid toGrid(double lat, double lon) {
        double standardParallel1 = Math.tan(Math.PI / 4 + SLAT1 / 2);
        double standardParallel2 = Math.tan(Math.PI / 4 + SLAT2 / 2);
        double cone = Math.log(Math.cos(SLAT1) / Math.cos(SLAT2))
                / Math.log(standardParallel2 / standardParallel1);
        double scale = RE / GRID * Math.pow(standardParallel1, cone) * Math.cos(SLAT1) / cone;
        double originRadius = scale / Math.pow(Math.tan(Math.PI / 4 + OLAT / 2), cone);
        double radius = scale / Math.pow(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2), cone);
        double theta = (Math.toRadians(lon) - OLON) * cone;
        int nx = (int) Math.floor(radius * Math.sin(theta) + XO + 0.5);
        int ny = (int) Math.floor(originRadius - radius * Math.cos(theta) + YO + 0.5);
        return new Grid(nx, ny);
    }

    record Grid(int nx, int ny) {
    }

    private record CachedWeather(WeatherResponse weather, Instant expiresAt) {
    }
}
