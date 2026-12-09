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
        // CAHIER_COMMUNE.dcf final (06/12, clé sans phase) : COM_EQUIPE a4@2 = ZXXX, COM_COMMUNE a5@6 ; COM11-14 (5) laissés au chef, LCOM11 a15@16 province,
        // Règle d'Oumar du 09/12 : codes administratifs en alpha. IDREG a2, LCOM12 a20 région, IDDIS a3, LCOM13 a25 district (tronqué à 25), IDCOM a5, LCOM14 a30, COM_POP_PROJ n8 ; cas en JSON CSPro 8
        com.fasterxml.jackson.databind.JsonNode j; try { j = new com.fasterxml.jackson.databind.ObjectMapper().readTree(c.texte()); } catch (Exception ex) { throw new AssertionError(ex); }
        assertThat(j.get("id").get("COM_EQUIPE").asText()).isEqualTo("0001");
        assertThat(j.get("id").get("COM_COMMUNE").asText()).isEqualTo("11105");
        com.fasterxml.jackson.databind.JsonNode c1 = j.get("COM1");
        assertThat(c1.isObject()).isTrue();
        assertThat(c1.get("LCOM11").asText()).isEqualTo("Antananarivo");
        assertThat(c1.get("IDREG").isTextual()).isTrue(); assertThat(c1.get("IDREG").asText()).isEqualTo("11");
        assertThat(c1.get("LCOM12").asText()).isEqualTo("Analamanga");
        assertThat(c1.get("IDDIS").isTextual()).isTrue(); assertThat(c1.get("IDDIS").asText()).isEqualTo("111");
        assertThat(c1.get("LCOM13").asText()).isEqualTo("Antananarivo Renivohitra");
        assertThat(c1.get("IDCOM").isTextual()).isTrue(); assertThat(c1.get("IDCOM").asText()).isEqualTo("11105");
        assertThat(c1.get("LCOM14").asText()).isEqualTo("5e Arrondissement");
        assertThat(c1.get("COM_POP_PROJ").asInt()).isEqualTo(98500);
        assertThat(c1.size()).as("seuls les items de la plateforme, rien du chef").isEqualTo(8);
        assertThat(j.size()).as("id + COM1 seulement").isEqualTo(2);
        // équipe désactivée : plus de cahier voulu (le cas déjà écrit reste dans CSWeb, voir ServiceCasCsweb)
        when(equipes.findById(1L)).thenReturn(Optional.of(Equipe.builder().id(1L).code("001").phase(0).actif(false).build()));
        assertThat(g.generer(1L, avertissements)).isEmpty();
    }

    /** Règle d'Oumar du 08/12/2026 : code fokontany sur 8 positions = commune (5) + numéro (3) ; COM22A le reçoit dès qu'il fait 8 positions. */
    @Test
    void fokontanyDuCahierCommuneCodesSurHuitPositions() {
        Map<String, DispositionCspro> d = new LinkedHashMap<>();
        DispositionCspro x = LecteurDictionnaireCspro.depuisRessource("CAHIER_COMMUNE.dcf"); d.put(x.nom(), x);
        EquipeRepository equipes = mock(EquipeRepository.class); UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
        PreZdRepository preZds = mock(PreZdRepository.class); CommuneRepository communes = mock(CommuneRepository.class);
        AffectationCommuneRepository affectations = mock(AffectationCommuneRepository.class); JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(equipes.findById(1L)).thenReturn(Optional.of(Equipe.builder().id(1L).code("001").phase(0).actif(true).build()));
        when(utilisateurs.findByEquipeIdOrderByNom(1L)).thenReturn(List.of());
        when(preZds.findByEquipeIdOrderByCode(1L)).thenReturn(List.of());
        when(affectations.findByEquipeId(1L)).thenReturn(List.of(AffectationCommune.builder().communeCode("11614").equipeId(1L).build()));
        when(communes.findById("11614")).thenReturn(Optional.of(Commune.builder().code("11614").nom("Masindray").districtCode("116").build()));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("FROM fokontany WHERE commune_code"), org.mockito.ArgumentMatchers.eq("11614")))
                .thenReturn(List.of(Map.of("numero", "001", "nom", "Ambohibe"), Map.of("numero", "2", "nom", "Antsahabe")));
        GenerateurCasEquipe g = new GenerateurCasEquipe(new DictionnairesCarto2027(d, Map.of()), equipes, utilisateurs, preZds, communes,
                mock(DistrictRepository.class), mock(RegionRepository.class), mock(IlotRepository.class), mock(LocaliteRepository.class),
                mock(PaquetCarteRepository.class), mock(DecoupageRepository.class), affectations, jdbc, "Indian/Antananarivo");
        List<GenerateurCasEquipe.CasVoulu> voulus = g.generer(1L, new ArrayList<>());
        com.fasterxml.jackson.databind.JsonNode j; try { j = new com.fasterxml.jackson.databind.ObjectMapper().readTree(voulus.get(0).texte()); } catch (Exception ex) { throw new AssertionError(ex); }
        com.fasterxml.jackson.databind.JsonNode com2 = j.get("COM2");
        assertThat(com2.size()).isEqualTo(2);
        DispositionCspro.Item com22a = x.enregistrement("COM2").items().stream().filter(i -> i.nom().equals("COM22A")).findFirst().orElseThrow();
        if (com22a.longueur() >= 8) assertThat(com2.get(0).get("COM22A").asText()).isEqualTo("11614001");
        else assertThat(com2.get(0).get("COM22A").asInt()).isEqualTo(1);
        if (x.aItem("IDFKT26")) assertThat(com2.get(1).get("IDFKT26").asText()).isEqualTo("11614002");
        assertThat(com2.get(1).get("COM22B").asText()).isEqualTo("Antsahabe");
    }

    /** Décision d'Oumar du 06/12/2026 : la phase peut disparaître des clés, l'item d'équipe sur 4 positions recevant alors l'univers ZXXX. */
    @Test
    void identifiantsSelonLaDispositionDuDictionnaire() {
        DispositionCspro.Item phase = new DispositionCspro.Item("RP_PHASE", 1, true, 0, false), eq3 = new DispositionCspro.Item("RP_EQUIPE", 3, true, 0, false),
                eq4 = new DispositionCspro.Item("RP_EQUIPE", 4, true, 0, false), prezd = new DispositionCspro.Item("RP_PREZD", 8, true, 0, false);
        DispositionCspro ancien = new DispositionCspro("REF_PREZD", List.of(phase, eq3, prezd), List.of());
        DispositionCspro nouveau = new DispositionCspro("REF_PREZD", List.of(eq4, prezd), List.of());
        Map<String, Object> autres = Map.of("RP_PREZD", "11105001");
        assertThat(ancien.cle(GenerateurCasEquipe.identifiants(ancien, "0", "001", "0001", autres))).isEqualTo("000111105001");
        assertThat(nouveau.cle(GenerateurCasEquipe.identifiants(nouveau, "0", "001", "0001", autres))).isEqualTo("000111105001");
        assertThat(GenerateurCasEquipe.identifiants(nouveau, "0", "001", "0001", autres)).containsExactly(Map.entry("RP_EQUIPE", "0001"), Map.entry("RP_PREZD", "11105001"));
    }
}
