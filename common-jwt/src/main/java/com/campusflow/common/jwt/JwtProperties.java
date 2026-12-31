package com.campusflow.common.jwt;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "campusflow.security.jwt")
// Propriétés campusflow.security.jwt : secret de signature partagé et durée de vie du jeton (24 h par défaut).
public class JwtProperties {

    private String secret;
    private long expirationMs = 86_400_000L;
}
