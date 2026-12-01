package mg.instat.rgph4.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dossier où la plateforme conserve tous les paquets de cartes envoyés (toutes versions). */
@ConfigurationProperties(prefix = "app.stockage")
public record StockageProperties(String dossier) {}
