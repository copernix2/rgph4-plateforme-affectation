package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.application.dto.Probleme;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.StockageFichiers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** La surveillance signale une fois à l'apparition et une fois au rétablissement, et la sonde ne sort que les codes critiques. */
class ServiceSurveillanceTest {

    @TempDir Path dossier;
    final FournisseurConcessions sources = mock(FournisseurConcessions.class);
    final PasserelleCsweb csweb = mock(PasserelleCsweb.class);
    final ServiceDepotCsweb depot = mock(ServiceDepotCsweb.class);
    final ServiceJournal journal = mock(ServiceJournal.class);
    final List<String[]> envoyes = new ArrayList<>();
    final EmetteurAlertes emetteur = new EmetteurAlertes() {
        public String canal() { return "test"; }
        public boolean actif() { return true; }
        public void envoyer(String sujet, String texte, List<String> d) { envoyes.add(new String[]{sujet, texte}); }
    };
    final Instant t0 = Instant.parse("2026-12-04T10:00:00Z");

    java.util.Optional<mg.instat.rgph4.application.dto.EtatReplication> replication = java.util.Optional.empty();
    boolean replicationAttendue = false;
    List<ContributeurSurveillance> contributeurs = new ArrayList<>();

    private ServiceSurveillance service(Instant maintenant, boolean sauvegardeAttendue) {
        return new ServiceSurveillance(sources, csweb, depot, (StockageFichiers) () -> dossier, journal, List.of(emetteur), new ObjectMapper().findAndRegisterModules(),
                Clock.fixed(maintenant, ZoneOffset.UTC), 1, "", 14, sauvegardeAttendue, 26, "it@instat.mg", () -> replication, replicationAttendue, 64, contributeurs);
    }

    @Test
    void replication_absente_en_retard_ou_secondaire() {
        replicationAttendue = true;
        var s = service(t0, false);
        assertThat(s.constater(t0)).extracting(p -> p.code()).contains("REPLICATION_ILLISIBLE");
        replication = java.util.Optional.of(new mg.instat.rgph4.application.dto.EtatReplication(true, List.of()));
        assertThat(s.constater(t0)).extracting(p -> p.code()).contains("REPLICATION_ABSENTE").doesNotContain("REPLICATION_ILLISIBLE");
        replication = java.util.Optional.of(new mg.instat.rgph4.application.dto.EtatReplication(true, List.of(new mg.instat.rgph4.application.dto.EtatReplication.Secondaire("10.0.0.2", "streaming", 200L * 1024 * 1024, 30.0))));
        assertThat(s.constater(t0)).extracting(p -> p.code()).contains("REPLICATION_EN_RETARD").doesNotContain("REPLICATION_ABSENTE");
        replication = java.util.Optional.of(new mg.instat.rgph4.application.dto.EtatReplication(true, List.of(new mg.instat.rgph4.application.dto.EtatReplication.Secondaire("10.0.0.2", "streaming", 1024L, 0.1))));
        assertThat(s.constater(t0)).extracting(p -> p.code()).doesNotContain("REPLICATION_EN_RETARD", "REPLICATION_ABSENTE");
        replication = java.util.Optional.of(new mg.instat.rgph4.application.dto.EtatReplication(false, List.of()));
        assertThat(s.constater(t0)).extracting(p -> p.code()).contains("REPLICATION_SECONDAIRE");
        replicationAttendue = false;
        assertThat(service(t0, false).constater(t0)).extracting(p -> p.code()).noneMatch(c -> c.startsWith("REPLICATION"));
    }

    @Test
    void panneDuBreakout_signaleeUneFoisPuisRetablie() {
        when(sources.situations()).thenReturn(Map.of("breakout", new SituationSource(SituationSource.Etat.PANNE, "connexion refusée"), "synchroCsweb", SituationSource.DISPONIBLE));
        when(csweb.actif()).thenReturn(false);
        ServiceSurveillance s = service(t0, false);
        s.verifier();
        s.verifier();
        assertThat(s.problemes()).extracting(Probleme::code).containsExactly("BREAKOUT_PANNE");
        assertThat(s.problemes().get(0).depuis()).isEqualTo(t0);
        assertThat(s.sonde().etat()).isEqualTo("DEGRADE");
        assertThat(s.sonde().problemes()).containsExactly("BREAKOUT_PANNE");
        assertThat(envoyes).hasSize(1);
        assertThat(envoyes.get(0)[0]).contains("Alerte").contains("BREAKOUT_PANNE");
        verify(journal, times(1)).tracerPour(eq("systeme"), eq("SURVEILLANCE_ALERTE"), eq("SYSTEME"), isNull(), anyMap());

        when(sources.situations()).thenReturn(Map.of("breakout", SituationSource.DISPONIBLE, "synchroCsweb", SituationSource.DISPONIBLE));
        s.verifier();
        assertThat(s.problemes()).isEmpty();
        assertThat(s.sonde().etat()).isEqualTo("OK");
        assertThat(envoyes).hasSize(2);
        assertThat(envoyes.get(1)[0]).contains("Rétabli");
    }

    @Test
    void sauvegarde_absenteEnRetardOuSurPlace() throws Exception {
        when(sources.situations()).thenReturn(Map.of());
        ServiceSurveillance s = service(t0, true);
        s.verifier();
        assertThat(s.problemes()).extracting(Probleme::code).containsExactly("SAUVEGARDE_ABSENTE");
        assertThat(s.sauvegarde()).isEmpty();

        Files.writeString(dossier.resolve(".sauvegarde.json"), "{\"date\":\"2026-12-02T02:30:00Z\",\"ok\":true,\"taille\":\"120M\",\"horsSite\":true,\"chiffree\":true,\"message\":\"\"}");
        s.verifier();
        assertThat(s.problemes()).extracting(Probleme::code).containsExactly("SAUVEGARDE_EN_RETARD");
        assertThat(s.sauvegarde()).map(e -> e.taille()).contains("120M");

        Files.writeString(dossier.resolve(".sauvegarde.json"), "{\"date\":\"2026-12-04T02:30:00Z\",\"ok\":true,\"taille\":\"120M\",\"horsSite\":false,\"chiffree\":false,\"message\":\"\"}");
        s.verifier();
        assertThat(s.problemes()).extracting(Probleme::code, Probleme::gravite).containsExactly(org.assertj.core.groups.Tuple.tuple("SAUVEGARDE_SUR_PLACE", Probleme.Gravite.AVERTISSEMENT));
        assertThat(s.sonde().etat()).isEqualTo("OK");
    }

    @Test
    void depotsEnEchec_seulementSiCswebBranche() {
        when(sources.situations()).thenReturn(Map.of());
        when(csweb.actif()).thenReturn(true);
        when(depot.enEchec()).thenReturn(2L);
        when(depot.derniereErreur()).thenReturn(Optional.of("HTTP 500"));
        ServiceSurveillance s = service(t0, false);
        s.verifier();
        assertThat(s.problemes()).extracting(Probleme::code).containsExactly("DEPOTS_CSWEB_ECHEC");
        assertThat(s.problemes().get(0).message()).contains("HTTP 500");
    }
}
