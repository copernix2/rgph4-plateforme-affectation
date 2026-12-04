package mg.instat.rgph4.infrastructure.config;

import mg.instat.rgph4.domain.service.CompteurEchecsConnexion;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

/** Compteur d'échecs de connexion partagé (ServiceAuth le remplit, la page Utilisateurs montre et lève les verrous). */
@Configuration
public class ConfigurationConnexion {
    /** 10 échecs par login ou par adresse en 15 minutes, puis refus (429) jusqu'à la fin de la fenêtre. */
    @Bean public CompteurEchecsConnexion compteurEchecsConnexion(Clock horloge) { return new CompteurEchecsConnexion(10, 50, Duration.ofMinutes(15), horloge); }
}
