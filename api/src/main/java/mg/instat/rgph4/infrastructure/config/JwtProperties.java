package mg.instat.rgph4.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Durées en millisecondes. */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, long expiration, long refreshExpiration) {}
