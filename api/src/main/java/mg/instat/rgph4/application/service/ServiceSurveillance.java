package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.EtatSauvegarde;
import mg.instat.rgph4.application.dto.Probleme;
import mg.instat.rgph4.application.dto.Probleme.Gravite;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.StockageFichiers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Surveillance technique (sprint G16) : toutes les cinq minutes, constate les problèmes (sources CSWeb en panne, dépôts en échec,
 * disque faible, certificat proche de l'expiration, sauvegarde absente ou en retard), les expose à la sonde publique et à
 * l'interface, et prévient l'informatique par les canaux configurés quand un problème apparaît ou disparaît.
 */
@Slf4j
@Service
public class ServiceSurveillance {

    public record Sonde(String etat, List<String> problemes) {}

    private final FournisseurConcessions sources;
    private final PasserelleCsweb csweb;
    private final ServiceDepotCsweb depot;
    private final StockageFichiers stockage;
    private final ServiceJournal journal;
    private final List<EmetteurAlertes> emetteurs;
    private final ObjectMapper json;
    private final Clock horloge;
    private final long disqueMinOctets;
    private final Path certificat;
    private final int certificatJoursMin;
    private final boolean sauvegardeAttendue;
    private final Duration sauvegardeMax;
    private final mg.instat.rgph4.application.port.SourceReplication replication;
    private final boolean replicationAttendue;
    private final long replicationRetardMaxOctets;
    private final List<String> destinataires;
    private final List<ContributeurSurveillance> contributeurs;
    private volatile Map<String, Probleme> courants = new LinkedHashMap<>();
    private volatile Instant derniereVerification;

    public ServiceSurveillance(FournisseurConcessions sources, PasserelleCsweb csweb, ServiceDepotCsweb depot, StockageFichiers stockage,
                               ServiceJournal journal, List<EmetteurAlertes> emetteurs, ObjectMapper json, Clock horloge,
                               @Value("${app.surveillance.disque-min-mo:2048}") long disqueMinMo,
                               @Value("${app.surveillance.certificat:}") String certificat,
                               @Value("${app.surveillance.certificat-jours-min:14}") int certificatJoursMin,
                               @Value("${app.surveillance.sauvegarde-attendue:false}") boolean sauvegardeAttendue,
                               @Value("${app.surveillance.sauvegarde-max-heures:26}") int sauvegardeMaxHeures,
                               @Value("${app.alertes.destinataires:}") String destinataires,
                               mg.instat.rgph4.application.port.SourceReplication replication,
                               @Value("${app.surveillance.replication-attendue:false}") boolean replicationAttendue,
                               @Value("${app.surveillance.replication-retard-max-mo:64}") long replicationRetardMaxMo,
                               List<ContributeurSurveillance> contributeurs) {
        this.contributeurs = contributeurs == null ? List.of() : contributeurs;
        this.sources = sources; this.csweb = csweb; this.depot = depot; this.stockage = stockage; this.journal = journal;
        this.emetteurs = emetteurs; this.json = json; this.horloge = horloge;
        this.disqueMinOctets = disqueMinMo * 1024 * 1024;
        this.certificat = certificat == null || certificat.isBlank() ? null : Path.of(certificat);
        this.certificatJoursMin = certificatJoursMin;
        this.sauvegardeAttendue = sauvegardeAttendue;
        this.sauvegardeMax = Duration.ofHours(sauvegardeMaxHeures);
        this.replication = replication; this.replicationAttendue = replicationAttendue; this.replicationRetardMaxOctets = replicationRetardMaxMo * 1024 * 1024;
        this.destinataires = Arrays.stream(destinataires.split("[,;\\s]+")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** Problèmes en cours, les critiques d'abord. */
    public List<Probleme> problemes() {
        return courants.values().stream().sorted(Comparator.comparing((Probleme p) -> p.gravite()).reversed().thenComparing(Probleme::code)).toList();
    }

    /** Pour la sonde externe : DEGRADE dès qu'un problème critique est en cours, codes seulement (pas de détail hors session). */
    public Sonde sonde() {
        if (derniereVerification == null) verifier();
        List<String> codes = problemes().stream().filter(p -> p.gravite() == Gravite.CRITIQUE).map(Probleme::code).toList();
        return new Sonde(codes.isEmpty() ? "OK" : "DEGRADE", codes);
    }

    /** Dernière sauvegarde (fichier .sauvegarde.json écrit par le script), ou vide si aucune n'a jamais été faite. */
    public Optional<EtatSauvegarde> sauvegarde() {
        Path f = stockage.racine().resolve(".sauvegarde.json");
        if (!Files.isReadable(f)) return Optional.empty();
        try { return Optional.of(json.readValue(Files.readString(f), EtatSauvegarde.class)); }
        catch (IOException e) { log.warn("Fichier d'état de sauvegarde illisible : {}", e.getMessage()); return Optional.empty(); }
    }

    @Scheduled(fixedDelayString = "${app.surveillance.intervalle-ms:300000}", initialDelayString = "${app.surveillance.initiale-ms:60000}")
    public synchronized void verifier() {
        Instant maintenant = horloge.instant();
        Map<String, Probleme> trouves = new LinkedHashMap<>();
        for (Probleme p : constater(maintenant)) {
            Probleme ancien = courants.get(p.code());
            trouves.put(p.code(), ancien == null ? p : p.avecDepuis(ancien.depuis()));
        }
        List<Probleme> nouveaux = trouves.values().stream().filter(p -> !courants.containsKey(p.code())).toList();
        List<Probleme> resolus = courants.values().stream().filter(p -> !trouves.containsKey(p.code())).toList();
        courants = trouves;
        derniereVerification = maintenant;
        if (!nouveaux.isEmpty()) signaler("Alerte", nouveaux, "SURVEILLANCE_ALERTE");
        if (!resolus.isEmpty()) signaler("Rétabli", resolus, "SURVEILLANCE_RETABLIE");
    }

    /** Constate les problèmes à cet instant (sans mémoire) ; chaque contrôle est protégé pour qu'une exception n'en masque pas un autre. */
    List<Probleme> constater(Instant maintenant) {
        List<Probleme> l = new ArrayList<>();
        try {
            Map<String, SituationSource> s = sources.situations();
            SituationSource b = s.get("breakout"), sy = s.get("synchroCsweb");
            if (b != null && b.etat() == SituationSource.Etat.PANNE) l.add(new Probleme("BREAKOUT_PANNE", Gravite.CRITIQUE, "Base de breakout CSWeb injoignable : " + b.message(), maintenant));
            if (b != null && b.etat() == SituationSource.Etat.VUE_ABSENTE) l.add(new Probleme("BREAKOUT_VUE_ABSENTE", Gravite.AVERTISSEMENT, "Vue SQL du breakout absente : " + b.message(), maintenant));
            if (sy != null && sy.etat() == SituationSource.Etat.PANNE) l.add(new Probleme("SYNCHRO_PANNE", Gravite.CRITIQUE, "Historique de synchronisation CSWeb injoignable : " + sy.message(), maintenant));
        } catch (Exception e) { log.warn("Surveillance des sources : {}", e.getMessage()); }
        try {
            if (csweb.actif() && depot.enEchec() > 0) l.add(new Probleme("DEPOTS_CSWEB_ECHEC", Gravite.CRITIQUE, depot.enEchec() + " dépôt(s) CSWeb en échec : " + depot.derniereErreur().orElse(""), maintenant));
        } catch (Exception e) { log.warn("Surveillance des dépôts : {}", e.getMessage()); }
        try {
            Path r = stockage.racine();
            if (Files.isDirectory(r)) {
                long libre = Files.getFileStore(r).getUsableSpace();
                if (libre < disqueMinOctets) l.add(new Probleme("DISQUE_FAIBLE", Gravite.CRITIQUE, "Espace disque du stockage : " + (libre / 1024 / 1024) + " Mo libres (minimum " + (disqueMinOctets / 1024 / 1024) + " Mo)", maintenant));
            }
        } catch (Exception e) { log.warn("Surveillance du disque : {}", e.getMessage()); }
        try {
            if (certificat != null && Files.isReadable(certificat)) {
                X509Certificate c = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(Files.newInputStream(certificat));
                long jours = Duration.between(maintenant, c.getNotAfter().toInstant()).toDays();
                if (jours < 0) l.add(new Probleme("CERTIFICAT_EXPIRE", Gravite.CRITIQUE, "Certificat TLS expiré depuis " + (-jours) + " jour(s)", maintenant));
                else if (jours < certificatJoursMin) l.add(new Probleme("CERTIFICAT_EXPIRE_BIENTOT", Gravite.AVERTISSEMENT, "Certificat TLS expire dans " + jours + " jour(s) : vérifier le renouvellement", maintenant));
            }
        } catch (Exception e) { log.warn("Surveillance du certificat : {}", e.getMessage()); }
        try {
            Optional<EtatSauvegarde> sv = sauvegarde();
            if (sv.isEmpty()) { if (sauvegardeAttendue) l.add(new Probleme("SAUVEGARDE_ABSENTE", Gravite.CRITIQUE, "Aucune sauvegarde n'a encore été faite (deploy/scripts/sauvegarder.sh)", maintenant)); }
            else {
                EtatSauvegarde e = sv.get();
                if (!e.ok()) l.add(new Probleme("SAUVEGARDE_ECHEC", Gravite.CRITIQUE, "La dernière sauvegarde a échoué : " + e.message(), maintenant));
                else if (e.date() != null && Duration.between(e.date(), maintenant).compareTo(sauvegardeMax) > 0) l.add(new Probleme("SAUVEGARDE_EN_RETARD", Gravite.CRITIQUE, "Dernière sauvegarde il y a " + Duration.between(e.date(), maintenant).toHours() + " h", maintenant));
                else if (!e.horsSite()) l.add(new Probleme("SAUVEGARDE_SUR_PLACE", Gravite.AVERTISSEMENT, "La sauvegarde reste sur le serveur (aucune destination hors site)", maintenant));
            }
        } catch (Exception e) { log.warn("Surveillance de la sauvegarde : {}", e.getMessage()); }
        try {
            if (replicationAttendue) {
                Optional<mg.instat.rgph4.application.dto.EtatReplication> r = replication.etat();
                if (r.isEmpty()) l.add(new Probleme("REPLICATION_ILLISIBLE", Gravite.AVERTISSEMENT, "État de la réplication PostgreSQL illisible", maintenant));
                else if (!r.get().primaire()) l.add(new Probleme("REPLICATION_SECONDAIRE", Gravite.AVERTISSEMENT, "Cette base est un secondaire en réplication (lecture seule) : la plateforme ne devrait pas tourner ici sans bascule", maintenant));
                else if (r.get().secondaires().isEmpty()) l.add(new Probleme("REPLICATION_ABSENTE", Gravite.CRITIQUE, "Aucun serveur secondaire raccordé à la réplication PostgreSQL (deploy/scripts/replication.sh etat)", maintenant));
                else r.get().secondaires().stream().filter(x -> x.retardOctets() != null && x.retardOctets() > replicationRetardMaxOctets).findFirst()
                        .ifPresent(x -> l.add(new Probleme("REPLICATION_EN_RETARD", Gravite.AVERTISSEMENT, "Secondaire " + x.adresse() + " en retard de " + (x.retardOctets() / 1024 / 1024) + " Mo", maintenant)));
            }
        } catch (Exception e) { log.warn("Surveillance de la réplication : {}", e.getMessage()); }
        for (ContributeurSurveillance c : contributeurs) {
            try { l.addAll(c.problemes(maintenant)); }
            catch (Exception e) { log.warn("Surveillance ({}) : {}", c.getClass().getSimpleName(), e.getMessage()); }
        }
        return l;
    }

    /** État de la réplication pour l'écran Système (vide si non lisible). */
    public Optional<mg.instat.rgph4.application.dto.EtatReplication> replication() { return replication.etat(); }

    private void signaler(String prefixe, List<Probleme> liste, String action) {
        String texte = liste.stream().map(p -> "- [" + p.gravite() + "] " + p.code() + " : " + p.message()).collect(Collectors.joining("\n"));
        String sujet = "[RGPH-4 plateforme] " + prefixe + " : " + liste.stream().map(Probleme::code).collect(Collectors.joining(", "));
        if (action.endsWith("ALERTE")) log.warn("{}\n{}", sujet, texte); else log.info("{}\n{}", sujet, texte);
        try { journal.tracerPour("systeme", action, "SYSTEME", null, Map.of("codes", liste.stream().map(Probleme::code).toList(), "detail", texte)); }
        catch (Exception e) { log.warn("Journal de surveillance : {}", e.getMessage()); }
        for (EmetteurAlertes em : emetteurs) {
            if (!em.actif()) continue;
            try { em.envoyer(sujet, texte, destinataires); }
            catch (Exception e) { log.warn("Alerte non envoyée par {} : {}", em.canal(), e.getMessage()); }
        }
    }
}
