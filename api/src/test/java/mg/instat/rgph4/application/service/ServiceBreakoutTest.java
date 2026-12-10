package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.DictionnairesDeclares;
import mg.instat.rgph4.application.dto.EtatBreakout;
import mg.instat.rgph4.application.dto.Probleme;
import mg.instat.rgph4.application.dto.RelanceBreakout;
import mg.instat.rgph4.application.port.PasserelleBreakout;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Relance du breakout après une déclaration de dictionnaire, relance des cas en attente, et problèmes remontés à la surveillance. */
class ServiceBreakoutTest {

    /** Horloge réglable. */
    static class Horloge extends Clock {
        Instant t = Instant.parse("2026-12-10T10:00:00Z");
        public ZoneId getZone() { return ZoneId.of("UTC"); }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return t; }
    }

    /** Exécute tout de suite, dans le fil de l'appelant. */
    static class Direct extends AbstractExecutorService {
        public void shutdown() {}
        public List<Runnable> shutdownNow() { return List.of(); }
        public boolean isShutdown() { return false; }
        public boolean isTerminated() { return false; }
        public boolean awaitTermination(long t, TimeUnit u) { return true; }
        public void execute(Runnable r) { r.run(); }
    }

    /** CSWeb simulé : états réglables, relances enregistrées. */
    class Faux implements PasserelleBreakout {
        boolean actif = true;
        RuntimeException panne;
        final Map<String, EtatBreakout> etats = new LinkedHashMap<>();
        final List<String> relances = new ArrayList<>();
        boolean relanceOk = true;
        public boolean actif() { return actif; }
        public RelanceBreakout relancer(String d, String motif) {
            relances.add(d);
            return new RelanceBreakout(d, horloge.instant(), motif, relanceOk, relanceOk ? 0 : 255, 1200L, d + "-api.log", relanceOk ? null : "dropping table failed");
        }
        public List<EtatBreakout> etats(Collection<String> d) {
            if (panne != null) throw panne;
            return d.stream().map(etats::get).filter(Objects::nonNull).toList();
        }
    }

    final Horloge horloge = new Horloge();
    final Faux faux = new Faux();
    final PasserelleCsweb csweb = mock(PasserelleCsweb.class);
    final ServiceJournal journal = mock(ServiceJournal.class);
    final DictionnairesCarto2027 dicos = new DictionnairesCarto2027(Map.of(), new LinkedHashMap<>(Map.of("REF_PREZD_DICT", "{}")));

    ServiceBreakout service() {
        return new ServiceBreakout(faux, csweb, dicos, journal, horloge, "UD_DICT,LOC_DICT", 30, 10, new Direct());
    }

    static EtatBreakout etat(String d, boolean configure, long total, Long attente, Integer code) {
        return new EtatBreakout(d, configure, configure ? "postgres:5432/csweb_analytics" : null, false, null, null, null, code, total,
                attente == null ? null : total - attente, attente, null);
    }

    @Test
    void une_declaration_relance_le_breakout_des_dictionnaires_configures_seulement() {
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 10, 0L, 0));
        faux.etats.put("REF_PREZD_DICT", etat("REF_PREZD_DICT", false, 3, null, null));
        var s = service();
        s.apresDeclaration(new DictionnairesDeclares(List.of("UD_DICT", "REF_PREZD_DICT"), "test"));
        assertThat(faux.relances).containsExactly("UD_DICT");
        var lignes = s.vue().dictionnaires();
        assertThat(lignes).filteredOn(l -> l.dictionnaire().equals("REF_PREZD_DICT")).singleElement()
                .satisfies(l -> assertThat(l.derniereRelance().message()).contains("non configurée"));
        verify(journal).tracerPour(eq("systeme"), eq("BREAKOUT_RELANCE"), eq("SYSTEME"), isNull(), anyMap());
    }

    @Test
    void des_cas_en_attente_relancent_le_breakout_mais_pas_en_boucle() {
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 10, 4L, 0));
        faux.etats.put("LOC_DICT", etat("LOC_DICT", true, 5, 0L, 0));
        var s = service();
        s.surveiller();
        assertThat(faux.relances).containsExactly("UD_DICT");
        horloge.t = horloge.t.plus(Duration.ofMinutes(15)); // toujours 4 en attente, aucun nouveau cas : on n'insiste pas
        s.surveiller();
        assertThat(faux.relances).hasSize(1);
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 12, 6L, 0)); // nouveaux cas reçus
        s.surveiller();
        assertThat(faux.relances).containsExactly("UD_DICT", "UD_DICT");
    }

    @Test
    void un_passage_planifie_en_cours_n_est_pas_doublé() {
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 10, 4L, -1));
        faux.etats.put("LOC_DICT", etat("LOC_DICT", true, 5, 0L, 0));
        service().surveiller();
        assertThat(faux.relances).isEmpty();
    }

    @Test
    void problemes_non_configure_echec_bloque_injoignable() {
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 10, 4L, 0));
        faux.etats.put("LOC_DICT", etat("LOC_DICT", false, 5, null, null));
        faux.relanceOk = false;
        var s = service();
        s.surveiller();
        assertThat(codes(s)).contains("BREAKOUT_NON_CONFIGURE", "BREAKOUT_ECHEC").doesNotContain("BREAKOUT_BLOQUE");
        horloge.t = horloge.t.plus(Duration.ofMinutes(31));
        s.surveiller();
        assertThat(codes(s)).contains("BREAKOUT_BLOQUE");
        faux.panne = new IllegalStateException("HTTP 401 : invalid_token");
        s.surveiller();
        assertThat(s.problemes(horloge.instant())).singleElement().satisfies(p -> {
            assertThat(p.code()).isEqualTo("BREAKOUT_INJOIGNABLE");
            assertThat(p.message()).contains("invalid_token");
        });
    }

    @Test
    void tout_va_bien_aucun_probleme() {
        faux.etats.put("UD_DICT", etat("UD_DICT", true, 10, 0L, 0));
        faux.etats.put("LOC_DICT", etat("LOC_DICT", true, 5, 0L, 0));
        var s = service();
        s.surveiller();
        assertThat(s.problemes(horloge.instant())).isEmpty();
        assertThat(faux.relances).isEmpty();
    }

    @Test
    void sans_jeton_un_avertissement_si_csweb_est_branche() {
        faux.actif = false;
        when(csweb.actif()).thenReturn(true);
        var s = service();
        s.apresDeclaration(new DictionnairesDeclares(List.of("UD_DICT"), null));
        assertThat(faux.relances).isEmpty();
        assertThat(codes(s)).containsExactly("BREAKOUT_NON_PILOTE");
    }

    private List<String> codes(ServiceBreakout s) { return s.problemes(horloge.instant()).stream().map(Probleme::code).toList(); }
}
