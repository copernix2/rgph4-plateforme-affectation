package mg.instat.rgph4.domain.service;

import org.junit.jupiter.api.Test;

import java.time.*;

import static org.assertj.core.api.Assertions.assertThat;

class CompteurEchecsConnexionTest {

    @Test
    void bloqueApresLeMaximumPuisLibereEnFinDeFenetre() {
        Instant t0 = Instant.parse("2026-12-04T08:00:00Z");
        Clock[] horloge = { Clock.fixed(t0, ZoneOffset.UTC) };
        CompteurEchecsConnexion c = new CompteurEchecsConnexion(3, Duration.ofMinutes(15), new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId z) { return this; }
            @Override public Instant instant() { return horloge[0].instant(); }
        });
        assertThat(c.blocage("z00100")).isEmpty();
        assertThat(c.echec("z00100")).isEqualTo(2);
        assertThat(c.echec("z00100")).isEqualTo(1);
        assertThat(c.blocage("z00100")).isEmpty();
        assertThat(c.echec("z00100")).isZero();
        assertThat(c.blocage("z00100")).hasValue(Duration.ofMinutes(15));
        assertThat(c.blocage("autre")).isEmpty();
        horloge[0] = Clock.fixed(t0.plus(Duration.ofMinutes(16)), ZoneOffset.UTC);
        assertThat(c.blocage("z00100")).isEmpty();
    }

    @Test
    void unSuccesRemetLeCompteurAZero() {
        CompteurEchecsConnexion c = new CompteurEchecsConnexion(2, Duration.ofMinutes(15), Clock.systemUTC());
        c.echec("a"); c.echec("a");
        assertThat(c.blocage("a")).isPresent();
        c.succes("a");
        assertThat(c.blocage("a")).isEmpty();
    }
}
