package mg.instat.rgph4.application.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.DictionnairesDeclares;
import mg.instat.rgph4.application.dto.EtatBreakout;
import mg.instat.rgph4.application.dto.Probleme;
import mg.instat.rgph4.application.dto.Probleme.Gravite;
import mg.instat.rgph4.application.dto.RelanceBreakout;
import mg.instat.rgph4.application.port.PasserelleBreakout;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Breakout CSWeb tenu à jour par la plateforme (demande d'Oumar du 10/12/2026, après un breakout UD_DICT jamais lancé et des
 * tables recréées à chaque redéclaration de dictionnaire) :
 *  - après chaque déclaration ou mise à jour d'un dictionnaire dans CSWeb, son breakout est relancé (CSWeb refait alors ses tables) ;
 *  - toutes les cinq minutes, l'état de chaque dictionnaire suivi est relu (dernier passage, cas traités, cas en attente) ; des cas
 *    en attente sans passage récent relancent le breakout, ce qui le fait tourner même si le planificateur de CSWeb n'est pas réglé ;
 *  - les problèmes (webhooks injoignables, base cible non configurée, passage en échec, cas bloqués) remontent à la surveillance,
 *    donc au bandeau de l'interface et aux alertes de l'informatique.
 * Les passages se font un par un, dans un fil à part : un passage peut durer plusieurs minutes.
 */
@Slf4j
@Service
public class ServiceBreakout implements ContributeurSurveillance {

    /** Une ligne de l'écran : état lu dans CSWeb, dernière relance de la plateforme, passage en cours ou en file. */
    public record Ligne(String dictionnaire, boolean requis, EtatBreakout etat, RelanceBreakout derniereRelance, boolean enCours,
                        boolean enFile, Instant attenteDepuis) {}
    public record Vue(boolean pilote, Instant derniereLecture, String erreurLecture, List<Ligne> dictionnaires) {}

    private final PasserelleBreakout passerelle;
    private final PasserelleCsweb csweb;
    private final DictionnairesCarto2027 dicos;
    private final ServiceJournal journal;
    private final Clock horloge;
    private final Set<String> requis;
    private final Duration retardMax;
    private final Duration relanceMin;
    private final Duration relanceSansNouveauCas;
    private final ExecutorService fil;

    private final Map<String, String> file = new LinkedHashMap<>();
    private volatile String enCours;
    private final Map<String, RelanceBreakout> relances = new ConcurrentHashMap<>();
    /** Nombre de cas dans CSWeb au moment de la dernière relance : sans nouveau cas, pas de relance automatique avant une heure. */
    private final Map<String, Long> totalALaRelance = new ConcurrentHashMap<>();
    private final Map<String, Instant> attenteDepuis = new ConcurrentHashMap<>();
    private volatile Map<String, EtatBreakout> etats = Map.of();
    private volatile Instant derniereLecture;
    private volatile String erreurLecture;

    @org.springframework.beans.factory.annotation.Autowired
    public ServiceBreakout(PasserelleBreakout passerelle, PasserelleCsweb csweb, DictionnairesCarto2027 dicos, ServiceJournal journal, Clock horloge,
                           @Value("${app.breakout.dictionnaires-requis:UD_DICT,LOC_DICT}") String requis,
                           @Value("${app.breakout.retard-max-min:30}") long retardMaxMin,
                           @Value("${app.breakout.relance-min-min:10}") long relanceMinMin) {
        this(passerelle, csweb, dicos, journal, horloge, requis, retardMaxMin, relanceMinMin, null);
    }

