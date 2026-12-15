package com.itta.toggleme.weather.dto;

import java.time.OffsetDateTime;

public record WeatherResponse(Condition condition, Double temperature, OffsetDateTime observedAt) {

    public static WeatherResponse unavailable() {
        return new WeatherResponse(null, null, null);
    }

    public enum Condition {
        CLEAR, RAIN, SNOW
    }
}
