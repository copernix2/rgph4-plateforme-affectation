package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.domain.entity.JetonReinitialisation;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.JetonRafraichissementRepository;
import mg.instat.rgph4.domain.repository.JetonReinitialisationRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Réinitialisation par lien (G17) : réponse neutre, jeton haché à usage unique, comptes de tablette exclus. */
@ExtendWith(MockitoExtension.class)
class ServiceMotDePasseTest {

    @Mock UtilisateurRepository utilisateurs;
    @Mock JetonReinitialisationRepository jetons;
    @Mock JetonRafraichissementRepository sessions;
    @Mock ServiceUtilisateur serviceUtilisateur;
    @Mock ServiceJournal journal;
    @Mock EmetteurAlertes courriel;
    ServiceMotDePasse service;

    private static final Instant T = Instant.parse("2026-12-04T10:00:00Z");
    private final Utilisateur sup = Utilisateur.builder().id(7L).login("sup.demo").nom("RABE").prenom("Marie").email("marie@exemple.mg")
            .role(Role.SUPERVISEUR_REGIONAL).actif(true).mdpAChanger(true).build();

    @BeforeEach
    void initialiser() {
        lenient().when(courriel.canal()).thenReturn("courriel");
        lenient().when(courriel.actif()).thenReturn(true);
        service = new ServiceMotDePasse(utilisateurs, jetons, sessions, serviceUtilisateur, journal, List.of(courriel),
                Clock.fixed(T, ZoneOffset.UTC), "https://affectation.test/", 60);
    }

    @Test
    void demande_envoie_un_lien_hache_et_reste_neutre_sur_un_login_inconnu() {
        when(utilisateurs.findByLoginIgnoreCase("sup.demo")).thenReturn(Optional.of(sup));
        Vues.DemandeReinitialisation d = service.demander("SUP.demo", "10.0.0.1");
        assertThat(d.courrielDisponible()).isTrue();
        ArgumentCaptor<JetonReinitialisation> j = ArgumentCaptor.forClass(JetonReinitialisation.class);
        verify(jetons).save(j.capture());
        assertThat(j.getValue().getJetonHash()).hasSize(64);
        assertThat(j.getValue().getExpireLe()).isEqualTo(T.plusSeconds(3600));
        ArgumentCaptor<String> texte = ArgumentCaptor.forClass(String.class);
        verify(courriel).envoyer(anyString(), texte.capture(), eq(List.of("marie@exemple.mg")));
        assertThat(texte.getValue()).contains("https://affectation.test/reinitialiser?jeton=").doesNotContain(j.getValue().getJetonHash());

        when(utilisateurs.findByLoginIgnoreCase("inconnu")).thenReturn(Optional.empty());
        Vues.DemandeReinitialisation d2 = service.demander("inconnu", null);
        assertThat(d2.message()).isEqualTo(d.message());
        verify(jetons, times(1)).save(any());
    }

    @Test
    void sans_smtp_ou_pour_un_compte_tablette_rien_ne_part() {
        when(courriel.actif()).thenReturn(false);
        Vues.DemandeReinitialisation d = service.demander("sup.demo", null);
        assertThat(d.courrielDisponible()).isFalse();
        assertThat(d.message()).contains("superviseur");
        verifyNoInteractions(jetons);

        when(courriel.actif()).thenReturn(true);
        when(utilisateurs.findByLoginIgnoreCase("0123")).thenReturn(Optional.of(Utilisateur.builder().id(8L).login("0123").role(Role.AGENT).actif(true).email("a@b.mg").build()));
        service.demander("0123", null);
        verify(jetons, never()).save(any());
        verify(courriel, never()).envoyer(any(), any(), any());
    }

    @Test
    void reinitialisation_consomme_le_jeton_et_ferme_les_sessions() {
        String brut = "jeton-de-test";
        JetonReinitialisation j = JetonReinitialisation.builder().id(3L).utilisateurId(7L).jetonHash(ServiceAuth.hacher(brut)).expireLe(T.plusSeconds(60)).build();
        when(jetons.findByJetonHash(ServiceAuth.hacher(brut))).thenReturn(Optional.of(j));
        when(utilisateurs.findById(7L)).thenReturn(Optional.of(sup));
        assertThat(service.verifier(brut).valide()).isTrue();
        assertThat(service.verifier(brut).login()).isEqualTo("sup.demo");

        service.reinitialiser(brut, "NouveauMdp2026!");
        verify(serviceUtilisateur).appliquerMotDePasse(sup, "NouveauMdp2026!");
        assertThat(sup.isMdpAChanger()).isFalse();
        assertThat(j.getUtiliseLe()).isEqualTo(T);
        verify(sessions).revoquerTous(7L);

        assertThat(service.verifier(brut).valide()).isFalse();
        assertThatThrownBy(() -> service.reinitialiser(brut, "AutreMdp2026!")).isInstanceOf(ErreurMetier.class);
        JetonReinitialisation expire = JetonReinitialisation.builder().utilisateurId(7L).jetonHash(ServiceAuth.hacher("vieux")).expireLe(T.minusSeconds(1)).build();
        when(jetons.findByJetonHash(ServiceAuth.hacher("vieux"))).thenReturn(Optional.of(expire));
        assertThat(service.verifier("vieux").valide()).isFalse();
    }
}
