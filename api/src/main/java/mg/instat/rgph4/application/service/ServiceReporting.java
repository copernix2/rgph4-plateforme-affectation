package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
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
            res.add(new Vues.AvancementEquipe(e.getId(), e.getCode(), e.getNom(), e.getRegionCode(),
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
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        return utilisateurs.findByEquipeIdOrderByNom(equipeId).stream().filter(u -> u.getRole() == Role.AGENT).map(u -> {
            List<Ilot> is = ilots.findByAgentId(u.getId());
            Long st = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::structures).sum()).orElse(null);
            Long me = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::menages).sum()).orElse(null);
            return new Vues.AvancementAgent(u.getId(), u.getLogin(), u.nomComplet(), is.size(),
                    (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(), st, me, synchros.get(u.getLogin().toLowerCase()));
        }).toList();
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
                    pz, preZdAvecCarte, preZdAvecDonnees, ilotsParPreZd, eqs, us, synchros, limite));
            for (District d : dr) {
                String supD = us.stream().filter(u -> u.getRole() == Role.SUPERVISEUR_DEPARTEMENTAL && u.isActif() && d.getCode().equals(u.getDistrictCode()))
                        .map(Utilisateur::nomComplet).findFirst().orElse(null);
                res.add(territoire(r, d, supD, Set.of(d.getCode()), cs, districtDeCommune, communesAffectees, pz, preZdAvecCarte, preZdAvecDonnees,
                        ilotsParPreZd, eqs, us, synchros, limite));
            }
        }
        return res;
    }

    private Vues.AvancementTerritoire territoire(Region r, District d, String superviseur, Set<String> codesDistricts, Map<String, Commune> cs,
                                                 Map<String, String> districtDeCommune, Set<String> communesAffectees, List<PreZd> pz,
                                                 Set<String> preZdAvecCarte, Set<String> preZdAvecDonnees, Map<String, List<Ilot>> ilotsParPreZd,
                                                 List<Equipe> eqs, List<Utilisateur> us, Map<String, Instant> synchros, Instant limite) {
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
        return new Vues.AvancementTerritoire(r.getCode(), r.getNom(), d == null ? null : d.getCode(), d == null ? null : d.getNom(), superviseur,
                equipesT.size(), communesT.size(), (int) communesT.stream().filter(communesAffectees::contains).count(),
                pzT.size(), (int) pzT.stream().filter(p -> p.getEquipeId() != null).count(),
                (int) pzT.stream().filter(p -> preZdAvecCarte.contains(p.getCode())).count(),
                (int) pzT.stream().filter(p -> preZdAvecDonnees.contains(p.getCode())).count(),
                (int) pzT.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                sansSynchro, tablettes.size(), taux(termines, is.size()));
    }

    private static double taux(int n, int d) { return d == 0 ? 0 : Math.round(1000.0 * n / d) / 10.0; }
}
