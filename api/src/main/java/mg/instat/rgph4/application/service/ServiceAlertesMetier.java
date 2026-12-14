package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Alertes métier sortantes (sprint G6). Deux règles, appliquées par une tâche planifiée :
 *  - retard par district : dès qu'un district porte des anomalies des types configurés (tablette sans synchro depuis 48 h, pré-ZD
 *    sans donnée, carte absente…), un message part aux superviseurs du district et de la région (courriel de leur compte) et sur
 *    le webhook ; le district n'est relancé qu'une fois par période de rappel ;
 *  - résumé quotidien au national à l'heure locale configurée : avancement, anomalies par type et par région, signalements ouverts.
 * Chaque envoi est consigné (table alertes_envoyees), même sans canal configuré, pour que le central voie ce qui aurait dû partir.
 * Les canaux sont ceux de la surveillance technique (courriel SMTP, webhook de messagerie : Slack, Teams, n8n, passerelle WhatsApp).
 */
@Service
public class ServiceAlertesMetier {

    private static final Logger log = LoggerFactory.getLogger(ServiceAlertesMetier.class);
    private static final Map<String, String> LIBELLES = Map.ofEntries(
            Map.entry("TABLETTE_SANS_SYNCHRO", "tablettes sans synchronisation (48 h ou jamais)"), Map.entry("PREZD_SANS_DONNEES", "pré-ZD affectées sans aucune donnée"),
            Map.entry("PREZD_SANS_CARTE", "pré-ZD affectées sans carte publiée"), Map.entry("LIMITE_TROP_DETAILLEE", "limites de plus de 2 000 sommets non envoyées aux tablettes"), Map.entry("COMMUNE_SANS_CARTE", "communes sans carte map_"),
            Map.entry("COMMUNE_NON_AFFECTEE", "communes découpées sans équipe"), Map.entry("ILOT_TERMINE_SANS_STRUCTURE", "îlots terminés sans structure"),
            Map.entry("MENAGES_SUPERIEURS", "ménages très au-dessus de l'estimation"), Map.entry("MENAGES_INFERIEURS", "pré-ZD terminées sous la moitié des ménages"),
            Map.entry("STRUCTURES_SANS_GPS", "structures sans GPS"), Map.entry("STRUCTURES_HORS_PREZD", "structures hors de la pré-ZD"), Map.entry("DOUBLONS", "structures en double"));

    private final ServiceReporting reporting;
    private final AlerteEnvoyeeRepository alertes;
    private final UtilisateurRepository utilisateurs;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final SignalementRepository signalements;
    private final ServiceJournal journal;
    private final List<EmetteurAlertes> emetteurs;
    private final Clock horloge;
    private final boolean actif;
    private final Set<String> types;
    private final int rappelHeures;
    private final int resumeHeure;
    private final ZoneId fuseau;
    private final List<String> destinatairesNationaux;

    public ServiceAlertesMetier(ServiceReporting reporting, AlerteEnvoyeeRepository alertes, UtilisateurRepository utilisateurs, DistrictRepository districts,
                                RegionRepository regions, SignalementRepository signalements, ServiceJournal journal, List<EmetteurAlertes> emetteurs, Clock horloge,
                                @Value("${app.alertes.metier.actif:true}") boolean actif, @Value("${app.alertes.metier.types:}") String types,
                                @Value("${app.alertes.metier.rappel-heures:24}") int rappelHeures, @Value("${app.alertes.metier.resume-heure:7}") int resumeHeure,
                                @Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau, @Value("${app.alertes.destinataires:}") String destinataires) {
        this.reporting = reporting; this.alertes = alertes; this.utilisateurs = utilisateurs; this.districts = districts; this.regions = regions;
        this.signalements = signalements; this.journal = journal; this.emetteurs = emetteurs; this.horloge = horloge;
        this.actif = actif; this.types = separer(types).stream().map(String::toUpperCase).collect(Collectors.toCollection(LinkedHashSet::new));
        this.rappelHeures = Math.max(1, rappelHeures); this.resumeHeure = resumeHeure;
        ZoneId z; try { z = ZoneId.of(fuseau); } catch (Exception e) { z = ZoneId.of("Indian/Antananarivo"); } this.fuseau = z;
        this.destinatairesNationaux = separer(destinataires);
    }

    // ------------------------------------------------------------------ tâche planifiée

