package com.campusflow.common.jwt;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "campusflow.security.jwt")
public class JwtProperties {

    private String secret;
    private long expirationMs = 86_400_000L;
}
