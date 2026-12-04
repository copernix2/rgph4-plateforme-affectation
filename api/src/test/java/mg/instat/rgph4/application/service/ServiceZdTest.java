package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** ZD validées : publication des limites zd_ à la validation, export limité au périmètre et à la dernière version validée. */
@ExtendWith(MockitoExtension.class)
class ServiceZdTest {

    @Mock DecoupageRepository decoupages;
    @Mock PreZdRepository preZds;
    @Mock CommuneRepository communes;
    @Mock DistrictRepository districts;
    @Mock RegionRepository regions;
    @Mock ServicePerimetre perimetre;
    @Mock ServiceFichiersPreZd fichiers;
    @Mock JdbcTemplate jdbc;
    ServiceZd service;

    private static final String CARRE = "{\"type\":\"MultiPolygon\",\"coordinates\":[[[[47.5,-18.9],[47.6,-18.9],[47.6,-18.8],[47.5,-18.8],[47.5,-18.9]]]]}";

    @BeforeEach void initialiser() { service = new ServiceZd(decoupages, preZds, communes, districts, regions, perimetre, fichiers, jdbc, new ObjectMapper()); }

    private Decoupage decoupage(String preZd, int version, String... zds) {
        Decoupage d = Decoupage.builder().id((long) version).preZdCode(preZd).version(version).statut(StatutDecoupage.VALIDE).soumisPar("c").decidePar("nat").decideLe(Instant.now()).build();
        for (String z : zds) d.getZds().add(Zd.builder().decoupage(d).numero(z).ilots(new String[]{"00" + z, "01" + z}).menages(100).build());
        return d;
    }

    @Test
    @SuppressWarnings("unchecked")
    void validation_publie_une_limite_par_zd_avec_geometrie() throws Exception {
        PreZd p = PreZd.builder().code("9901_001").communeCode("9901").equipeId(1L).build();
        Decoupage d = decoupage("9901_001", 1, "1", "2");
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq("9901_001"), any())).thenReturn(CARRE, (Object) null);
        List<String> publies = service.publierLimites(d, p);
        assertThat(publies).containsExactly("1");
        ArgumentCaptor<byte[]> contenu = ArgumentCaptor.forClass(byte[].class);
        verify(fichiers).publierContenu(eq(p), eq("zd_9901001_1.geojson"), contenu.capture());
        assertThat(new String(contenu.getValue())).contains("\"zd\":\"1\"").contains("\"ilots\":[\"001\",\"011\"]").contains("\"menages\":100").contains("MultiPolygon");
    }

    @Test
    @SuppressWarnings("unchecked")
    void export_garde_la_derniere_version_validee_et_le_perimetre() {
        when(decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.VALIDE)).thenReturn(List.of(decoupage("9901_001", 1, "1"), decoupage("9901_001", 2, "1", "2"), decoupage("9902_001", 1, "1")));
        when(preZds.findAll()).thenReturn(List.of(PreZd.builder().code("9901_001").communeCode("9901").statut(StatutPreZd.VALIDEE).build(),
                PreZd.builder().code("9902_001").communeCode("9902").statut(StatutPreZd.VALIDEE).build()));
        when(communes.findAll()).thenReturn(List.of(Commune.builder().code("9901").nom("A").districtCode("99").build(), Commune.builder().code("9902").nom("B").districtCode("98").build()));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("99").nom("D99").regionCode("9").build()));
        when(regions.findAll()).thenReturn(List.of());
        when(perimetre.communesVisibles()).thenReturn(Optional.of(java.util.Set.of("9901")));
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), anyString(), any())).thenReturn(CARRE);
        Vues.SyntheseZd s = service.synthese(null, null);
        assertThat(s.zd()).isEqualTo(2);
        assertThat(s.preZd()).isEqualTo(1);
        assertThat(s.lignes()).extracting(Vues.ZdValideeVue::codeZd).containsExactly("9901001_1", "9901001_2");
        assertThat(s.lignes()).allMatch(l -> l.version() == 2 && l.geometrie() && "D99".equals(l.districtNom()));
        String csv = service.correspondanceCsv(null, null);
        assertThat(csv.split("\n")).hasSize(5);
        assertThat(service.geojson(null, null)).contains("\"code_zd\":\"9901001_2\"").contains("\"nb_ilots\":2");
    }
}
