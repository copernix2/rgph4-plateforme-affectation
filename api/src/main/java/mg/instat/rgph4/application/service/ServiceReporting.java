package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.beans.factory.annotation.Value;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Reporting par équipe. Les statuts viennent de la plateforme ; les volumes collectés (structures, ménages) et la
 * dernière synchronisation viennent de CSWeb quand les sources de reporting sont configurées.
 * Les calculs sont mis en cache (Redis) ; le filtrage par périmètre se fait dans le contrôleur.
 */
@Service
@RequiredArgsConstructor
public class ServiceReporting {

    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final AffectationCommuneRepository affectations;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final DecoupageRepository decoupages;
    private final PaquetCarteRepository paquets;
    private final SourcesReporting sources;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final ServiceCarteCommune carteCommune;
    @Value("${app.test.debut:}") private String testDebut;
    @Value("${app.test.duree-jours:30}") private int testDureeJours;
    @Value("${app.controles.zd-menages-min:60}") private int zdMenagesMin;
    @Value("${app.controles.zd-menages-max:150}") private int zdMenagesMax;
    @Value("${app.controles.jours-sans-donnees:3}") private int joursSansDonnees;

    @Cacheable(cacheNames = "reporting", key = "'equipes'")
    @Transactional(readOnly = true)
    public ArrayList<Vues.AvancementEquipe> avancementEquipes() {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        List<PreZd> toutesPreZd = preZds.findAll();
        Map<String, List<Ilot>> ilotsParPreZd = ilots.findAll().stream().collect(Collectors.groupingBy(Ilot::getPreZdCode));
        ArrayList<Vues.AvancementEquipe> res = new ArrayList<>();
        for (Equipe e : equipes.findAllByOrderByCode()) {
            List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
            List<PreZd> pz = toutesPreZd.stream().filter(p -> e.getId().equals(p.getEquipeId())).toList();
            Set<String> codes = pz.stream().map(PreZd::getCode).collect(Collectors.toSet());
            List<Ilot> is = pz.stream().flatMap(p -> ilotsParPreZd.getOrDefault(p.getCode(), List.of()).stream()).toList();
            int termines = (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count();
            Long structures = null, menages = null;
            if (bo.isPresent()) {
                structures = bo.get().stream().filter(l -> codes.contains(l.preZd())).mapToLong(SourcesReporting.LigneBreakout::structures).sum();
                menages = bo.get().stream().filter(l -> codes.contains(l.preZd())).mapToLong(SourcesReporting.LigneBreakout::menages).sum();
            }
            Instant derniere = membres.stream().map(u -> synchros.get(u.getLogin().toLowerCase())).filter(Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
            res.add(new Vues.AvancementEquipe(e.getId(), e.getCode(), e.getPhase(), e.getNom(), e.getRegionCode(), e.getDistrictCode(),
                    membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::nomComplet).findFirst().orElse(null),
                    (int) membres.stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count(),
                    affectations.findByEquipeId(e.getId()).size(), pz.size(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.EN_COURS).count(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS).count(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                    is.size(), (int) is.stream().filter(i -> i.getAgentId() != null).count(), termines,
                    taux(termines, is.size()), structures, menages, derniere));
        }
        return res;
    }

    @Transactional(readOnly = true)
    public List<Vues.AvancementAgent> avancementAgents(Long equipeId) {
        return avancementAgents().stream().filter(a -> equipeId.equals(a.equipeId())).toList();
    }

    /** Performance de tous les agents (une ligne par agent actif rattaché à une équipe). */
    @Cacheable(cacheNames = "reporting", key = "'agents'")
    @Transactional(readOnly = true)
    public ArrayList<Vues.AvancementAgent> avancementAgents() {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        Map<Long, Equipe> eqs = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        Map<Long, List<Ilot>> ilotsParAgent = ilots.findAll().stream().filter(i -> i.getAgentId() != null).collect(Collectors.groupingBy(Ilot::getAgentId));
        ArrayList<Vues.AvancementAgent> res = new ArrayList<>();
        for (Utilisateur u : utilisateurs.findAll().stream().filter(u -> u.getRole() == Role.AGENT && u.isActif() && u.getEquipeId() != null)
                .sorted(Comparator.comparing(Utilisateur::getNom)).toList()) {
            List<Ilot> is = ilotsParAgent.getOrDefault(u.getId(), List.of());
            Equipe e = eqs.get(u.getEquipeId());
            Long st = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::structures).sum()).orElse(null);
            Long me = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::menages).sum()).orElse(null);
            Instant premiere = is.stream().map(Ilot::getAffecteLe).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
            Integer jours = premiere == null ? null : (int) Math.max(1, ChronoUnit.DAYS.between(premiere, Instant.now()) + 1);
            Double parJour = me == null || jours == null ? null : Math.round(10.0 * me / jours) / 10.0;
            res.add(new Vues.AvancementAgent(u.getId(), u.getLogin(), u.nomComplet(), u.getEquipeId(), e == null ? null : e.getCode(),
                    u.getRegionCode(), u.getDistrictCode(), is.size(), (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(),
                    st, me, jours, parJour, synchros.get(u.getLogin().toLowerCase())));
        }
        return res;
    }

    public Vues.Calendrier calendrier() {
        LocalDate debut = testDebut == null || testDebut.isBlank() ? null : LocalDate.parse(testDebut.trim());
        LocalDate auj = LocalDate.now(ZoneId.systemDefault());
        Integer jourN = debut == null || auj.isBefore(debut) ? null : (int) ChronoUnit.DAYS.between(debut, auj) + 1;
        return new Vues.Calendrier(debut, testDureeJours, jourN, debut == null ? null : debut.plusDays(testDureeJours - 1L),
                zdMenagesMin, zdMenagesMax, joursSansDonnees, sources.avancementIlots().isPresent(), sources.avancementParJour().isPresent());
    }

    @Cacheable(cacheNames = "reporting", key = "'synthese'")
    @Transactional(readOnly = true)
    public Vues.Synthese synthese() {
        List<PreZd> pz = preZds.findAll();
        List<Ilot> is = ilots.findAll();
        int termines = (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count();
        return new Vues.Synthese((int) equipes.count(), (int) communes.count(),
                (int) affectations.findAll().stream().map(AffectationCommune::getCommuneCode).distinct().count(),
                pz.size(), (int) pz.stream().filter(p -> p.getEquipeId() != null).count(),
                (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.SOUMIS).size(), is.size(), termines,
                (int) paquets.findAll().stream().filter(p -> p.getStatut() == StatutPaquet.PUBLIE).count(),
                taux(termines, is.size()), sources.avancementIlots().isPresent());
    }

    /** Avancement par région puis par district (une ligne par région, suivie de ses districts). */
    @Cacheable(cacheNames = "reporting", key = "'territoires'")
    @Transactional(readOnly = true)
    public ArrayList<Vues.AvancementTerritoire> avancementTerritoires() {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Set<String> preZdAvecDonnees = bo.map(l -> l.stream().map(SourcesReporting.LigneBreakout::preZd).collect(Collectors.toSet())).orElse(Set.of());
        Map<String, long[]> volumes = volumesParPreZd(bo);
        Map<String, Long> recents = menagesRecentsParPreZd(3);
        Map<String, Instant> synchros = sources.dernieresSynchros();
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d));
        Map<String, Region> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, r -> r));
        Map<String, Commune> cs = communes.findAll().stream().collect(Collectors.toMap(Commune::getCode, c -> c));
        Map<String, String> districtDeCommune = cs.values().stream().collect(Collectors.toMap(Commune::getCode, Commune::getDistrictCode));
        Set<String> communesAffectees = affectations.findAll().stream().map(AffectationCommune::getCommuneCode).collect(Collectors.toSet());
        Set<String> preZdAvecCarte = paquets.findAll().stream().filter(p -> p.getStatut() == StatutPaquet.PUBLIE && p.getPreZdCode() != null)
                .map(PaquetCarte::getPreZdCode).collect(Collectors.toSet());
        List<PreZd> pz = preZds.findAll();
        Map<String, List<Ilot>> ilotsParPreZd = ilots.findAll().stream().collect(Collectors.groupingBy(Ilot::getPreZdCode));
        List<Utilisateur> us = utilisateurs.findAll();
        List<Equipe> eqs = equipes.findAll();
        Instant limite = Instant.now().minus(ServiceCommune.RETARD);

        ArrayList<Vues.AvancementTerritoire> res = new ArrayList<>();
        for (Region r : rs.values().stream().sorted(Comparator.comparing(Region::getNom)).toList()) {
            List<District> dr = ds.values().stream().filter(d -> r.getCode().equals(d.getRegionCode())).sorted(Comparator.comparing(District::getNom)).toList();
            String sup = us.stream().filter(u -> u.getRole() == Role.SUPERVISEUR_REGIONAL && u.isActif() && r.getCode().equals(u.getRegionCode()))
                    .map(Utilisateur::nomComplet).findFirst().orElse(null);
            res.add(territoire(r, null, sup, dr.stream().map(District::getCode).collect(Collectors.toSet()), cs, districtDeCommune, communesAffectees,
                    pz, preZdAvecCarte, preZdAvecDonnees, ilotsParPreZd, eqs, us, synchros, limite, volumes, recents));
            for (District d : dr) {
                String supD = us.stream().filter(u -> u.getRole() == Role.SUPERVISEUR_DEPARTEMENTAL && u.isActif() && d.getCode().equals(u.getDistrictCode()))
                        .map(Utilisateur::nomComplet).findFirst().orElse(null);
                res.add(territoire(r, d, supD, Set.of(d.getCode()), cs, districtDeCommune, communesAffectees, pz, preZdAvecCarte, preZdAvecDonnees,
                        ilotsParPreZd, eqs, us, synchros, limite, volumes, recents));
            }
        }
        return res;
    }

    private Vues.AvancementTerritoire territoire(Region r, District d, String superviseur, Set<String> codesDistricts, Map<String, Commune> cs,
                                                 Map<String, String> districtDeCommune, Set<String> communesAffectees, List<PreZd> pz,
                                                 Set<String> preZdAvecCarte, Set<String> preZdAvecDonnees, Map<String, List<Ilot>> ilotsParPreZd,
                                                 List<Equipe> eqs, List<Utilisateur> us, Map<String, Instant> synchros, Instant limite,
                                                 Map<String, long[]> volumes, Map<String, Long> recents) {
        Set<String> communesT = cs.values().stream().filter(c -> codesDistricts.contains(c.getDistrictCode())).map(Commune::getCode).collect(Collectors.toSet());
        List<PreZd> pzT = pz.stream().filter(p -> communesT.contains(p.getCommuneCode())).toList();
        Set<Long> equipesT = eqs.stream().filter(e -> d == null ? r.getCode().equals(e.getRegionCode()) : d.getCode().equals(e.getDistrictCode()))
                .map(Equipe::getId).collect(Collectors.toCollection(HashSet::new));
        pzT.stream().map(PreZd::getEquipeId).filter(Objects::nonNull).forEach(equipesT::add);
        List<Utilisateur> tablettes = us.stream().filter(u -> u.isActif() && (u.getRole() == Role.CHEF_EQUIPE || u.getRole() == Role.AGENT)
                && u.getEquipeId() != null && equipesT.contains(u.getEquipeId())).toList();
        Integer sansSynchro = synchros.isEmpty() ? null : (int) tablettes.stream()
                .filter(u -> { Instant s = synchros.get(u.getLogin().toLowerCase()); return s == null || s.isBefore(limite); }).count();
        List<Ilot> is = pzT.stream().flatMap(p -> ilotsParPreZd.getOrDefault(p.getCode(), List.of()).stream()).toList();
        int termines = (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count();
        Integer estimes = pzT.stream().map(PreZd::getMenagesEstimes).filter(Objects::nonNull).reduce(Integer::sum).orElse(null);
        Long listes = volumes == null ? null : pzT.stream().mapToLong(p -> volumes.getOrDefault(p.getCode(), new long[2])[1]).sum();
        Long structures = volumes == null ? null : pzT.stream().mapToLong(p -> volumes.getOrDefault(p.getCode(), new long[2])[0]).sum();
        Double rythme = recents == null ? null : Math.round(10.0 * pzT.stream().mapToLong(p -> recents.getOrDefault(p.getCode(), 0L)).sum() / 3) / 10.0;
        LocalDate fin = rythme == null || rythme <= 0 || estimes == null || listes == null || listes >= estimes ? null
                : LocalDate.now(ZoneId.systemDefault()).plusDays((long) Math.ceil((estimes - listes) / rythme));
        return new Vues.AvancementTerritoire(r.getCode(), r.getNom(), d == null ? null : d.getCode(), d == null ? null : d.getNom(), superviseur,
                equipesT.size(), communesT.size(), (int) communesT.stream().filter(communesAffectees::contains).count(),
                pzT.size(), (int) pzT.stream().filter(p -> p.getEquipeId() != null).count(),
                (int) pzT.stream().filter(p -> preZdAvecCarte.contains(p.getCode())).count(),
                (int) pzT.stream().filter(p -> preZdAvecDonnees.contains(p.getCode())).count(),
                (int) pzT.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                sansSynchro, tablettes.size(), is.size(), termines, estimes, listes, structures, rythme, fin, taux(termines, is.size()));
    }

    /** {structures, ménages} par pré-ZD, ou null si la base de breakout n'est pas branchée. */
    private static Map<String, long[]> volumesParPreZd(Optional<List<SourcesReporting.LigneBreakout>> bo) {
        if (bo.isEmpty()) return null;
        Map<String, long[]> m = new HashMap<>();
        for (SourcesReporting.LigneBreakout l : bo.get()) {
            long[] v = m.computeIfAbsent(l.preZd(), k -> new long[2]); v[0] += l.structures(); v[1] += l.menages();
        }
        return m;
    }

    /** Ménages enregistrés sur les N derniers jours (aujourd'hui compris) par pré-ZD, ou null sans la vue v_avancement_jour. */
    private Map<String, Long> menagesRecentsParPreZd(int jours) {
        Optional<List<SourcesReporting.LigneJour>> pj = sources.avancementParJour();
        if (pj.isEmpty()) return null;
        LocalDate depuis = LocalDate.now(ZoneId.systemDefault()).minusDays(jours - 1L);
        return pj.get().stream().filter(l -> !l.jour().isBefore(depuis))
                .collect(Collectors.groupingBy(SourcesReporting.LigneJour::preZd, Collectors.summingLong(SourcesReporting.LigneJour::menages)));
    }

    /** Contrôles automatiques : une ligne par anomalie, à filtrer par périmètre dans le contrôleur. */
    @Cacheable(cacheNames = "reporting", key = "'anomalies'")
    @Transactional(readOnly = true)
    public ArrayList<Vues.Anomalie> anomalies() {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        Map<String, Commune> cs = communes.findAll().stream().collect(Collectors.toMap(Commune::getCode, c -> c));
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d));
        Map<Long, Equipe> eqs = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        Map<Long, Utilisateur> us = utilisateurs.findAll().stream().collect(Collectors.toMap(Utilisateur::getId, u -> u));
        List<PreZd> pz = preZds.findAll();
        Map<String, PreZd> pzParCode = pz.stream().collect(Collectors.toMap(PreZd::getCode, p -> p));
        Map<String, List<Ilot>> ilotsParPreZd = ilots.findAll().stream().collect(Collectors.groupingBy(Ilot::getPreZdCode));
        Set<String> preZdAvecCarte = paquets.findAll().stream().filter(p -> p.getStatut() == StatutPaquet.PUBLIE && p.getPreZdCode() != null)
                .map(PaquetCarte::getPreZdCode).collect(Collectors.toSet());
        Instant limiteSynchro = Instant.now().minus(ServiceCommune.RETARD);
        Instant limiteDonnees = Instant.now().minus(joursSansDonnees, ChronoUnit.DAYS);
        ArrayList<Vues.Anomalie> res = new ArrayList<>();

        // Par pré-ZD : carte, données, écart de ménages, qualité GPS, doublons
        Map<String, List<SourcesReporting.LigneBreakout>> boParPreZd = bo.map(l -> l.stream().collect(Collectors.groupingBy(SourcesReporting.LigneBreakout::preZd))).orElse(null);
        for (PreZd p : pz) {
            Commune c = cs.get(p.getCommuneCode()); if (c == null) continue;
            District d = ds.get(c.getDistrictCode());
            String region = d == null ? null : d.getRegionCode();
            Equipe e = p.getEquipeId() == null ? null : eqs.get(p.getEquipeId());
            String eq = e == null ? null : e.getCode();
            List<Ilot> is = ilotsParPreZd.getOrDefault(p.getCode(), List.of());
            if (e != null && !preZdAvecCarte.contains(p.getCode()))
                res.add(new Vues.Anomalie("PREZD_SANS_CARTE", "Pré-ZD affectée sans carte publiée", region, c.getDistrictCode(), c.getCode(), c.getNom(),
                        p.getCode(), eq, null, null, "Produire et publier le raster de la pré-ZD"));
            if (boParPreZd == null) continue;
            List<SourcesReporting.LigneBreakout> lignes = boParPreZd.getOrDefault(p.getCode(), List.of());
            long structures = lignes.stream().mapToLong(SourcesReporting.LigneBreakout::structures).sum();
            long menages = lignes.stream().mapToLong(SourcesReporting.LigneBreakout::menages).sum();
            if (e != null && structures == 0 && p.getAffecteLe() != null && p.getAffecteLe().isBefore(limiteDonnees))
                res.add(new Vues.Anomalie("PREZD_SANS_DONNEES", "Pré-ZD affectée sans aucune structure reçue", region, c.getDistrictCode(), c.getCode(), c.getNom(),
                        p.getCode(), eq, null, ChronoUnit.DAYS.between(p.getAffecteLe(), Instant.now()), "jours depuis l'affectation"));
            for (Ilot i : is) {
                if (i.getStatut() != StatutIlot.TERMINE) continue;
                long st = lignes.stream().filter(l -> i.getNumero().equals(l.ilot())).mapToLong(SourcesReporting.LigneBreakout::structures).sum();
                if (st == 0) {
                    Utilisateur a = i.getAgentId() == null ? null : us.get(i.getAgentId());
                    res.add(new Vues.Anomalie("ILOT_TERMINE_SANS_STRUCTURE", "Îlot terminé sans aucune structure reçue", region, c.getDistrictCode(),
                            c.getCode(), c.getNom(), p.getCode(), eq, a == null ? null : a.getLogin(), null, "îlot " + i.getNumero()));
                }
            }
            Integer est = p.getMenagesEstimes();
            if (est != null && est > 0 && menages > 0) {
                boolean finie = p.getStatut() == StatutPreZd.VALIDEE || p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS
                        || (!is.isEmpty() && is.stream().allMatch(i -> i.getStatut() == StatutIlot.TERMINE));
                long pct = Math.round(100.0 * menages / est);
                if (pct > 150) res.add(new Vues.Anomalie("MENAGES_SUPERIEURS", "Ménages listés très au-dessus de l'estimation", region, c.getDistrictCode(),
                        c.getCode(), c.getNom(), p.getCode(), eq, null, pct, menages + " listés pour " + est + " estimés"));
                else if (finie && pct < 50) res.add(new Vues.Anomalie("MENAGES_INFERIEURS", "Pré-ZD terminée avec moins de la moitié des ménages estimés", region,
                        c.getDistrictCode(), c.getCode(), c.getNom(), p.getCode(), eq, null, pct, menages + " listés pour " + est + " estimés"));
            }
            long sansGps = lignes.stream().mapToLong(SourcesReporting.LigneBreakout::sansGps).sum();
            long hors = lignes.stream().mapToLong(SourcesReporting.LigneBreakout::horsPreZd).sum();
            long doublons = lignes.stream().mapToLong(SourcesReporting.LigneBreakout::doublons).sum();
            if (sansGps > 0) res.add(new Vues.Anomalie("STRUCTURES_SANS_GPS", "Structures sans coordonnées GPS", region, c.getDistrictCode(), c.getCode(), c.getNom(),
                    p.getCode(), eq, null, sansGps, "sur " + structures + " structures"));
            if (hors > 0) res.add(new Vues.Anomalie("STRUCTURES_HORS_PREZD", "Structures géolocalisées hors du polygone de la pré-ZD", region, c.getDistrictCode(),
                    c.getCode(), c.getNom(), p.getCode(), eq, null, hors, "sur " + structures + " structures"));
            if (doublons > 0) res.add(new Vues.Anomalie("DOUBLONS", "Structures en double", region, c.getDistrictCode(), c.getCode(), c.getNom(),
                    p.getCode(), eq, null, doublons, "sur " + structures + " structures"));
        }

        // Découpages soumis : taille des ZD hors fourchette
        for (Decoupage dc : decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.SOUMIS)) {
            PreZd p = pzParCode.get(dc.getPreZdCode()); if (p == null) continue;
            Commune c = cs.get(p.getCommuneCode()); if (c == null) continue;
            District d = ds.get(c.getDistrictCode());
            Equipe e = p.getEquipeId() == null ? null : eqs.get(p.getEquipeId());
            for (Zd z : dc.getZds()) {
                if (z.getMenages() == null || (z.getMenages() >= zdMenagesMin && z.getMenages() <= zdMenagesMax)) continue;
                res.add(new Vues.Anomalie("ZD_HORS_FOURCHETTE", "ZD proposée hors de la fourchette de " + zdMenagesMin + " à " + zdMenagesMax + " ménages",
                        d == null ? null : d.getRegionCode(), c.getDistrictCode(), c.getCode(), c.getNom(), p.getCode(), e == null ? null : e.getCode(),
                        null, (long) z.getMenages(), "ZD " + z.getNumero() + " · " + z.getIlots().length + " îlots"));
            }
        }

        // Communes découpées en pré-ZD : carte de la commune (map_ccccc.mbtiles) et affectation à une équipe
        Set<String> avecCarte = carteCommune.communesAvecCarte();
        Set<String> communesAffectees = affectations.findAll().stream().map(AffectationCommune::getCommuneCode).collect(Collectors.toSet());
        Map<String, Long> preZdParCommune = pz.stream().collect(Collectors.groupingBy(PreZd::getCommuneCode, TreeMap::new, Collectors.counting()));
        preZdParCommune.forEach((code, nb) -> {
            Commune c = cs.get(code); if (c == null) return;
            District d = ds.get(c.getDistrictCode());
            String region = d == null ? null : d.getRegionCode();
            if (!avecCarte.contains(code))
                res.add(new Vues.Anomalie("COMMUNE_SANS_CARTE", "Commune sans carte (map_ccccc.mbtiles)", region, c.getDistrictCode(), code, c.getNom(),
                        null, null, null, null, "map/" + mg.instat.rgph4.domain.service.NommageCsweb.nomCarteCommune(code) + " absent de CSWeb"));
            if (!communesAffectees.contains(code))
                res.add(new Vues.Anomalie("COMMUNE_NON_AFFECTEE", "Commune découpée en pré-ZD sans équipe", region, c.getDistrictCode(), code, c.getNom(),
                        null, null, null, nb, "pré-ZD à affecter"));
        });

        // Tablettes sans synchronisation
        if (!synchros.isEmpty()) {
            for (Utilisateur u : us.values()) {
                if (!u.isActif() || u.getEquipeId() == null || (u.getRole() != Role.AGENT && u.getRole() != Role.CHEF_EQUIPE)) continue;
                Instant sy = synchros.get(u.getLogin().toLowerCase());
                if (sy != null && !sy.isBefore(limiteSynchro)) continue;
                Equipe e = eqs.get(u.getEquipeId());
                res.add(new Vues.Anomalie("TABLETTE_SANS_SYNCHRO", sy == null ? "Tablette jamais synchronisée" : "Tablette sans synchronisation depuis plus de 48 h",
                        u.getRegionCode(), u.getDistrictCode(), null, null, null, e == null ? null : e.getCode(), u.getLogin(),
                        sy == null ? null : ChronoUnit.DAYS.between(sy, Instant.now()), sy == null ? null : "jours"));
            }
        }
        return res;
    }

    private static double taux(int n, int d) { return d == 0 ? 0 : Math.round(1000.0 * n / d) / 10.0; }
}
