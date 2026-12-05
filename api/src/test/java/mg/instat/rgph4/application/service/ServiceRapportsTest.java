package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.Rapport;
import mg.instat.rgph4.domain.entity.Region;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.repository.RapportRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import mg.instat.rgph4.infrastructure.rapport.RedacteurRapportOpenPdf;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Rapport hebdomadaire (G9) : composition sur le périmètre du profil, PDF réel archivé dans le stockage, accès par région. */
@ExtendWith(MockitoExtension.class)
class ServiceRapportsTest {

    @Mock RapportRepository rapports;
    @Mock RegionRepository regions;
    @Mock ServiceReporting reporting;
    @Mock ServiceSignalement signalements;
    @Mock StockageFichiers stockage;
    @Mock UtilisateurCourant courant;
    @Mock ServiceJournal journal;
    @TempDir Path dossier;
    ServiceRapports service;

    private static final Instant T = Instant.parse("2026-12-04T10:00:00Z");
    private static final UtilisateurSession NATIONAL = new UtilisateurSession(1L, "national.demo", Role.SUPERVISEUR_NATIONAL, null, null, null);
    private static final UtilisateurSession REGIONAL = new UtilisateurSession(2L, "regional.demo", Role.SUPERVISEUR_REGIONAL, null, "99", null);

    private static Vues.AvancementTerritoire terr(String region, String district, int preZdAff, int avecCarte, Double rythme, LocalDate fin) {
        return new Vues.AvancementTerritoire(region, "Région " + region, district, district == null ? null : "District " + district, null, 2, 3, 2,
                10, preZdAff, avecCarte, 4, 1, 0, 4, 100, 40, 500, 300L, 320L, rythme, fin, 40.0);
    }

    private static Vues.AvancementEquipe equipe(String code, String region, Instant synchro) {
        return new Vues.AvancementEquipe(1L, code, 1, code, region, "9901", "Chef " + code, 4, 1, 3, 1, 1, 1, 30, 30, 12, 40.0, 100L, 90L, synchro);
    }

    @BeforeEach
    void initialiser() {
        service = new ServiceRapports(rapports, regions, reporting, signalements, new RedacteurRapportOpenPdf("Indian/Antananarivo"), stockage, courant, journal,
                Clock.fixed(T, ZoneOffset.UTC), "Indian/Antananarivo");
        lenient().when(stockage.racine()).thenReturn(dossier);
        lenient().when(reporting.avancementTerritoires()).thenReturn(new ArrayList<>(List.of(
                terr("99", null, 8, 6, 120.0, LocalDate.parse("2027-01-20")), terr("99", "9901", 8, 6, 120.0, LocalDate.parse("2027-01-20")),
                terr("11", null, 5, 5, 80.0, LocalDate.parse("2026-12-28")))));
        lenient().when(reporting.avancementEquipes()).thenReturn(new ArrayList<>(List.of(
                equipe("EQ-D01", "99", T.minusSeconds(3600)), equipe("EQ-D02", "99", null), equipe("EQ-A01", "11", T.minusSeconds(3 * 86400)))));
        lenient().when(reporting.anomalies()).thenReturn(new ArrayList<>(List.of(
                new Vues.Anomalie("ZD_TROP_GRANDE", "ZD trop grande", "99", "9901", "99011", "Masindray", "9901_001", "EQ-D01", null, 180L, "180 ménages"),
                new Vues.Anomalie("ZD_TROP_GRANDE", "ZD trop grande", "11", "1101", "11011", "Autre", "1101_001", "EQ-A01", null, 170L, "170 ménages"))));
        lenient().when(reporting.synthese()).thenReturn(new Vues.Synthese(3, 6, 4, 25, 13, 2, 1, 200, 70, 12, 35.0, false));
        lenient().when(reporting.calendrier()).thenReturn(new Vues.Calendrier(LocalDate.parse("2026-12-01"), 30, 4, LocalDate.parse("2026-12-30"), 60, 150, 3, false, false));
        lenient().when(signalements.synthese()).thenReturn(new Vues.SyntheseSignalements(2, 1, 5, 0, 1, Map.of("LABO_SIG", 2L),
                List.of(new Vues.CompteurDistrict("9901", "District 9901", "99", 3, 9))));
        lenient().when(regions.findById("99")).thenReturn(Optional.of(new Region("99", "Analamanga")));
        lenient().when(rapports.save(any())).thenAnswer(i -> { Rapport r = i.getArgument(0); r.setId(5L); return r; });
    }

