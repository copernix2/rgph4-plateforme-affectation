package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.LigneAppareil;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.SourceAvancement;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Appareils : changement d'appareil, appareil partagé, version déposée par l'appli comparée à la version attendue. */
@ExtendWith(MockitoExtension.class)
class ServiceAppareilsTest {

    @Mock UtilisateurRepository utilisateurs;
    @Mock EquipeRepository equipes;
    @Mock SourceAvancement sources;
    @Mock PasserelleCsweb csweb;
    @Mock ServicePerimetre perimetre;
    ServiceAppareils service;

    @BeforeEach void initialiser() { service = new ServiceAppareils(utilisateurs, equipes, sources, csweb, perimetre, "8.0.3"); }

    private static Utilisateur tablette(String login, Role r) {
        return Utilisateur.builder().id((long) login.hashCode()).login(login).nom("N").role(r).equipeId(1L).motDePasse("x").actif(true).build();
    }

    @Test
    void changements_partages_et_versions() {
        when(perimetre.equipesVisibles()).thenReturn(List.of(Equipe.builder().id(1L).code("EQ-D01").nom("E").build()));
        when(utilisateurs.findByEquipeIdIsNotNullOrderByNom()).thenReturn(List.of(tablette("100100", Role.CHEF_EQUIPE), tablette("100101", Role.AGENT), tablette("100102", Role.AGENT)));
        Instant t1 = Instant.parse("2026-12-01T08:00:00Z"), t2 = Instant.parse("2026-12-03T08:00:00Z"), t3 = Instant.parse("2026-12-04T08:00:00Z");
        when(sources.appareils()).thenReturn(List.of(new LigneAppareil("100100", "AAA", t1, t2, 5), new LigneAppareil("100100", "BBB", t3, t3, 1),
                new LigneAppareil("100101", "BBB", t1, t2, 3)));
        when(sources.situationSynchros()).thenReturn(SituationSource.DISPONIBLE);
        when(csweb.actif()).thenReturn(true);
        when(csweb.fichiersPresents(ServiceAppareils.DOSSIER_VERSIONS)).thenReturn(Set.of("100100_8.0.1.txt", "100100_8.0.3.txt", "100101_8.0.1.txt", "autre.json"));

        Vues.TableauAppareils t = service.tableau();

        assertThat(t.source()).isEqualTo(SituationSource.Etat.DISPONIBLE);
        assertThat(t.tablettes()).isEqualTo(3);
        assertThat(t.jamaisSynchronisees()).isEqualTo(1);
        assertThat(t.changementsAppareil()).isEqualTo(1);
        assertThat(t.appareilsPartages()).isEqualTo(2);
        assertThat(t.enRetardDeMiseAJour()).isEqualTo(1);
        assertThat(t.versionsInconnues()).isEqualTo(1);
        Vues.AppareilVue chef = t.lignes().stream().filter(l -> l.login().equals("100100")).findFirst().orElseThrow();
        assertThat(chef.appareilCourant()).isEqualTo("BBB");
        assertThat(chef.appareils()).containsExactly("BBB", "AAA");
        assertThat(chef.partageAvec()).containsExactly("100101");
        assertThat(chef.nbSynchros()).isEqualTo(6);
        assertThat(chef.version()).isEqualTo("8.0.3");
        assertThat(chef.aJour()).isTrue();
        Vues.AppareilVue agent = t.lignes().stream().filter(l -> l.login().equals("100101")).findFirst().orElseThrow();
        assertThat(agent.aJour()).isFalse();
        assertThat(agent.partageAvec()).containsExactly("100100");
    }

    @Test
    void comparaison_de_versions_par_segment() {
        assertThat(ServiceAppareils.comparer("8.0.10", "8.0.9")).isPositive();
        assertThat(ServiceAppareils.comparer("8.1", "8.0.9")).isPositive();
        assertThat(ServiceAppareils.comparer("2026.12.1", "2026.12.1")).isZero();
    }
}
