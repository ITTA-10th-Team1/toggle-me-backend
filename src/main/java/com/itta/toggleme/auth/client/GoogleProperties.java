package com.itta.toggleme.auth.client;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

// clientIds: 구글 로그인 토큰(ID 토큰)을 받아 줄 앱의 OAuth 클라이언트 ID 목록. 웹·iOS·Android가 각각 ID를 가지면 모두 넣는다.
//            비어 있으면 모든 구글 로그인을 거부한다
@ConfigurationProperties(prefix = "google")
public record GoogleProperties(
        List<String> clientIds
) {

    public GoogleProperties {
        clientIds = clientIds == null ? List.of() : clientIds.stream().filter(id -> !id.isBlank()).toList();
    }
}
