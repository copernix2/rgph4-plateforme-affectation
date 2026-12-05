package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.Localite;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.repository.LocaliteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Localités par pré-ZD (G3) : saisie remplaçante, contrôles, import CSV par pré-ZD, republication du manifeste. */
@ExtendWith(MockitoExtension.class)
class ServiceLocalitesTest {

    @Mock LocaliteRepository localites;
    @Mock PreZdRepository preZds;
    @Mock ServicePerimetre perimetre;
    @Mock ServiceDepotCsweb depot;
    @Mock ServiceJournal journal;
    @Mock JdbcTemplate jdbc;
    ServiceLocalites service;

    @BeforeEach void initialiser() { service = new ServiceLocalites(localites, preZds, perimetre, depot, journal, jdbc); }

    @Test
    @SuppressWarnings("unchecked")
    void saisie_remplace_la_liste_et_republie_le_manifeste() {
        PreZd p = PreZd.builder().code("9901_001").communeCode("9901").equipeId(7L).build();
        when(perimetre.preZdVisible("9901_001")).thenReturn(p);
        when(localites.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        List<Vues.LocaliteVue> res = service.remplacer("9901_001", List.of(
                new Requetes.LocaliteSaisie(" Ambohimanga ", Localite.Type.VILLAGE, 120, 47.52, -18.9),
                new Requetes.LocaliteSaisie("Ankadibe", null, null, null, null)));
        assertThat(res).extracting(Vues.LocaliteVue::nom).containsExactly("Ambohimanga", "Ankadibe");
        assertThat(res.get(1).type()).isEqualTo(Localite.Type.VILLAGE);
        assertThat(res).extracting(Vues.LocaliteVue::ordre).containsExactly(0, 1);
        verify(localites).deleteByPreZdCode("9901_001");
        verify(depot).demanderManifestes(List.of(7L));
        verify(journal).tracer(eq("LOCALITES_MODIFIEES"), eq("PRE_ZD"), eq("9901_001"), anyMap());
    }

    @Test
    void controles_de_saisie() {
        when(perimetre.preZdVisible("9901_001")).thenReturn(PreZd.builder().code("9901_001").communeCode("9901").build());
        assertThatThrownBy(() -> service.remplacer("9901_001", List.of(new Requetes.LocaliteSaisie("A", null, null, null, null), new Requetes.LocaliteSaisie("a", null, null, null, null))))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("double");
        assertThatThrownBy(() -> service.remplacer("9901_001", List.of(new Requetes.LocaliteSaisie("A", null, null, 47.0, null))))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("vont ensemble");
        assertThatThrownBy(() -> service.remplacer("9901_001", List.of(new Requetes.LocaliteSaisie("A", null, -1, null, null))))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("négatifs");
        verify(localites, never()).deleteByPreZdCode(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void import_csv_par_pre_zd_avec_lignes_en_erreur() throws Exception {
        PreZd p1 = PreZd.builder().code("9901_001").communeCode("9901").build();
        when(perimetre.preZdVisible("9901_001")).thenReturn(p1);
        when(perimetre.preZdVisible("9999_001")).thenThrow(ErreurMetier.introuvable("Pré-ZD introuvable : 9999_001"));
        when(preZds.findById("9901_001")).thenReturn(Optional.of(p1));
        when(localites.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        String csv = "pre_zd_code;nom;type;menages_estimes;longitude;latitude\n9901_001;Ambohimanga;village;120;47,52;-18.9\n9901_001;Ankadibe;;;;\n"
                + "9901_001;Mauvais;CHATEAU;;;\n9999_001;Ailleurs;;;;\n9901_001;;;;;\n";
        Vues.ResultatImportLocalites r = service.importer(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        assertThat(r.preZd()).isEqualTo(1);
        assertThat(r.localites()).isEqualTo(2);
        assertThat(r.erreurs()).isEqualTo(3);
        assertThat(r.lignes()).extracting(Vues.LocaliteImportee::etat).containsExactly("OK", "OK", "ERREUR", "ERREUR", "ERREUR");
        assertThat(r.lignes().get(2).message()).contains("CHATEAU");
        ArgumentCaptor<List<Localite>> captor = ArgumentCaptor.forClass(List.class);
        verify(localites).saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(Localite::getNom).containsExactly("Ambohimanga", "Ankadibe");
        assertThat(captor.getValue().get(0).getLongitude()).isEqualTo(47.52);
        assertThat(captor.getValue().get(0).getSource()).isEqualTo(Localite.Source.IMPORT);
    }
}
