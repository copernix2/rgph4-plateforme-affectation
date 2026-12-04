package mg.instat.rgph4.application.service;

import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.RedacteurRapport;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.Rapport;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.repository.RapportRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Rapport de coordination hebdomadaire (sprint G9) : synthèse, avancement par région et district, équipes en retard,
 * anomalies, signalements, rythme et date de fin projetée. Généré à la demande sur le périmètre du profil (national, ou
 * sa région pour un superviseur régional), archivé dans le stockage (rapports/) et journalisé.
 */
@Slf4j
@Service
public class ServiceRapports {

    static final int MAX_ANOMALIES = 60;

    private final RapportRepository rapports;
    private final RegionRepository regions;
    private final ServiceReporting reporting;
    private final ServiceSignalement signalements;
    private final RedacteurRapport redacteur;
    private final StockageFichiers stockage;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final Clock horloge;
    private final ZoneId fuseau;

    public ServiceRapports(RapportRepository rapports, RegionRepository regions, ServiceReporting reporting, ServiceSignalement signalements,
                           RedacteurRapport redacteur, StockageFichiers stockage, UtilisateurCourant courant, ServiceJournal journal, Clock horloge,
                           @Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau) {
        this.rapports = rapports; this.regions = regions; this.reporting = reporting; this.signalements = signalements; this.redacteur = redacteur;
        this.stockage = stockage; this.courant = courant; this.journal = journal; this.horloge = horloge; this.fuseau = ZoneId.of(fuseau);
    }

    @Transactional(readOnly = true)
    public List<Vues.RapportVue> lister() {
        UtilisateurSession u = courant.utilisateur();
        return rapports.findAllByOrderByGenereLeDesc().stream()
                .filter(r -> u.role() != Role.SUPERVISEUR_REGIONAL || r.getRegionCode() == null || r.getRegionCode().equals(u.regionCode()))
                .map(ServiceRapports::vue).toList();
    }

    /** Génère le rapport de la semaine écoulée (7 jours jusqu'à aujourd'hui) et l'archive. */
    @Transactional
    public Vues.RapportVue genererHebdomadaire() { return genererHebdomadaire(null, null); }

    /** Génère le rapport sur la période demandée (par défaut les 7 derniers jours) et l'archive. */
    @Transactional
    public Vues.RapportVue genererHebdomadaire(LocalDate du, LocalDate au) {
        UtilisateurSession u = courant.utilisateur();
        String region = u.role() == Role.SUPERVISEUR_REGIONAL ? u.regionCode() : null;
        Vues.RapportHebdo contenu = composer(region, du, au);
        byte[] pdf = redacteur.pdf(contenu);
        String nom = "rapport_hebdo_" + (region == null ? "national" : region) + "_" + DateTimeFormatter.ofPattern("yyyyMMdd_HHmm").withZone(fuseau).format(contenu.genereLe()) + ".pdf";
        String chemin;
        try {
            Path dossier = stockage.racine().resolve("rapports");
            Files.createDirectories(dossier);
            Files.write(dossier.resolve(nom), pdf);
            chemin = "rapports/" + nom;
        } catch (IOException e) {
            throw new ErreurMetier(HttpStatus.INTERNAL_SERVER_ERROR, "Rapport impossible à archiver : " + e.getMessage());
        }
        Rapport r = rapports.save(Rapport.builder().type(Rapport.Type.HEBDOMADAIRE).titre(contenu.titre()).regionCode(region)
                .periodeDu(contenu.periodeDu()).periodeAu(contenu.periodeAu()).genereLe(contenu.genereLe()).generePar(u.login())
                .chemin(chemin).tailleOctets(pdf.length).build());
        journal.tracer("RAPPORT_GENERE", "RAPPORT", r.getId(), Map.of("titre", r.getTitre(), "octets", pdf.length));
        return vue(r);
    }

    public Vues.RapportHebdo composer(String regionCode) { return composer(regionCode, null, null); }

