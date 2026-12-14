package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.dto.Vues.EtatControle;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.SourceAvancement;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Le feu « prêt pour le terrain » : rouge dès qu'un prérequis manque, orange sur réserve seulement, vert sinon. */
@ExtendWith(MockitoExtension.class)
class ServicePreparationTest {

    @Mock CommuneRepository communes;
    @Mock DistrictRepository districts;
    @Mock PreZdRepository preZds;
    @Mock IlotRepository ilots;
    @Mock AffectationCommuneRepository affectations;
    @Mock EquipeRepository equipes;
    @Mock UtilisateurRepository utilisateurs;
    @Mock PaquetCarteRepository paquets;
    @Mock SourceAvancement sources;
    @Mock PasserelleCsweb csweb;
    @Mock ServicePerimetre perimetre;
    @InjectMocks ServicePreparation service;

    private static final Commune C = Commune.builder().code("11614").nom("Masindray").districtCode("116").build();

    private Utilisateur tablette(long id, Role r, boolean synchro) {
        return Utilisateur.builder().id(id).login(r == Role.CHEF_EQUIPE ? "100100" : "1001" + id).nom("N").role(r).equipeId(1L).motDePasse("x")
                .cswebSynchroLe(synchro ? Instant.now() : null).build();
    }

    private PaquetCarte paquet(TypePaquet t, String preZd, EtatDepot depot) {
        return PaquetCarte.builder().type(t).communeCode("11614").preZdCode(preZd).version(1).nomFichier(t + "_" + preZd + "_" + depot).tailleOctets(1L)
                .md5("m").sha256("s").statut(StatutPaquet.PUBLIE).cheminStockage("/x").creePar("t").depotCsweb(depot).build();
    }

    private void base(boolean toutAffecte) {
        when(perimetre.communeVisible("11614")).thenReturn(C);
        when(districts.findAll()).thenReturn(List.of(District.builder().code("116").nom("D").regionCode("1").build()));
        when(preZds.findByCommuneCodeInOrderByCode(any())).thenReturn(List.of(
                PreZd.builder().code("11614_001").communeCode("11614").numero("001").equipeId(1L).build(),
                PreZd.builder().code("11614_002").communeCode("11614").numero("002").equipeId(toutAffecte ? 1L : null).build()));
        when(affectations.findByCommuneCodeIn(any())).thenReturn(List.of(AffectationCommune.builder().communeCode("11614").equipeId(1L).affectePar("t").build()));
        when(equipes.findAllById(any())).thenReturn(List.of(Equipe.builder().id(1L).code("001").nom("E").build()));
        when(utilisateurs.findByEquipeIdIsNotNullOrderByNom()).thenReturn(List.of(tablette(10, Role.CHEF_EQUIPE, true), tablette(11, Role.AGENT, true)));
        when(ilots.findByPreZdCodeIn(any())).thenReturn(List.of(Ilot.builder().preZdCode("11614_001").numero("0001").avecGeometrie(true).build()));
        when(csweb.actif()).thenReturn(true);
    }

    @Test
    void vert_quandToutEstEnPlace() {
        base(true);
        when(paquets.findByStatutAndCommuneCodeIn(any(), any())).thenReturn(List.of(
                paquet(TypePaquet.RASTER_PREZD, "11614_001", EtatDepot.DEPOSE), paquet(TypePaquet.RASTER_PREZD, "11614_002", EtatDepot.DEPOSE),
                paquet(TypePaquet.LIMITE_PREZD, "11614_001", EtatDepot.DEPOSE), paquet(TypePaquet.LIMITE_PREZD, "11614_002", EtatDepot.DEPOSE),
                paquet(TypePaquet.LIMITE_ILOT, "11614_001", EtatDepot.DEPOSE), paquet(TypePaquet.LIMITE_ILOT, "11614_002", EtatDepot.DEPOSE),
                paquet(TypePaquet.CARTE_COMMUNE, null, EtatDepot.DEPOSE)));
        when(sources.situationSynchros()).thenReturn(SituationSource.DISPONIBLE);
        when(sources.dernieresSynchros()).thenReturn(Map.of("100100", Instant.now(), "100111", Instant.now()));
        when(preZds.codesAvecLimite()).thenReturn(List.of("11614_001", "11614_002")); // limites en base → envoyées dans REF_PREZD
        // la pré-ZD 002 n'a pas d'îlot chargé : réserve sur les limites d'îlots seulement
        Vues.PreparationCommune p = service.commune("11614");
        assertThat(p.controles()).extracting(Vues.ControlePreparation::cle, Vues.ControlePreparation::etat).contains(
                org.assertj.core.groups.Tuple.tuple("equipe", EtatControle.OK), org.assertj.core.groups.Tuple.tuple("comptes", EtatControle.OK),
                org.assertj.core.groups.Tuple.tuple("cartes", EtatControle.OK), org.assertj.core.groups.Tuple.tuple("limites", EtatControle.OK),
                org.assertj.core.groups.Tuple.tuple("ilots", EtatControle.ATTENTION), org.assertj.core.groups.Tuple.tuple("carteCommune", EtatControle.OK),
                org.assertj.core.groups.Tuple.tuple("synchro", EtatControle.OK));
        assertThat(p.feu()).isEqualTo(Vues.Feu.ORANGE);
        assertThat(p.nbManques()).isZero();
    }