    @Scheduled(fixedDelayString = "${app.alertes.metier.intervalle-ms:3600000}", initialDelayString = "${app.alertes.metier.initiale-ms:180000}")
    public void tache() {
        if (!actif) return;
        try { verifier(false); } catch (Exception e) { log.warn("Alertes métier : {}", e.getMessage()); }
    }

    /** Applique les règles maintenant ; {@code forcer} ignore la période de rappel et l'heure du résumé (bouton « vérifier maintenant »). */
    @Transactional
    public Vues.BilanAlertes verifier(boolean forcer) {
        List<AlerteEnvoyee> emises = new ArrayList<>();
        emises.addAll(retardsParDistrict(forcer));
        resumeQuotidien(forcer).ifPresent(emises::add);
        return bilan(emises);
    }

    /** Envoi d'un message de test sur les canaux configurés, vers les destinataires nationaux. */
    @Transactional
    public Vues.BilanAlertes tester(String login) {
        String sujet = "[RGPH-4] Test des alertes";
        String texte = "Message de test envoyé par " + login + " le " + LocalDateTime.now(horloge.withZone(fuseau)).withNano(0) + " (" + fuseau + ").\n"
                + "Si vous le recevez, les alertes métier de la plateforme vous parviendront par ce canal.";
        return bilan(List.of(emettre(AlerteEnvoyee.Type.TEST, "TEST", null, null, sujet, texte, destinatairesNationaux, 0)));
    }

    @Transactional(readOnly = true)
    public List<Vues.AlerteVue> historique() {
        Map<String, String> noms = districts.findAll().stream().collect(Collectors.toMap(District::getCode, District::getNom, (a, b) -> a));
        return alertes.findAllByOrderByEnvoyeLeDesc(PageRequest.of(0, 200)).stream().map(a -> vue(a, noms)).toList();
    }

    @Transactional(readOnly = true)
    public Vues.ReglesAlertes regles() {
        List<Utilisateur> sup = utilisateurs.findAll().stream().filter(Utilisateur::isActif).filter(u -> u.getRole() == Role.SUPERVISEUR_REGIONAL
                || u.getRole() == Role.SUPERVISEUR_DEPARTEMENTAL || u.getRole() == Role.SUPERVISEUR_NATIONAL).toList();
        long avec = sup.stream().filter(u -> courriel(u) != null).count();
        return new Vues.ReglesAlertes(actif, List.copyOf(types), rappelHeures, resumeHeure, fuseau.getId(),
                emetteurs.stream().filter(EmetteurAlertes::actif).map(EmetteurAlertes::canal).toList(), destinatairesNationaux, (int) avec, (int) (sup.size() - avec));
    }

    // ------------------------------------------------------------------ règles

