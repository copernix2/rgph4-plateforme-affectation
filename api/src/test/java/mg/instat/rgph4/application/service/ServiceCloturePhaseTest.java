package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Clôture de la phase de formation (G4) : aperçu, libération des zones, suppression des comptes, archive et journal. */
@ExtendWith(MockitoExtension.class)
class ServiceCloturePhaseTest {

    @Mock EquipeRepository equipes;
    @Mock UtilisateurRepository utilisateurs;
    @Mock AffectationCommuneRepository affectations;
    @Mock PreZdRepository preZds;
    @Mock IlotRepository ilots;
    @Mock DecoupageRepository decoupages;
    @Mock ServiceEquipe serviceEquipe;
    @Mock StockageFichiers stockage;
    @Mock UtilisateurCourant courant;
    @Mock ServiceJournal journal;
    @TempDir Path racine;
    ServiceCloturePhase service;

    private static final Instant T = Instant.parse("2026-12-04T10:00:00Z");

    @BeforeEach
    void initialiser() {
        service = new ServiceCloturePhase(equipes, utilisateurs, affectations, preZds, ilots, decoupages, serviceEquipe, stockage, courant, journal,
                new ObjectMapper(), Clock.fixed(T, ZoneOffset.UTC));
    }

    @Test
    void sans_equipe_de_formation_rien_a_clore() {
        when(equipes.findByPhaseOrderByCode(0)).thenReturn(List.of());
        assertThat(service.apercu().equipes()).isZero();
        assertThatThrownBy(() -> service.clore()).isInstanceOf(ErreurMetier.class).hasMessageContaining("rien à clore");
        verifyNoInteractions(journal);
    }

    @Test
    @SuppressWarnings("unchecked")
    void cloture_libere_les_zones_supprime_les_comptes_archive_et_journalise() throws Exception {
        Equipe e = Equipe.builder().id(5L).code("001").nom("RASOA").phase(0).regionCode("99").build();
        Utilisateur chef = Utilisateur.builder().id(50L).login("000100").nom("RASOA").prenom("Lala").role(Role.CHEF_EQUIPE).equipeId(5L).build();
        Utilisateur agent = Utilisateur.builder().id(51L).login("000101").nom("RABE").prenom("Marie").role(Role.AGENT).equipeId(5L).build();
        PreZd p = PreZd.builder().code("9901_001").communeCode("9901").equipeId(5L).statut(StatutPreZd.EN_COURS).affectePar("admin").affecteLe(T).build();
        Ilot i1 = Ilot.builder().id(1L).preZdCode("9901_001").numero("001").agentId(51L).statut(StatutIlot.EN_COURS).build();
        Ilot i2 = Ilot.builder().id(2L).preZdCode("9901_001").numero("002").build();
        Decoupage d = Decoupage.builder().id(9L).equipeId(5L).communeCode("9901").version(1).soumisPar("000100").soumisLe(T).build();
        d.getZds().add(Zd.builder().decoupage(d).numero("1").ilots(new String[]{"9901001001", "9901001002"}).menages(50).build());
        AffectationCommune ac = AffectationCommune.builder().id(3L).communeCode("9901").equipeId(5L).affectePar("admin").build();
        when(equipes.findByPhaseOrderByCode(0)).thenReturn(List.of(e));
        when(utilisateurs.findByEquipeIdOrderByNom(5L)).thenReturn(List.of(chef, agent));
        when(affectations.findByEquipeId(5L)).thenReturn(List.of(ac));
        when(preZds.findByEquipeIdOrderByCode(5L)).thenReturn(List.of(p));
        when(ilots.findByPreZdCodeOrderByNumero("9901_001")).thenReturn(List.of(i1, i2));
        when(decoupages.findByEquipeIdOrderByCommuneCodeAscVersionDesc(5L)).thenReturn(List.of(d));
        when(stockage.racine()).thenReturn(racine);
        when(courant.utilisateur()).thenReturn(new UtilisateurSession(1L, "admin", Role.ADMIN, null, null, null));

        Vues.ApercuPhaseFormation a = service.apercu();
        assertThat(a).isEqualTo(new Vues.ApercuPhaseFormation(1, 2, 1, 1, 1, 1, List.of("001")));

        Vues.BilanPhaseFormation b = service.clore();
        assertThat(b.touche()).isEqualTo(a);
        assertThat(b.archive()).isEqualTo("archives/phase0_20261204_100000.json");
        assertThat(b.closPar()).isEqualTo("admin");
        String archive = Files.readString(racine.resolve(b.archive()));
        assertThat(archive).contains("\"login\" : \"000100\"").contains("\"code\" : \"9901_001\"").contains("\"numero\" : \"001\"").contains("\"menages\" : 50");
        assertThat(p.getEquipeId()).isNull(); assertThat(p.getStatut()).isEqualTo(StatutPreZd.A_AFFECTER); assertThat(p.getAffectePar()).isNull();
        assertThat(i1.getAgentId()).isNull(); assertThat(i1.getStatut()).isEqualTo(StatutIlot.A_FAIRE);
        verify(decoupages).deleteAll(List.of(d));
        verify(affectations).deleteAll(List.of(ac));
        verify(serviceEquipe).supprimerCompte(chef);
        verify(serviceEquipe).supprimerCompte(agent);
        verify(equipes).delete(e);
        verify(journal).tracer(eq("PHASE_FORMATION_CLOSE"), eq("PHASE"), eq(0), argThat((Map<String, Object> m) -> List.of("001").equals(m.get("equipes")) && Integer.valueOf(2).equals(m.get("comptes"))));
    }
}
