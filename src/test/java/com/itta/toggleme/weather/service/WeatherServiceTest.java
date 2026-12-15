package com.itta.toggleme.weather.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.itta.toggleme.weather.client.KmaWeatherClient;
import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.dto.WeatherResponse.Condition;
import com.itta.toggleme.weather.dto.WeatherResponse.Sky;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mockito;

class WeatherServiceTest {

    @Test
    void 서울시청_좌표를_기상청_격자로_변환한다() {
        assertThat(WeatherService.toGrid(37.5665, 126.9780)).isEqualTo(new WeatherService.Grid(60, 127));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-13T14:39:59+09:00,2026-12-13T13:00:00+09:00",
            "2026-12-13T14:40:00+09:00,2026-12-13T14:00:00+09:00",
            "2026-12-13T00:10:00+09:00,2026-12-12T23:00:00+09:00"
    })
    void 한국_시각_40분을_기준으로_조회_시각을_계산한다(String now, String expected) {
        Instant instant = OffsetDateTime.parse(now).toInstant();

        assertThat(WeatherService.getBaseTime(instant)).isEqualTo(OffsetDateTime.parse(expected));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-13T14:44:59+09:00,2026-12-13T13:30:00+09:00",
            "2026-12-13T14:45:00+09:00,2026-12-13T14:30:00+09:00",
            "2026-12-13T00:44:59+09:00,2026-12-12T23:30:00+09:00"
    })
    void 한국_시각_45분을_기준으로_예보_시각을_계산한다(String now, String expected) {
        Instant instant = OffsetDateTime.parse(now).toInstant();

        assertThat(WeatherService.getForecastBaseTime(instant)).isEqualTo(OffsetDateTime.parse(expected));
    }

    @Test
    void 캐시_만료_시각에_새_기준_시각으로_다시_조회한다() {
        Clock clock = mock(Clock.class);
        KmaWeatherClient client = mock(KmaWeatherClient.class);
        WeatherService service = new WeatherService(client, clock);
        OffsetDateTime start = OffsetDateTime.parse("2026-12-13T14:30:00+09:00");
        OffsetDateTime earlierObservationTime = start.minusMinutes(90);
        OffsetDateTime laterObservationTime = start.minusMinutes(30);
        OffsetDateTime earlierForecastTime = start.minusHours(1);
        WeatherResponse earlier = new WeatherResponse(Condition.CLEAR, 3.2, earlierObservationTime, null);
        WeatherResponse later = new WeatherResponse(Condition.RAIN, 2.0, laterObservationTime, null);
        when(client.getObservation(60, 127, earlierObservationTime)).thenReturn(earlier);
        when(client.getObservation(60, 127, laterObservationTime)).thenReturn(later);
        when(client.getSkyForecast(60, 127, earlierForecastTime)).thenReturn(Sky.CLEAR);
        when(client.getSkyForecast(60, 127, start)).thenReturn(Sky.CLOUDY);

        when(clock.instant()).thenReturn(start.toInstant());
        WeatherResponse cached = service.getWeather(37.5665, 126.9780);
        assertThat(cached).isEqualTo(new WeatherResponse(Condition.CLEAR, 3.2, earlierObservationTime, Sky.CLEAR));
        when(clock.instant()).thenReturn(start.plusMinutes(30).minusSeconds(1).toInstant());
        assertThat(service.getWeather(37.5666, 126.9781)).isEqualTo(cached);
        when(clock.instant()).thenReturn(start.plusMinutes(30).toInstant());
        assertThat(service.getWeather(37.5665, 126.9780))
                .isEqualTo(new WeatherResponse(Condition.RAIN, 2.0, laterObservationTime, Sky.CLOUDY));

        InOrder calls = Mockito.inOrder(client);
        calls.verify(client).getObservation(60, 127, earlierObservationTime);
        calls.verify(client).getSkyForecast(60, 127, earlierForecastTime);
        calls.verify(client).getObservation(60, 127, laterObservationTime);
        calls.verify(client).getSkyForecast(60, 127, start);
        verifyNoMoreInteractions(client);
    }

    @Test
    void 실패_응답은_1분_동안_재사용하고_만료되면_다시_조회한다() {
        Clock clock = mock(Clock.class);
        KmaWeatherClient client = mock(KmaWeatherClient.class);
        WeatherService service = new WeatherService(client, clock);
        Instant start = Instant.parse("2026-12-13T05:45:00Z");
        OffsetDateTime baseTime = OffsetDateTime.parse("2026-12-13T14:00:00+09:00");
        WeatherResponse unavailable = WeatherResponse.unavailable();
        WeatherResponse recovered = new WeatherResponse(Condition.CLEAR, 3.2, baseTime, null);
        OffsetDateTime forecastTime = baseTime.plusMinutes(30);
        when(client.getObservation(60, 127, baseTime)).thenReturn(unavailable, recovered);
        when(client.getSkyForecast(60, 127, forecastTime)).thenReturn(Sky.CLEAR);

        when(clock.instant()).thenReturn(start);
        assertThat(service.getWeather(37.5665, 126.9780)).isEqualTo(unavailable);
        when(clock.instant()).thenReturn(start.plusSeconds(59));
        assertThat(service.getWeather(37.5665, 126.9780)).isEqualTo(unavailable);
        verify(client).getObservation(60, 127, baseTime);
        verifyNoMoreInteractions(client);

        when(clock.instant()).thenReturn(start.plusSeconds(60));
        assertThat(service.getWeather(37.5665, 126.9780))
                .isEqualTo(new WeatherResponse(Condition.CLEAR, 3.2, baseTime, Sky.CLEAR));
        verify(client, times(2)).getObservation(60, 127, baseTime);
        verify(client).getSkyForecast(60, 127, forecastTime);
    }

    @Test
    void 하늘_상태가_없는_응답은_1분_뒤_다시_조회한다() {
        Clock clock = mock(Clock.class);
        KmaWeatherClient client = mock(KmaWeatherClient.class);
        WeatherService service = new WeatherService(client, clock);
        Instant start = Instant.parse("2026-12-13T05:45:00Z");
        OffsetDateTime baseTime = OffsetDateTime.parse("2026-12-13T14:00:00+09:00");
        OffsetDateTime forecastTime = baseTime.plusMinutes(30);
        WeatherResponse observation = new WeatherResponse(Condition.RAIN, 3.2, baseTime, null);
        when(client.getObservation(60, 127, baseTime)).thenReturn(observation);
        when(client.getSkyForecast(60, 127, forecastTime)).thenReturn(null, Sky.CLOUDY);

        when(clock.instant()).thenReturn(start);
        assertThat(service.getWeather(37.5665, 126.9780)).isEqualTo(observation);
        when(clock.instant()).thenReturn(start.plusSeconds(59));
        assertThat(service.getWeather(37.5666, 126.9781)).isEqualTo(observation);
        verify(client).getObservation(60, 127, baseTime);
        verify(client).getSkyForecast(60, 127, forecastTime);

        when(clock.instant()).thenReturn(start.plusSeconds(60));
        assertThat(service.getWeather(37.5665, 126.9780))
                .isEqualTo(new WeatherResponse(Condition.RAIN, 3.2, baseTime, Sky.CLOUDY));
        verify(client, times(2)).getObservation(60, 127, baseTime);
        verify(client, times(2)).getSkyForecast(60, 127, forecastTime);
    }
}