    private List<AlerteEnvoyee> retardsParDistrict(boolean forcer) {
        if (types.isEmpty()) return List.of();
        List<Vues.Anomalie> toutes = reporting.anomalies().stream().filter(a -> types.contains(a.type()) && a.districtCode() != null).toList();
        if (toutes.isEmpty()) return List.of();
        Map<String, List<Vues.Anomalie>> parDistrict = toutes.stream().collect(Collectors.groupingBy(Vues.Anomalie::districtCode, TreeMap::new, Collectors.toList()));
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d, (a, b) -> a));
        Map<String, String> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, Region::getNom, (a, b) -> a));
        List<Utilisateur> actifs = utilisateurs.findAll().stream().filter(Utilisateur::isActif).toList();
        Instant limite = horloge.instant().minus(Duration.ofHours(rappelHeures));
        List<AlerteEnvoyee> res = new ArrayList<>();
        for (var e : parDistrict.entrySet()) {
            String cle = "RETARD:" + e.getKey();
            if (!forcer && alertes.existsByCleAndEnvoyeLeAfter(cle, limite)) continue;
            District d = ds.get(e.getKey());
            String region = d == null ? e.getValue().get(0).regionCode() : d.getRegionCode();
            String nomDistrict = d == null ? e.getKey() : d.getNom();
            List<String> dest = actifs.stream().filter(u -> (u.getRole() == Role.SUPERVISEUR_DEPARTEMENTAL || u.getRole() == Role.CONTROLEUR) && e.getKey().equals(u.getDistrictCode())
                            || u.getRole() == Role.SUPERVISEUR_REGIONAL && region != null && region.equals(u.getRegionCode()))
                    .map(ServiceAlertesMetier::courriel).filter(Objects::nonNull).distinct().toList();
            Map<String, List<Vues.Anomalie>> parType = e.getValue().stream().collect(Collectors.groupingBy(Vues.Anomalie::type, LinkedHashMap::new, Collectors.toList()));
            StringBuilder sb = new StringBuilder();
            sb.append("District ").append(nomDistrict).append(region == null ? "" : " (" + rs.getOrDefault(region, region) + ")").append(" : ")
                    .append(e.getValue().size()).append(" point(s) en retard au ").append(LocalDate.now(horloge.withZone(fuseau))).append(".\n\n");
            parType.forEach((t, l) -> {
                sb.append("• ").append(l.size()).append(' ').append(LIBELLES.getOrDefault(t, t.toLowerCase())).append('\n');
                l.stream().limit(12).forEach(a -> sb.append("   - ").append(ou(a)).append(a.detail() == null ? "" : " : " + a.detail()).append('\n'));
                if (l.size() > 12) sb.append("   … et ").append(l.size() - 12).append(" autre(s)\n");
            });
            sb.append("\nDétail et suivi : page Contrôles de la plateforme.");
            String sujet = "[RGPH-4] " + e.getValue().size() + " retard(s) dans le district " + nomDistrict;
            res.add(emettre(AlerteEnvoyee.Type.RETARD_DISTRICT, cle, region, e.getKey(), sujet, sb.toString(), dest, e.getValue().size()));
        }
        return res;
    }

    private Optional<AlerteEnvoyee> resumeQuotidien(boolean forcer) {
        if (resumeHeure < 0 && !forcer) return Optional.empty();
        ZonedDateTime maintenant = horloge.instant().atZone(fuseau);
        String cle = "RESUME:" + maintenant.toLocalDate();
        if (!forcer) {
            if (maintenant.getHour() < resumeHeure) return Optional.empty();
            if (alertes.existsByCleAndEnvoyeLeAfter(cle, maintenant.toLocalDate().atStartOfDay(fuseau).toInstant())) return Optional.empty();
        }
        Vues.Synthese sy = reporting.synthese();
        List<Vues.Anomalie> an = reporting.anomalies();
        Map<String, String> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, Region::getNom, (a, b) -> a));
        long aTraiter = signalements.countByStatut(Signalement.Statut.A_TRAITER), enCours = signalements.countByStatut(Signalement.Statut.EN_COURS);
        Instant seuil = horloge.instant().minus(Duration.ofDays(7));
        long anciens = signalements.findAllByOrderByCreeLeDesc().stream()
                .filter(s -> (s.getStatut() == Signalement.Statut.A_TRAITER || s.getStatut() == Signalement.Statut.EN_COURS) && s.getCreeLe().isBefore(seuil)).count();
        StringBuilder sb = new StringBuilder();
        sb.append("Résumé du ").append(maintenant.toLocalDate()).append(" (").append(fuseau).append(")\n\n");
        sb.append("Avancement : ").append(sy.preZdValidees()).append(" pré-ZD validées sur ").append(sy.nbPreZd()).append(" (").append(sy.tauxAvancement()).append(" %), ")
                .append(sy.ilotsTermines()).append('/').append(sy.nbIlots()).append(" îlots terminés, ").append(sy.decoupagesEnAttente()).append(" découpage(s) à valider.\n");
        sb.append("Communes : ").append(sy.nbCommunesAffectees()).append('/').append(sy.nbCommunes()).append(" affectées ; équipes : ").append(sy.nbEquipes()).append(".\n\n");
        sb.append("Anomalies (").append(an.size()).append(") par type :\n");
        an.stream().collect(Collectors.groupingBy(Vues.Anomalie::type, TreeMap::new, Collectors.counting()))
                .forEach((t, n) -> sb.append("• ").append(n).append(' ').append(LIBELLES.getOrDefault(t, t.toLowerCase())).append('\n'));
        sb.append("\nAnomalies par région :\n");
        an.stream().collect(Collectors.groupingBy(a -> a.regionCode() == null ? "?" : a.regionCode(), TreeMap::new, Collectors.counting()))
                .forEach((r, n) -> sb.append("• ").append(rs.getOrDefault(r, r)).append(" : ").append(n).append('\n'));
        sb.append("\nSignalements : ").append(aTraiter).append(" à traiter, ").append(enCours).append(" en cours, ").append(anciens).append(" ouvert(s) depuis plus de 7 jours.\n");
        String sujet = "[RGPH-4] Résumé quotidien : " + sy.tauxAvancement() + " % d'avancement, " + an.size() + " anomalie(s), " + (aTraiter + enCours) + " signalement(s) ouvert(s)";
        List<String> dest = new ArrayList<>(destinatairesNationaux);
        utilisateurs.findAll().stream().filter(Utilisateur::isActif).filter(u -> u.getRole() == Role.SUPERVISEUR_NATIONAL || u.getRole() == Role.ADMIN)
                .map(ServiceAlertesMetier::courriel).filter(Objects::nonNull).forEach(dest::add);
        return Optional.of(emettre(AlerteEnvoyee.Type.RESUME_QUOTIDIEN, cle, null, null, sujet, sb.toString(), dest.stream().distinct().toList(), an.size()));
    }

    // ------------------------------------------------------------------ envoi et trace

    private AlerteEnvoyee emettre(AlerteEnvoyee.Type type, String cle, String region, String district, String sujet, String texte, List<String> dest, int nb) {
        List<String> ok = new ArrayList<>(); List<String> erreurs = new ArrayList<>();
        for (EmetteurAlertes em : emetteurs) {
            if (!em.actif()) continue;
            if ("courriel".equals(em.canal()) && dest.isEmpty()) continue;
            try { em.envoyer(sujet, texte, dest); ok.add(em.canal()); }
            catch (Exception e) { erreurs.add(em.canal() + " : " + e.getMessage()); log.warn("Alerte métier non envoyée par {} : {}", em.canal(), e.getMessage()); }
        }
        AlerteEnvoyee.Statut statut = !ok.isEmpty() ? AlerteEnvoyee.Statut.ENVOYEE : erreurs.isEmpty() ? AlerteEnvoyee.Statut.SANS_CANAL : AlerteEnvoyee.Statut.ECHEC;
        AlerteEnvoyee a = alertes.save(AlerteEnvoyee.builder().type(type).cle(cle).regionCode(region).districtCode(district).sujet(sujet).texte(texte)
                .destinataires(String.join(",", dest)).canaux(String.join(",", ok)).statut(statut).erreur(erreurs.isEmpty() ? null : String.join(" ; ", erreurs))
                .nbAnomalies(nb).envoyeLe(horloge.instant()).build());
        if (statut == AlerteEnvoyee.Statut.SANS_CANAL) log.info("Alerte métier consignée sans canal configuré : {}", sujet); else log.info("Alerte métier {} ({}) : {}", statut, ok, sujet);
        journal.tracerPour("systeme", "ALERTE_METIER", "ALERTE", a.getId(), Map.of("type", type.name(), "statut", statut.name(), "sujet", sujet, "destinataires", dest.size()));
        return a;
    }

    private Vues.BilanAlertes bilan(List<AlerteEnvoyee> l) {
        Map<String, String> noms = districts.findAll().stream().collect(Collectors.toMap(District::getCode, District::getNom, (a, b) -> a));
        return new Vues.BilanAlertes((int) l.stream().filter(a -> a.getStatut() == AlerteEnvoyee.Statut.ENVOYEE).count(),
                (int) l.stream().filter(a -> a.getStatut() == AlerteEnvoyee.Statut.SANS_CANAL).count(),
                (int) l.stream().filter(a -> a.getStatut() == AlerteEnvoyee.Statut.ECHEC).count(), l.stream().map(a -> vue(a, noms)).toList());
    }

    private static Vues.AlerteVue vue(AlerteEnvoyee a, Map<String, String> noms) {
        return new Vues.AlerteVue(a.getId(), a.getType().name(), a.getRegionCode(), a.getDistrictCode(), a.getDistrictCode() == null ? null : noms.get(a.getDistrictCode()),
                a.getSujet(), a.getTexte(), a.getDestinataires(), a.getCanaux(), a.getStatut().name(), a.getErreur(), a.getNbAnomalies(), a.getEnvoyeLe());
    }

    private static String ou(Vues.Anomalie a) {
        List<String> p = new ArrayList<>();
        if (a.communeNom() != null) p.add(a.communeNom());
        if (a.preZdCode() != null) p.add("pré-ZD " + a.preZdCode());
        if (a.equipeCode() != null) p.add("équipe " + a.equipeCode());
        if (a.agent() != null) p.add(a.agent());
        return p.isEmpty() ? "—" : String.join(", ", p);
    }

    private static String courriel(Utilisateur u) {
        String e = u.getEmail();
        return e == null || !e.contains("@") ? null : e.trim();
    }

    private static List<String> separer(String s) {
        return s == null ? List.of() : Arrays.stream(s.split("[,;\\s]+")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }
}