    @Test
    void composition_nationale_cumule_le_rythme_et_signale_les_retards() {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        Vues.RapportHebdo r = service.composer(null);
        assertThat(r.periodeDu()).isEqualTo(LocalDate.parse("2026-11-28"));
        assertThat(r.periodeAu()).isEqualTo(LocalDate.parse("2026-12-04"));
        assertThat(r.perimetre()).isEqualTo("Ensemble du pays");
        assertThat(r.territoires()).hasSize(3);
        assertThat(r.equipesEnRetard()).extracting(Vues.AvancementEquipe::equipeCode).containsExactly("EQ-A01", "EQ-D02");
        assertThat(r.rythmeMenagesParJour()).isEqualTo(200.0);
        assertThat(r.dateFinProjetee()).isEqualTo(LocalDate.parse("2027-01-20"));
        assertThat(r.anomaliesParType()).containsEntry("ZD trop grande", 2L);
        assertThat(r.pointsAttention()).anyMatch(p -> p.startsWith("2 équipe(s) sans synchronisation"))
                .anyMatch(p -> p.contains("pré-ZD affectée(s) sans carte")).anyMatch(p -> p.contains("après la fin prévue"))
                .anyMatch(p -> p.contains("découpage(s) en attente"));
    }

    @Test
    void generation_regionale_archive_un_pdf_dans_le_stockage() throws Exception {
        when(courant.utilisateur()).thenReturn(REGIONAL);
        Vues.RapportVue v = service.genererHebdomadaire();
        assertThat(v.id()).isEqualTo(5L);
        assertThat(v.regionCode()).isEqualTo("99");
        assertThat(v.titre()).contains("Analamanga");
        assertThat(v.tailleOctets()).isGreaterThan(1000);
        try (var f = Files.list(dossier.resolve("rapports"))) {
            Path pdf = f.findFirst().orElseThrow();
            assertThat(pdf.getFileName().toString()).startsWith("rapport_hebdo_99_").endsWith(".pdf");
            assertThat(Files.readAllBytes(pdf)).startsWith("%PDF".getBytes());
        }
        verify(journal).tracer(eq("RAPPORT_GENERE"), eq("RAPPORT"), eq(5L), any());
        Vues.RapportHebdo r = service.composer("99");
        assertThat(r.territoires()).allMatch(t -> t.regionCode().equals("99"));
        assertThat(r.equipesEnRetard()).extracting(Vues.AvancementEquipe::equipeCode).containsExactly("EQ-D02");
        assertThat(r.anomalies()).hasSize(1);
    }

    @Test
    void periode_libre_par_defaut_sept_jours_et_bornes_verifiees() {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        Vues.RapportHebdo r = service.composer(null, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-30"));
        assertThat(r.periodeDu()).isEqualTo(LocalDate.parse("2026-11-01"));
        assertThat(r.titre()).contains("01/11/2026 au 30/11/2026");
        assertThat(service.composer(null, LocalDate.parse("2026-11-10"), null).periodeAu()).isEqualTo(LocalDate.parse("2026-11-16"));
        assertThat(service.composer(null, null, LocalDate.parse("2026-11-16")).periodeDu()).isEqualTo(LocalDate.parse("2026-11-10"));
        assertThatThrownBy(() -> service.composer(null, LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-01"))).isInstanceOf(ErreurMetier.class);
        assertThatThrownBy(() -> service.composer(null, null, LocalDate.parse("2026-12-10"))).isInstanceOf(ErreurMetier.class);
    }

    @Test
    void un_regional_ne_lit_pas_le_rapport_d_une_autre_region() {
        when(courant.utilisateur()).thenReturn(REGIONAL);
        Rapport autre = Rapport.builder().id(9L).type(Rapport.Type.HEBDOMADAIRE).titre("x").regionCode("11").periodeDu(LocalDate.now()).periodeAu(LocalDate.now()).chemin("rapports/x.pdf").build();
        when(rapports.findById(9L)).thenReturn(Optional.of(autre));
        assertThatThrownBy(() -> service.fichier(9L)).isInstanceOf(ErreurMetier.class).hasMessageContaining("autre région");
        when(rapports.findAllByOrderByGenereLeDesc()).thenReturn(List.of(autre, Rapport.builder().id(10L).type(Rapport.Type.HEBDOMADAIRE).titre("n").periodeDu(LocalDate.now()).periodeAu(LocalDate.now()).chemin("rapports/n.pdf").build()));
        assertThat(service.lister()).extracting(Vues.RapportVue::id).containsExactly(10L);
    }
}
