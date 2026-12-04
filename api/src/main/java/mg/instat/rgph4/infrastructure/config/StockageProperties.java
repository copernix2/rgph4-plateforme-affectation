package mg.instat.rgph4.infrastructure.config;

import mg.instat.rgph4.application.port.StockageFichiers;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.nio.file.Paths;

/** Dossier où la plateforme conserve tous les paquets de cartes envoyés (toutes versions). */
@ConfigurationProperties(prefix = "app.stockage")
public record StockageProperties(String dossier) implements StockageFichiers {
    @Override public Path racine() { return Paths.get(dossier); }
}