    @Test
    void rouge_quandUnePreZdNestPasAffecteeOuUneCarteManque() {
        base(false);
        when(paquets.findByStatutAndCommuneCodeIn(any(), any())).thenReturn(List.of(paquet(TypePaquet.RASTER_PREZD, "11614_001", EtatDepot.EN_ATTENTE)));
        when(sources.situationSynchros()).thenReturn(SituationSource.NON_CONFIGUREE);
        Vues.PreparationCommune p = service.commune("11614");
        assertThat(p.feu()).isEqualTo(Vues.Feu.ROUGE);
        Map<String, Vues.ControlePreparation> parCle = p.controles().stream().collect(java.util.stream.Collectors.toMap(Vues.ControlePreparation::cle, x -> x));
        assertThat(parCle.get("equipe").etat()).isEqualTo(EtatControle.MANQUE);
        assertThat(parCle.get("equipe").elements()).containsExactly("11614_002");
        assertThat(parCle.get("cartes").etat()).isEqualTo(EtatControle.MANQUE);
        assertThat(parCle.get("cartes").detail()).contains("sans fichier publié");
        assertThat(parCle.get("synchro").etat()).isEqualTo(EtatControle.ATTENTION);
        assertThat(parCle.get("carteCommune").etat()).isEqualTo(EtatControle.ATTENTION);
    }

    @Test
    void compteNonCreeDansCswebEtTabletteJamaisSynchronisee() {
        base(true);
        when(utilisateurs.findByEquipeIdIsNotNullOrderByNom()).thenReturn(List.of(tablette(10, Role.CHEF_EQUIPE, true), tablette(11, Role.AGENT, false)));
        when(paquets.findByStatutAndCommuneCodeIn(any(), any())).thenReturn(List.of());
        when(sources.situationSynchros()).thenReturn(SituationSource.DISPONIBLE);
        when(sources.dernieresSynchros()).thenReturn(Map.of("100100", Instant.now()));
        Map<String, Vues.ControlePreparation> parCle = service.commune("11614").controles().stream().collect(java.util.stream.Collectors.toMap(Vues.ControlePreparation::cle, x -> x));
        assertThat(parCle.get("comptes").etat()).isEqualTo(EtatControle.MANQUE);
        assertThat(parCle.get("comptes").elements()).containsExactly("100111");
        assertThat(parCle.get("synchro").elements()).containsExactly("100111");
    }

    @Test
    void listeDuPerimetre_lesMoinsPretesDabord() {
        when(perimetre.communesVisibles()).thenReturn(Optional.empty());
        Commune autre = Commune.builder().code("11105").nom("5e arrondissement").districtCode("111").build();
        when(communes.findAll()).thenReturn(List.of(C, autre));
        when(districts.findAll()).thenReturn(List.of());
        when(preZds.findByCommuneCodeInOrderByCode(any())).thenReturn(List.of());
        when(affectations.findByCommuneCodeIn(any())).thenReturn(List.of());
        when(equipes.findAllById(any())).thenReturn(List.of());
        when(utilisateurs.findByEquipeIdIsNotNullOrderByNom()).thenReturn(List.of());
        when(paquets.findByStatutAndCommuneCodeIn(any(), any())).thenReturn(List.of());
        when(sources.situationSynchros()).thenReturn(SituationSource.NON_CONFIGUREE);
        List<Vues.PreparationCommune> l = service.communes();
        assertThat(l).extracting(Vues.PreparationCommune::code).containsExactly("11105", "11614");
        assertThat(l).allMatch(p -> p.feu() == Vues.Feu.ROUGE);
    }
}
