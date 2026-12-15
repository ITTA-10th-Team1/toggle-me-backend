package com.itta.toggleme.weather.controller;

import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.exception.WeatherCoordinatesOutOfRangeException;
import com.itta.toggleme.weather.service.WeatherService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class WeatherController {

    private final WeatherService weatherService;

    @GetMapping("/api/v1/weather")
    public WeatherResponse getWeather(@RequestParam("lat") double lat, @RequestParam("lon") double lon) {
        if (!(lat >= 33 && lat <= 39 && lon >= 124 && lon <= 132)) {
            throw new WeatherCoordinatesOutOfRangeException();
        }
        return weatherService.getWeather(lat, lon);
    }
}
