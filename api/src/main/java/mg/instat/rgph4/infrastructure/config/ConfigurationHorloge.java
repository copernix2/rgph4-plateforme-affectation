package mg.instat.rgph4.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Horloge injectable, pour que les services dépendant du temps soient testables. */
@Configuration
public class ConfigurationHorloge {
    @Bean public Clock horloge() { return Clock.systemUTC(); }
}
