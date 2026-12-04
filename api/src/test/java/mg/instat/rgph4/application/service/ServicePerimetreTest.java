package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.AffectationCommuneRepository;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Le rôle ne suffit pas : l'objet doit être dans le territoire de l'utilisateur. */
@ExtendWith(MockitoExtension.class)
class ServicePerimetreTest {

    @Mock EquipeRepository equipes;
    @Mock PreZdRepository preZds;
    @Mock CommuneRepository communes;
    @Mock AffectationCommuneRepository affectations;
    @Spy mg.instat.rgph4.application.port.UtilisateurCourant courant = new mg.instat.rgph4.infrastructure.security.CourantSpring();
    @InjectMocks ServicePerimetre perimetre;

    @AfterEach void fin() { SessionTest.deconnecter(); }

    private static Commune commune(String code, String district) { return Commune.builder().code(code).nom("C" + code).districtCode(district).build(); }

    @Test
    void leNationalVoitToutLePays() {
        SessionTest.connecter(Role.SUPERVISEUR_NATIONAL, null, null, null);
        assertThat(perimetre.communesVisibles()).isEmpty();
        when(communes.findById("11614")).thenReturn(Optional.of(commune("11614", "116")));
        assertThat(perimetre.communeVisible("11614").getCode()).isEqualTo("11614");
    }

    @Test
    void leRegionalVoitSaRegionEtLesCommunesDeSonEquipe() {
        SessionTest.connecter(Role.SUPERVISEUR_REGIONAL, null, "11", null);
        when(communes.findByRegion("11")).thenReturn(List.of(commune("11105", "111"), commune("11614", "116")));
        assertThat(perimetre.communesVisibles()).contains(java.util.Set.of("11105", "11614"));
        when(communes.findById("9901")).thenReturn(Optional.of(commune("9901", "9901")));
        assertThatThrownBy(() -> perimetre.communeVisible("9901")).isInstanceOf(ErreurMetier.class)
                .extracting(e -> ((ErreurMetier) e).getStatut()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void leDepartementalSansDistrictNeVoitRien() {
        SessionTest.connecter(Role.SUPERVISEUR_DEPARTEMENTAL, null, "11", null);
        assertThat(perimetre.communesVisibles()).contains(java.util.Set.of());
    }

    @Test
    void leChefNeVoitQueLesPreZdDeSonEquipe() {
        SessionTest.connecter(Role.CHEF_EQUIPE, 7L, "99", "9901");
        when(preZds.findById("9901_001")).thenReturn(Optional.of(PreZd.builder().code("9901_001").communeCode("9901").numero("001").equipeId(7L).build()));
        when(preZds.findById("9901_002")).thenReturn(Optional.of(PreZd.builder().code("9901_002").communeCode("9901").numero("002").equipeId(8L).build()));
        assertThat(perimetre.preZdVisible("9901_001").getCode()).isEqualTo("9901_001");
        assertThatThrownBy(() -> perimetre.preZdVisible("9901_002")).isInstanceOf(ErreurMetier.class).hasMessageContaining("votre équipe");
        assertThatThrownBy(() -> perimetre.preZdDuChef("9901_002")).isInstanceOf(ErreurMetier.class);
        assertThat(perimetre.preZdDuChef("9901_001").getEquipeId()).isEqualTo(7L);
    }

    @Test
    void preZdIntrouvableEnErreur404() {
        SessionTest.connecter(Role.SUPERVISEUR_NATIONAL, null, null, null);
        when(preZds.findById("x")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> perimetre.preZdVisible("x")).isInstanceOf(ErreurMetier.class)
                .extracting(e -> ((ErreurMetier) e).getStatut()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void sansSessionLAccesEstRefuse() {
        assertThatThrownBy(() -> perimetre.communesVisibles()).isInstanceOf(ErreurMetier.class)
                .extracting(e -> ((ErreurMetier) e).getStatut()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
