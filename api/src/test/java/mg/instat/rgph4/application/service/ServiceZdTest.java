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

    /** Découpage de la commune du pré-ZD donné, îlots en code complet (code CSWeb de la pré-ZD + numéro). */
    private Decoupage decoupage(String preZd, int version, String... zds) {
        Decoupage d = Decoupage.builder().id((long) version).equipeId(1L).communeCode(preZd.substring(0, 4)).version(version).statut(StatutDecoupage.VALIDE).soumisPar("c").decidePar("nat").decideLe(Instant.now()).build();
        for (String z : zds) d.getZds().add(Zd.builder().decoupage(d).numero(z).ilots(new String[]{preZd.replace("_", "") + "00" + z, preZd.replace("_", "") + "01" + z}).menages(100).build());
        return d;
    }

    @Test
    @SuppressWarnings("unchecked")
    void validation_publie_une_limite_par_zd_avec_geometrie() throws Exception {
        PreZd p = PreZd.builder().code("9901_001").communeCode("9901").equipeId(1L).build();
        Decoupage d = decoupage("9901_001", 1, "1", "2");
        when(preZds.findById("9901_001")).thenReturn(Optional.of(p));
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(CARRE, (Object) null);
        List<String> publies = service.publierLimites(d, List.of(p));
        assertThat(publies).containsExactly("1");
        ArgumentCaptor<byte[]> contenu = ArgumentCaptor.forClass(byte[].class);
        verify(fichiers).publierContenu(eq(p), eq("zd_9901001_1.geojson"), contenu.capture());
        assertThat(new String(contenu.getValue())).contains("\"zd\":\"1\"").contains("\"ilots\":[\"9901001001\",\"9901001011\"]").contains("\"code_zd\":\"9901_001\"").contains("\"menages\":100").contains("MultiPolygon");
    }

    @Test
    @SuppressWarnings("unchecked")
    void export_garde_la_derniere_version_validee_et_le_perimetre() {
        when(decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.VALIDE)).thenReturn(List.of(decoupage("9901_001", 1, "1"), decoupage("9901_001", 2, "1", "2"), decoupage("9902_001", 1, "1")));
        when(preZds.findByCommuneCodeOrderByCode("9901")).thenReturn(List.of(PreZd.builder().code("9901_001").communeCode("9901").statut(StatutPreZd.VALIDEE).build()));
        when(communes.findAll()).thenReturn(List.of(Commune.builder().code("9901").nom("A").districtCode("99").build(), Commune.builder().code("9902").nom("B").districtCode("98").build()));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("99").nom("D99").regionCode("9").build()));
        when(regions.findAll()).thenReturn(List.of());
        when(perimetre.communesVisibles()).thenReturn(Optional.of(java.util.Set.of("9901")));
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(CARRE);
        Vues.SyntheseZd s = service.synthese(ServiceZd.FiltreZd.de(null, null, null));
        assertThat(s.zd()).isEqualTo(2);
        assertThat(s.preZd()).isEqualTo(1);
        assertThat(s.lignes()).extracting(Vues.ZdValideeVue::codeZd).containsExactly("9901_001", "9901_002");
        assertThat(s.lignes()).allMatch(l -> l.version() == 2 && l.geometrie() && "D99".equals(l.districtNom()));
        String csv = service.correspondanceCsv(ServiceZd.FiltreZd.de(null, null, null));
        assertThat(csv.split("\n")).hasSize(5);
        assertThat(service.geojson(ServiceZd.FiltreZd.de(null, null, null))).contains("\"code_zd\":\"9901_002\"").contains("\"nb_ilots\":2");
        // filtre par région (district 99 → région 9) et par district ; une région inconnue ne renvoie rien
        assertThat(service.zdValidees(ServiceZd.FiltreZd.de(null, null, "9"))).hasSize(2);
        assertThat(service.zdValidees(ServiceZd.FiltreZd.de(null, "99", null))).hasSize(2);
        assertThat(service.zdValidees(ServiceZd.FiltreZd.de(null, null, "8"))).isEmpty();
        assertThat(ServiceZd.FiltreZd.de(null, " ", "9").suffixe()).isEqualTo("_9");
    }

    @Test
    @SuppressWarnings("unchecked")
    void dossier_d_une_commune_validee_reunit_zd_shapefile_correspondance_et_ilots() throws Exception {
        when(decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.VALIDE)).thenReturn(List.of(decoupage("9901_001", 1, "1", "2")));
        when(preZds.findByCommuneCodeOrderByCode("9901")).thenReturn(List.of(PreZd.builder().code("9901_001").communeCode("9901").statut(StatutPreZd.VALIDEE).build()));
        when(communes.findAll()).thenReturn(List.of(Commune.builder().code("9901").nom("A").districtCode("99").build()));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("99").nom("D99").regionCode("9").build()));
        when(regions.findAll()).thenReturn(List.of());
        when(perimetre.communesVisibles()).thenReturn(Optional.empty());
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class))).thenReturn(CARRE);
        List<Vues.CommuneValideeVue> cs = service.communesValidees(ServiceZd.FiltreZd.de(null, null, null));
        assertThat(cs).hasSize(1);
        assertThat(cs.get(0)).satisfies(c -> { assertThat(c.code()).isEqualTo("9901"); assertThat(c.zd()).isEqualTo(2); assertThat(c.ilots()).isEqualTo(4); assertThat(c.menages()).isEqualTo(200); });
        assertThat(service.dossierCommune("9902")).isEmpty();
        byte[] zip = service.dossierCommune("9901").orElseThrow();
        java.util.List<String> noms = new java.util.ArrayList<>();
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                noms.add(e.getName());
                if (e.getName().startsWith("ilots_")) assertThat(new String(z.readAllBytes())).contains("\"code_zd\":\"9901_002\"").contains("\"ilot\":\"012\"");
            }
        }
        assertThat(noms).containsExactly("zd_validees_9901.geojson", "zd_validees_9901.shp", "zd_validees_9901.shx", "zd_validees_9901.dbf", "zd_validees_9901.prj",
                "zd_validees_9901.cpg", "correspondance_zd_9901.csv", "ilots_9901.geojson", "LISEZMOI.txt");
    }
}
