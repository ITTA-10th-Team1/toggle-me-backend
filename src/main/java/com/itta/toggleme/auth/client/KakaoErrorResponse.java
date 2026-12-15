package com.itta.toggleme.auth.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.io.IOException;
import org.slf4j.Logger;
import org.springframework.http.client.ClientHttpResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@JsonIgnoreProperties(ignoreUnknown = true)
record KakaoErrorResponse(Integer code) {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    static <T> T read(ClientHttpResponse response, Class<T> responseType) {
        try {
            return JSON_MAPPER.readValue(response.getBody(), responseType);
        } catch (JacksonException | IOException e) {
            return null;
        }
    }

    static void logFailure(Logger log, String operation, int status, ClientHttpResponse response) {
        KakaoErrorResponse error = read(response, KakaoErrorResponse.class);
        String codeField = error == null || error.code() == null ? "" : " code=" + error.code();
        log.warn("Kakao {} failed status={}{}", operation, status, codeField);
    }
}
