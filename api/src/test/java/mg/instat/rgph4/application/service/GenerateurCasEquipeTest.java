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
        DispositionCspro com = new DispositionCspro(DictionnairesCarto2027.COMMUNE,
                List.of(new DispositionCspro.Item("COM_PHASE", 1, true, 0, false), new DispositionCspro.Item("COM_EQUIPE", 3, true, 0, false), new DispositionCspro.Item("COM_CODE", 5, true, 0, false)),
                List.of(new DispositionCspro.Enregistrement("COM1", "1", 1, List.of(
                        new DispositionCspro.Item("LCOM11", 15, true, 0, false), new DispositionCspro.Item("IDREG", 2, true, 0, false),
                        new DispositionCspro.Item("COM_POP_PROJ", 8, false, 0, true), new DispositionCspro.Item("COM15", 1, false, 0, false)))));
        Map<String, DispositionCspro> d = new LinkedHashMap<>();
        for (String f : List.of("REF_PREZD.dcf", "BATI.dcf", "AFFECT.dcf", "EQUIPE_TERRAIN.dcf")) { DispositionCspro x = LecteurDictionnaireCspro.depuisRessource(f); d.put(x.nom(), x); }
        d.put(DictionnairesCarto2027.COMMUNE, com);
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
        assertThat(c.texte()).isEqualTo("1" + "000111105" + String.format("%-15s", "Analamanga") + "11" + "00098500" + " ");
        // équipe désactivée : plus de cahier voulu (le cas déjà écrit reste dans CSWeb, voir ServiceCasCsweb)
        when(equipes.findById(1L)).thenReturn(Optional.of(Equipe.builder().id(1L).code("001").phase(0).actif(false).build()));
        assertThat(g.generer(1L, avertissements)).isEmpty();
    }
}
