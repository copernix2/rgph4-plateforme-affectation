package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Fiches de visite (G10) : contrôles de saisie, auteur seul (ou admin) pour modifier. */
@ExtendWith(MockitoExtension.class)
class ServiceVisitesTest {

    @Mock VisiteControleRepository visites;
    @Mock EquipeRepository equipes;
    @Mock PreZdRepository preZds;
    @Mock IlotRepository ilots;
    @Mock UtilisateurRepository utilisateurs;
    @Mock ServicePerimetre perimetre;
    @Mock UtilisateurCourant courant;
    @Mock ServiceJournal journal;
    ServiceVisites service;

    private static final Instant T = Instant.parse("2026-12-04T10:00:00Z");
    private static final UtilisateurSession CONTROLEUR = new UtilisateurSession(4L, "controleur.demo", Role.CONTROLEUR, null, "99", "9901");
    private final Equipe equipe = Equipe.builder().id(5L).code("EQ-D01").regionCode("99").districtCode("9901").build();

    @BeforeEach
    void initialiser() {
        service = new ServiceVisites(visites, equipes, preZds, ilots, utilisateurs, perimetre, courant, journal, Clock.fixed(T, ZoneOffset.UTC));
        lenient().when(equipes.findAll()).thenReturn(List.of(equipe));
        lenient().when(utilisateurs.findAll()).thenReturn(List.of(Utilisateur.builder().login("controleur.demo").nom("RAKOTO").prenom("Hery").role(Role.CONTROLEUR).build()));
        lenient().when(visites.save(any())).thenAnswer(i -> { VisiteControle v = i.getArgument(0); v.setId(9L); return v; });
    }

    @Test
    void creation_avec_pre_zd_et_ilots_verifies() {
        when(courant.utilisateur()).thenReturn(CONTROLEUR);
        when(perimetre.equipeVisible(5L)).thenReturn(equipe);
        when(preZds.findById("9901_001")).thenReturn(Optional.of(PreZd.builder().code("9901_001").communeCode("9901").equipeId(5L).build()));
        when(ilots.findByPreZdCodeOrderByNumero("9901_001")).thenReturn(List.of(Ilot.builder().numero("001").build(), Ilot.builder().numero("002").build()));
        Vues.VisiteVue v = service.creer(new Requetes.Visite(5L, "9901_001", LocalDate.parse("2026-12-03"), List.of("001", " 002 ", "001"), 12, true, " RAS, cartes à jour ", null));
        assertThat(v.equipeCode()).isEqualTo("EQ-D01"); assertThat(v.controleurNom()).isEqualTo("Hery RAKOTO");
        assertThat(v.ilotsVerifies()).containsExactly("001", "002"); assertThat(v.constats()).isEqualTo("RAS, cartes à jour"); assertThat(v.creeLe()).isEqualTo(T);
        verify(journal).tracer(eq("VISITE_CREEE"), eq("EQUIPE"), eq(5L), anyMap());
    }

    @Test
    void controles_de_saisie() {
        when(courant.utilisateur()).thenReturn(CONTROLEUR);
        when(perimetre.equipeVisible(5L)).thenReturn(equipe);
        assertThatThrownBy(() -> service.creer(new Requetes.Visite(5L, null, LocalDate.parse("2026-12-20"), null, null, null, "x", null))).isInstanceOf(ErreurMetier.class).hasMessageContaining("futur");
        assertThatThrownBy(() -> service.creer(new Requetes.Visite(5L, null, LocalDate.parse("2026-12-03"), List.of("001"), null, null, "x", null))).isInstanceOf(ErreurMetier.class).hasMessageContaining("Indiquez la pré-ZD");
        when(preZds.findById("9902_001")).thenReturn(Optional.of(PreZd.builder().code("9902_001").communeCode("9902").equipeId(6L).build()));
        assertThatThrownBy(() -> service.creer(new Requetes.Visite(5L, "9902_001", LocalDate.parse("2026-12-03"), null, null, null, "x", null))).isInstanceOf(ErreurMetier.class).hasMessageContaining("n'est pas affectée");
        when(preZds.findById("9901_001")).thenReturn(Optional.of(PreZd.builder().code("9901_001").communeCode("9901").equipeId(5L).build()));
        when(ilots.findByPreZdCodeOrderByNumero("9901_001")).thenReturn(List.of(Ilot.builder().numero("001").build()));
        assertThatThrownBy(() -> service.creer(new Requetes.Visite(5L, "9901_001", LocalDate.parse("2026-12-03"), List.of("009"), null, null, "x", null))).isInstanceOf(ErreurMetier.class).hasMessageContaining("Îlot 009");
        verify(visites, never()).save(any());
    }

    @Test
    void seul_l_auteur_ou_l_admin_modifie_ou_supprime() {
        VisiteControle v = VisiteControle.builder().id(9L).equipeId(5L).controleurLogin("autre").dateVisite(LocalDate.parse("2026-12-01")).constats("c").build();
        when(visites.findById(9L)).thenReturn(Optional.of(v));
        when(perimetre.equipeVisible(5L)).thenReturn(equipe);
        when(courant.utilisateur()).thenReturn(CONTROLEUR);
        assertThatThrownBy(() -> service.supprimer(9L)).isInstanceOf(ErreurMetier.class).hasMessageContaining("auteur");
        when(courant.utilisateur()).thenReturn(new UtilisateurSession(1L, "admin", Role.ADMIN, null, null, null));
        Vues.VisiteVue m = service.modifier(9L, new Requetes.Visite(5L, null, LocalDate.parse("2026-12-02"), null, 3, false, "corrigé", "revoir la limite nord"));
        assertThat(m.dateVisite()).isEqualTo(LocalDate.parse("2026-12-02")); assertThat(m.conforme()).isFalse(); assertThat(m.modifieLe()).isEqualTo(T);
        service.supprimer(9L);
        verify(visites).delete(v);
    }
}
