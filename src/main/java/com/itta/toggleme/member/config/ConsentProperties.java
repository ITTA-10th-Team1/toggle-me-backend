package com.itta.toggleme.member.config;

import com.itta.toggleme.member.domain.ConsentType;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "consent")
public record ConsentProperties(Map<ConsentType, String> versions) {

    public ConsentProperties {
        for (ConsentType type : ConsentType.values()) {
            String version = versions == null ? null : versions.get(type);
            if (version == null || version.isBlank() || version.length() > 20) {
                throw new IllegalArgumentException("동의 버전은 1~20자여야 합니다. 종류 " + type);
            }
        }
        versions = Map.copyOf(versions);
    }
}