    /** executeur nul : un fil dédié ; les tests passent un exécuteur direct. */
    ServiceBreakout(PasserelleBreakout passerelle, PasserelleCsweb csweb, DictionnairesCarto2027 dicos, ServiceJournal journal, Clock horloge,
                    String requis, long retardMaxMin, long relanceMinMin, ExecutorService executeur) {
        this.passerelle = passerelle; this.csweb = csweb; this.dicos = dicos; this.journal = journal; this.horloge = horloge;
        this.requis = new LinkedHashSet<>(Arrays.stream(requis.split("[,;\\s]+")).map(String::trim).filter(s -> !s.isEmpty()).toList());
        this.retardMax = Duration.ofMinutes(retardMaxMin);
        this.relanceMin = Duration.ofMinutes(relanceMinMin);
        this.relanceSansNouveauCas = Duration.ofHours(1);
        this.fil = executeur != null ? executeur : Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "breakout-csweb"); t.setDaemon(true); return t; });
    }

    @PreDestroy void arreter() { fil.shutdownNow(); }

    /** Dictionnaires suivis : ceux que le reporting lit, puis tous ceux que la plateforme déclare dans CSWeb. */
    public List<String> suivis() {
        LinkedHashSet<String> s = new LinkedHashSet<>(requis);
        s.addAll(dicos.sources().keySet());
        return List.copyOf(s);
    }

    /** Une déclaration de dictionnaire dans CSWeb (bouton ou déclaration automatique) relance son breakout. */
    @EventListener
    public void apresDeclaration(DictionnairesDeclares e) {
        demander(e.dictionnaires(), e.motif() == null ? "dictionnaire déclaré dans CSWeb" : e.motif());
    }

    /** Met des dictionnaires dans la file des passages (sans doublon) ; renvoie ceux qui ont été ajoutés. */
    public List<String> demander(Collection<String> dictionnaires, String motif) {
        if (!passerelle.actif()) return List.of();
        List<String> ajoutes = new ArrayList<>();
        synchronized (file) {
            for (String d : dictionnaires) {
                if (d == null || d.isBlank() || d.equals(enCours) || file.containsKey(d)) continue;
                file.put(d, motif);
                ajoutes.add(d);
            }
        }
        if (!ajoutes.isEmpty()) fil.execute(this::viderFile);
        return ajoutes;
    }

    private void viderFile() {
        while (true) {
            String d, motif;
            synchronized (file) {
                if (enCours != null || file.isEmpty()) return;
                var it = file.entrySet().iterator();
                var e = it.next(); it.remove();
                d = e.getKey(); motif = e.getValue();
                enCours = d;
            }
            try { passage(d, motif); }
            catch (RuntimeException ex) { log.warn("Breakout {} : {}", d, ex.getMessage()); }
            finally { synchronized (file) { enCours = null; } }
        }
    }

    private void passage(String d, String motif) {
        EtatBreakout avant = etats.get(d);
        try {
            List<EtatBreakout> l = passerelle.etats(List.of(d));
            if (!l.isEmpty()) avant = l.get(0);
        } catch (RuntimeException ignore) { /* l'état sera relu à la prochaine surveillance ; on tente quand même le passage */ }
        RelanceBreakout r;
        if (avant != null && !avant.configure()) {
            r = new RelanceBreakout(d, horloge.instant(), motif, false, null, null, null,
                    "base cible du breakout non configurée dans CSWeb (Data Settings) : passage non lancé");
        } else {
            log.info("Breakout {} relancé ({})", d, motif);
            r = passerelle.relancer(d, motif);
            if (avant != null) totalALaRelance.put(d, avant.casTotal());
        }
        relances.put(d, r);
        if (r.ok()) log.info("Breakout {} terminé en {} ms", d, r.dureeMs());
        else log.warn("Breakout {} en échec : {}", d, r.message());
        try {
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("dictionnaire", d); det.put("motif", motif); det.put("ok", r.ok());
            if (r.codeSortie() != null) det.put("codeSortie", r.codeSortie());
            if (r.dureeMs() != null) det.put("dureeMs", r.dureeMs());
            if (r.journal() != null) det.put("journal", r.journal());
            if (!r.ok() && r.message() != null) det.put("message", tronquer(r.message(), 500));
            journal.tracerPour("systeme", r.ok() ? "BREAKOUT_RELANCE" : "BREAKOUT_ECHEC", "SYSTEME", null, det);
        } catch (RuntimeException e) { log.warn("Journal du breakout : {}", e.getMessage()); }
        lire(); // état à jour pour l'écran sans attendre la prochaine surveillance
    }

    /** Relit l'état dans CSWeb puis relance les dictionnaires dont des cas attendent sans passage récent. */
    @Scheduled(fixedDelayString = "${app.breakout.intervalle-ms:300000}", initialDelayString = "${app.breakout.initiale-ms:90000}")
    public void surveiller() {
        if (!passerelle.actif()) return;
        if (!lire()) return;
        Instant maintenant = horloge.instant();
        List<String> aRelancer = new ArrayList<>();
        for (EtatBreakout e : etats.values()) {
            if (!e.configure() || e.casEnAttente() == null || e.casEnAttente() <= 0) continue;
            if (Integer.valueOf(-1).equals(e.dernierCode())) continue; // passage planifié en cours dans CSWeb
            RelanceBreakout derniere = relances.get(e.dictionnaire());
            if (derniere != null) {
                Duration depuis = Duration.between(derniere.le(), maintenant);
                if (depuis.compareTo(relanceMin) < 0) continue;
                boolean nouveauxCas = !Objects.equals(totalALaRelance.get(e.dictionnaire()), e.casTotal());
                if (!nouveauxCas && depuis.compareTo(relanceSansNouveauCas) < 0) continue;
            }
            aRelancer.add(e.dictionnaire());
        }
        if (!aRelancer.isEmpty()) demander(aRelancer, "cas en attente de breakout");
    }

    /** Lit l'état des dictionnaires suivis ; faux si CSWeb n'a pas répondu. */
    synchronized boolean lire() {
        Instant maintenant = horloge.instant();
        try {
            Map<String, EtatBreakout> m = new LinkedHashMap<>();
            for (EtatBreakout e : passerelle.etats(suivis())) m.put(e.dictionnaire(), e);
            etats = m;
            erreurLecture = null;
            for (EtatBreakout e : m.values()) {
                if (e.configure() && e.casEnAttente() != null && e.casEnAttente() > 0) attenteDepuis.putIfAbsent(e.dictionnaire(), maintenant);
                else attenteDepuis.remove(e.dictionnaire());
            }
            return true;
        } catch (RuntimeException ex) {
            erreurLecture = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            log.warn("État du breakout CSWeb illisible : {}", erreurLecture);
            return false;
        } finally {
            derniereLecture = maintenant;
        }
    }

    @Override
    public List<Probleme> problemes(Instant maintenant) {
        List<Probleme> l = new ArrayList<>();
        if (!passerelle.actif()) {
            if (csweb.actif()) l.add(new Probleme("BREAKOUT_NON_PILOTE", Gravite.AVERTISSEMENT,
                    "Jeton des webhooks CSWeb absent (CSWEB_WEBHOOK_JETON) : le breakout n'est ni relancé ni surveillé par la plateforme", maintenant));
            return l;
        }
        if (erreurLecture != null) {
            l.add(new Probleme("BREAKOUT_INJOIGNABLE", Gravite.CRITIQUE, "État du breakout illisible dans CSWeb : " + erreurLecture, maintenant));
            return l;
        }
        if (derniereLecture == null) return l;
        List<String> nonConfigures = requis.stream().filter(d -> { EtatBreakout e = etats.get(d); return e == null || !e.configure(); }).toList();
        if (!nonConfigures.isEmpty()) l.add(new Probleme("BREAKOUT_NON_CONFIGURE", Gravite.CRITIQUE,
                "Breakout sans base cible dans CSWeb (Data Settings) pour " + String.join(", ", nonConfigures) + " : les indicateurs terrain restent vides", maintenant));
        List<String> echecs = new ArrayList<>();
        for (String d : suivis()) {
            RelanceBreakout r = relances.get(d);
            EtatBreakout e = etats.get(d);
            if (r != null && !r.ok() && (e == null || e.configure())) echecs.add(d + " (" + tronquer(r.message(), 160) + ")");
            else if (r == null && e != null && e.configure() && e.dernierCode() != null && e.dernierCode() != 0 && e.dernierCode() != -1)
                echecs.add(d + " (passage planifié du " + e.dernierPassage() + " sorti en code " + e.dernierCode() + ")");
        }
        if (!echecs.isEmpty()) l.add(new Probleme("BREAKOUT_ECHEC", Gravite.CRITIQUE, "Breakout en échec : " + String.join(" ; ", echecs), maintenant));
        List<String> bloques = new ArrayList<>();
        for (Map.Entry<String, Instant> a : attenteDepuis.entrySet()) {
            Duration depuis = Duration.between(a.getValue(), maintenant);
            EtatBreakout e = etats.get(a.getKey());
            if (e != null && depuis.compareTo(retardMax) > 0)
                bloques.add(a.getKey() + " : " + e.casEnAttente() + " cas en attente depuis " + depuis.toMinutes() + " min");
        }
        if (!bloques.isEmpty()) l.add(new Probleme("BREAKOUT_BLOQUE", Gravite.CRITIQUE, "Breakout bloqué, " + String.join(" ; ", bloques), maintenant));
        return l;
    }

    /** État pour l'écran (dernière lecture, sans appel à CSWeb). */
    public Vue vue() {
        List<Ligne> l = new ArrayList<>();
        Set<String> enFile;
        synchronized (file) { enFile = new HashSet<>(file.keySet()); }
        for (String d : suivis())
            l.add(new Ligne(d, requis.contains(d), etats.get(d), relances.get(d), d.equals(enCours), enFile.contains(d), attenteDepuis.get(d)));
        return new Vue(passerelle.actif(), derniereLecture, erreurLecture, l);
    }

    private static String tronquer(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n) + "…"; }
}
