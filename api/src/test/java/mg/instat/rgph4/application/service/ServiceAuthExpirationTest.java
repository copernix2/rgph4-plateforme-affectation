package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Expiration des mots de passe initiaux (G17) : seuls les comptes web avec le drapeau « à changer » sont concernés. */
class ServiceAuthExpirationTest {

    private ServiceAuth service() {
        return new ServiceAuth(null, null, null, null, null, null, null, null, null, Mockito.mock(mg.instat.rgph4.domain.service.CompteurEchecsConnexion.class));
    }

    @Test
    void initial_non_change_apres_14_jours_expire_sinon_non() {
        ServiceAuth s = service();
        Instant vieux = Instant.now().minus(Duration.ofDays(15));
        assertThat(s.motDePasseInitialExpire(Utilisateur.builder().role(Role.ADMIN).mdpAChanger(true).mdpModifieLe(vieux).build())).isTrue();
        assertThat(s.motDePasseInitialExpire(Utilisateur.builder().role(Role.ADMIN).mdpAChanger(true).creeLe(vieux).build())).isTrue();
        assertThat(s.motDePasseInitialExpire(Utilisateur.builder().role(Role.ADMIN).mdpAChanger(true).mdpModifieLe(Instant.now().minus(Duration.ofDays(3))).build())).isFalse();
        assertThat(s.motDePasseInitialExpire(Utilisateur.builder().role(Role.ADMIN).mdpAChanger(false).mdpModifieLe(vieux).build())).isFalse();
    }
}