    /** Contenu du rapport, avant mise en page (testable sans PDF) ; période libre, 7 derniers jours par défaut. */
    public Vues.RapportHebdo composer(String regionCode, LocalDate du, LocalDate au) {
        Instant maintenant = horloge.instant();
        LocalDate aujourdHui = LocalDate.ofInstant(maintenant, fuseau);
        if (au == null) au = du == null ? aujourdHui : du.plusDays(6);
        if (du == null) du = au.minusDays(6);
        if (au.isBefore(du)) throw ErreurMetier.invalide("La fin de période précède son début");
        if (au.isAfter(aujourdHui)) throw ErreurMetier.invalide("La période ne peut pas dépasser aujourd'hui");
        if (java.time.temporal.ChronoUnit.DAYS.between(du, au) > 366) throw ErreurMetier.invalide("Période limitée à un an");
        String perimetre = regionCode == null ? "Ensemble du pays"
                : "Région " + regions.findById(regionCode).map(r -> r.getNom() + " (" + regionCode + ")").orElse(regionCode);
        List<Vues.AvancementTerritoire> territoires = reporting.avancementTerritoires().stream()
                .filter(t -> regionCode == null || regionCode.equals(t.regionCode())).toList();
        List<Vues.AvancementEquipe> equipes = reporting.avancementEquipes().stream()
                .filter(e -> regionCode == null || regionCode.equals(e.regionCode())).toList();
        Instant seuilSynchro = maintenant.minus(Duration.ofHours(48));
        List<Vues.AvancementEquipe> enRetard = equipes.stream()
                .filter(e -> e.derniereSynchro() == null || e.derniereSynchro().isBefore(seuilSynchro))
                .sorted(Comparator.comparing(Vues.AvancementEquipe::equipeCode)).toList();
        List<Vues.Anomalie> anomalies = reporting.anomalies().stream()
                .filter(a -> regionCode == null || regionCode.equals(a.regionCode())).toList();
        Map<String, Long> parType = anomalies.stream().collect(Collectors.groupingBy(Vues.Anomalie::libelle, TreeMap::new, Collectors.counting()));
        List<Vues.AvancementTerritoire> regionsSeules = territoires.stream().filter(t -> t.districtCode() == null).toList();
        Double rythme = regionsSeules.stream().map(Vues.AvancementTerritoire::rythmeMenagesParJour).filter(Objects::nonNull)
                .reduce(Double::sum).orElse(null);
        LocalDate fin = regionsSeules.stream().map(Vues.AvancementTerritoire::dateFinProjetee).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        Vues.Synthese synthese = reporting.synthese();
        Vues.Calendrier cal = reporting.calendrier();
        Vues.SyntheseSignalements sig = signalements.synthese();
        List<String> points = new ArrayList<>();
        if (!enRetard.isEmpty()) points.add(enRetard.size() + " équipe(s) sans synchronisation depuis 48 h");
        long sansCarte = territoires.stream().filter(t -> t.districtCode() != null).mapToLong(t -> (long) t.preZdAffectees() - t.preZdAvecCarte()).filter(x -> x > 0).sum();
        if (sansCarte > 0) points.add(sansCarte + " pré-ZD affectée(s) sans carte publiée");
        if (sig.plusDe7Jours() > 0) points.add(sig.plusDe7Jours() + " signalement(s) ouvert(s) depuis plus de 7 jours");
        if (!anomalies.isEmpty()) points.add(anomalies.size() + " anomalie(s) détectée(s) par les contrôles automatiques");
        if (cal.dateFinPrevue() != null && fin != null && fin.isAfter(cal.dateFinPrevue()))
            points.add("Au rythme actuel, fin projetée le " + fin + " après la fin prévue (" + cal.dateFinPrevue() + ")");
        if (synthese.decoupagesEnAttente() > 0) points.add(synthese.decoupagesEnAttente() + " découpage(s) en attente de validation");
        String titre = "Rapport de coordination du " + du.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " au " + au.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                + (regionCode == null ? "" : " – " + perimetre);
        return new Vues.RapportHebdo(titre, perimetre, du, au, maintenant, courant.utilisateur().login(), cal, synthese, territoires, enRetard,
                parType, anomalies.stream().limit(MAX_ANOMALIES).toList(), sig, rythme, fin, points);
    }

    @Transactional(readOnly = true)
    public Fichier fichier(Long id) {
        Rapport r = rapports.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Rapport introuvable"));
        UtilisateurSession u = courant.utilisateur();
        if (u.role() == Role.SUPERVISEUR_REGIONAL && r.getRegionCode() != null && !r.getRegionCode().equals(u.regionCode()))
            throw ErreurMetier.interdit("Rapport d'une autre région");
        try {
            return new Fichier(r.getChemin().substring(r.getChemin().lastIndexOf('/') + 1), Files.readAllBytes(stockage.racine().resolve(r.getChemin())));
        } catch (IOException e) {
            throw ErreurMetier.introuvable("Fichier du rapport absent du stockage : " + r.getChemin());
        }
    }

    public record Fichier(String nom, byte[] contenu) {}

    static Vues.RapportVue vue(Rapport r) {
        return new Vues.RapportVue(r.getId(), r.getType().name(), r.getTitre(), r.getRegionCode(), r.getPeriodeDu(), r.getPeriodeAu(), r.getGenereLe(), r.getGenerePar(), r.getTailleOctets());
    }
}
