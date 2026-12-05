package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.application.dto.LigneConcession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.application.service.ServiceExportStructures.Filtre;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Export des structures (G13) : périmètre, filtres territoire et dates, CSV et GeoJSON. */
@ExtendWith(MockitoExtension.class)
class ServiceExportStructuresTest {

    @Mock PreZdRepository preZds;
    @Mock CommuneRepository communes;
    @Mock DistrictRepository districts;
    @Mock RegionRepository regions;
    @Mock FournisseurConcessions concessions;
    @Mock ServicePerimetre perimetre;
    ServiceExportStructures service;

    @BeforeEach
    void initialiser() {
        service = new ServiceExportStructures(preZds, communes, districts, regions, concessions, perimetre, new ObjectMapper(), "Indian/Antananarivo");
    }

    private static LigneConcession ligne(String preZd, String ilot, int numero, int type, int menages, String date) {
        return new LigneConcession(preZd + "-" + numero, preZd, ilot, numero, type, -18.9, 47.5, 5, 1, 1, 1, null, 1, menages, menages * 4, "agent11", "chef1", Instant.parse(date));
    }

    private void territoire() {
        when(communes.findAll()).thenReturn(List.of(Commune.builder().code("9901").nom("Masindray").districtCode("9901").build(),
                Commune.builder().code("9902").nom("Autre").districtCode("9901").build()));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("9901").nom("District test").regionCode("99").build()));
        when(regions.findAll()).thenReturn(List.of(Region.builder().code("99").nom("Région test").build()));
        when(preZds.findByCommuneCodeOrderByCode("9901")).thenReturn(List.of(PreZd.builder().code("9901_001").communeCode("9901").build()));
        when(concessions.concessions("9901_001")).thenReturn(Optional.of(List.of(
                ligne("9901_001", "001", 1, 1, 2, "2026-12-01T06:00:00Z"),
                ligne("9901_001", "001", 2, 2, 0, "2026-12-02T06:00:00Z"),
                ligne("9901_001", "002", 3, 1, 1, "2026-12-03T06:00:00Z"))));
        when(concessions.source("9901_001")).thenReturn("DEMO");
    }

    @Test
    void export_limite_au_perimetre_et_enrichi_du_territoire() {
        territoire();
        when(perimetre.communesVisibles()).thenReturn(Optional.of(Set.of("9901")));
        String csv = service.csv(new Filtre(null, null, null, null, null));
        String[] lignes = csv.split("\n");
        assertThat(lignes).hasSize(4);
        assertThat(lignes[0]).startsWith("region;region_nom;district;district_nom;commune;commune_nom;pre_zd;ilot;numero;type;type_libelle");
        assertThat(lignes[1]).startsWith("99;Région test;9901;District test;9901;Masindray;9901_001;001;1;1;Bâtiment;").endsWith(";agent11;chef1;2026-12-01T06:00:00Z;DEMO");
        Vues.SyntheseExportStructures s = service.synthese(new Filtre(null, null, null, null, null));
        assertThat(s.structures()).isEqualTo(3);
        assertThat(s.menages()).isEqualTo(3);
        assertThat(s.parType()).containsEntry("Bâtiment", 2L).containsEntry("Infrastructure hors structure", 1L);
        assertThat(s.sources()).containsExactly("DEMO");
    }

    @Test
    void filtre_de_dates_inclusif_en_heure_locale_et_geojson_en_points() {
        territoire();
        when(perimetre.communesVisibles()).thenReturn(Optional.empty());
        when(preZds.findByCommuneCodeOrderByCode("9902")).thenReturn(List.of());
        Filtre f = new Filtre("99", null, null, LocalDate.parse("2026-12-02"), LocalDate.parse("2026-12-02"));
        assertThat(service.lignes(f)).hasSize(1).first().satisfies(l -> assertThat(l.c().numero()).isEqualTo(2));
        String geojson = service.geojson(f);
        assertThat(geojson).contains("\"type\":\"FeatureCollection\"").contains("\"coordinates\":[47.5,-18.9]").contains("\"type_libelle\":\"Infrastructure hors structure\"");
        assertThat(service.lignes(new Filtre("98", null, null, null, null))).isEmpty();
        assertThatThrownBy(() -> service.lignes(new Filtre(null, null, null, LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-01"))))
                .isInstanceOf(ErreurMetier.class);
    }
}
