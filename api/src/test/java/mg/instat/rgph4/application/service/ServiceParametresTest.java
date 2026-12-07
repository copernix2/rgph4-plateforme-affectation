package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.Parametre;
import mg.instat.rgph4.domain.entity.Phase;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.repository.ParametreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Phase par défaut réglée sur le web : lecture tolérante, changement journalisé, valeurs hors 0/1 refusées. */
@ExtendWith(MockitoExtension.class)
class ServiceParametresTest {

    private static final Instant T = Instant.parse("2026-12-07T10:00:00Z");
    @Mock ParametreRepository parametres;
    @Mock UtilisateurCourant courant;
    @Mock ServiceJournal journal;
    ServiceParametres service;

    @BeforeEach
    void init() { service = new ServiceParametres(parametres, courant, journal, Clock.fixed(T, ZoneOffset.UTC)); }

    @Test
    void terrain_si_reglage_absent_ou_illisible() {
        when(parametres.findById(Parametre.PHASE_PAR_DEFAUT)).thenReturn(Optional.empty());
        assertThat(service.phaseParDefaut()).isEqualTo(Phase.TERRAIN);
        when(parametres.findById(Parametre.PHASE_PAR_DEFAUT)).thenReturn(Optional.of(Parametre.builder().cle(Parametre.PHASE_PAR_DEFAUT).valeur("x").build()));
        assertThat(service.phaseParDefaut()).isEqualTo(Phase.TERRAIN);
    }

    @Test
    void passage_en_formation_enregistre_et_journalise() {
        Parametre p = Parametre.builder().cle(Parametre.PHASE_PAR_DEFAUT).valeur("1").modifieLe(T).build();
        when(parametres.findById(Parametre.PHASE_PAR_DEFAUT)).thenReturn(Optional.of(p));
        when(courant.utilisateur()).thenReturn(new UtilisateurSession(1L, "admin", Role.ADMIN, null, null, null));
        var vue = service.changerPhaseParDefaut(0);
        assertThat(vue.phaseParDefaut()).isZero();
        assertThat(vue.modifiePar()).isEqualTo("admin");
        assertThat(p.getValeur()).isEqualTo("0");
        verify(parametres).save(p);
        verify(journal).tracer(eq("PHASE_PAR_DEFAUT_MODIFIEE"), eq("PARAMETRE"), eq(Parametre.PHASE_PAR_DEFAUT), anyMap());
    }

    @Test
    void phase_inconnue_refusee() {
        assertThatThrownBy(() -> service.changerPhaseParDefaut(5)).isInstanceOf(ErreurMetier.class);
        verifyNoInteractions(parametres, journal);
    }
}
