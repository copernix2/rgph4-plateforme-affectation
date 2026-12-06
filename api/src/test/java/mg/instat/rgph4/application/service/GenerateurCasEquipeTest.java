package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Cahier commune : un cas par commune affectée, clé phase + équipe + commune, seuls les items de la plateforme renseignés dans COM1. */
class GenerateurCasEquipeTest {

    @Test
    void cahierCommuneParCommuneAffectee() {
        Map<String, DispositionCspro> d = new LinkedHashMap<>();
        for (String f : List.of("REF_PREZD.dcf", "BATI.dcf", "AFFECT.dcf", "EQUIPE_TERRAIN.dcf", "CAHIER_COMMUNE.dcf")) { DispositionCspro x = LecteurDictionnaireCspro.depuisRessource(f); d.put(x.nom(), x); }
        EquipeRepository equipes = mock(EquipeRepository.class); UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
        PreZdRepository preZds = mock(PreZdRepository.class); CommuneRepository communes = mock(CommuneRepository.class);
        DistrictRepository districts = mock(DistrictRepository.class); RegionRepository regions = mock(RegionRepository.class);
        AffectationCommuneRepository affectations = mock(AffectationCommuneRepository.class);
        when(equipes.findById(1L)).thenReturn(Optional.of(Equipe.builder().id(1L).code("001").phase(0).actif(true).build()));
        when(utilisateurs.findByEquipeIdOrderByNom(1L)).thenReturn(List.of());
        when(preZds.findByEquipeIdOrderByCode(1L)).thenReturn(List.of());
        when(affectations.findByEquipeId(1L)).thenReturn(List.of(AffectationCommune.builder().communeCode("11105").equipeId(1L).build()));
        when(communes.findById("11105")).thenReturn(Optional.of(Commune.builder().code("11105").nom("5e Arrondissement").districtCode("111").populationProjetee(98500).build()));
        when(districts.findById("111")).thenReturn(Optional.of(District.builder().code("111").nom("Antananarivo Renivohitra").regionCode("11").build()));
        when(regions.findById("11")).thenReturn(Optional.of(Region.builder().code("11").nom("Analamanga").build()));
        GenerateurCasEquipe g = new GenerateurCasEquipe(new DictionnairesCarto2027(d, Map.of()), equipes, utilisateurs, preZds, communes, districts, regions,
                mock(IlotRepository.class), mock(LocaliteRepository.class), mock(PaquetCarteRepository.class), mock(DecoupageRepository.class), affectations,
                mock(JdbcTemplate.class), "Indian/Antananarivo");
        List<String> avertissements = new ArrayList<>();
        List<GenerateurCasEquipe.CasVoulu> voulus = g.generer(1L, avertissements);
        assertThat(avertissements).isEmpty();
        assertThat(voulus).hasSize(1);
        GenerateurCasEquipe.CasVoulu c = voulus.get(0);
        assertThat(c.dictionnaire()).isEqualTo(DictionnairesCarto2027.COMMUNE);
        assertThat(c.cle()).isEqualTo("000111105");
        // CAHIER_COMMUNE.dcf final : COM_PHASE a1@2, COM_EQUIPE a3@3, COM_COMMUNE a5@6 ; COM11-14 (5) laissés au chef, LCOM11 a15@16 province,
        // IDREG n2@31, LCOM12 a20@33 région, IDDIS n3@53, LCOM13 a25@56 district (tronqué à 25), IDCOM n5@81, LCOM14 a30@86, COM_POP_PROJ n8@116
        String t = c.texte();
        assertThat(t.split("\n")).hasSize(1);
        assertThat(t.substring(0, 10)).isEqualTo("1000111105");
        assertThat(t.substring(10, 15)).isEqualTo("     ");
        assertThat(t.substring(15, 30)).isEqualTo(String.format("%-15s", "Antananarivo"));
        assertThat(t.substring(30, 32)).isEqualTo("11");
        assertThat(t.substring(32, 52)).isEqualTo(String.format("%-20s", "Analamanga"));
        assertThat(t.substring(52, 55)).isEqualTo("111");
        assertThat(t.substring(55, 80)).isEqualTo("Antananarivo Renivohitra ");
        assertThat(t.substring(80, 85)).isEqualTo("11105");
        assertThat(t.substring(85, 115)).isEqualTo(String.format("%-30s", "5e Arrondissement"));
        assertThat(t.substring(115, 123)).isEqualTo("00098500");
        assertThat(t.substring(123).trim()).isEmpty();
        // équipe désactivée : plus de cahier voulu (le cas déjà écrit reste dans CSWeb, voir ServiceCasCsweb)
        when(equipes.findById(1L)).thenReturn(Optional.of(Equipe.builder().id(1L).code("001").phase(0).actif(false).build()));
        assertThat(g.generer(1L, avertissements)).isEmpty();
    }
}
