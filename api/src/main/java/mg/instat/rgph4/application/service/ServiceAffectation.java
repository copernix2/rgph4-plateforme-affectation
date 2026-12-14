package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Chaîne d'affectation retenue :
 * 1. le central affecte les communes aux équipes ;
 * 2. le central affecte chaque pré-ZD à UNE équipe déjà affectée à sa commune (jamais à un agent) ;
 * 3. le chef d'équipe confie des lots d'îlots de ses pré-ZD aux agents de son équipe.
 */
@Service
@RequiredArgsConstructor
public class ServiceAffectation {

    private final UtilisateurCourant courant;
    private final AffectationCommuneRepository affectations;
    private final CommuneRepository communes;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final UtilisateurRepository utilisateurs;
    private final PaquetCarteRepository paquets;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final ServicePerimetre perimetre;
    private final ServiceJournal journal;
    private final ServiceDepotCsweb depot;
    private final LocaliteRepository localites;
    private final GenerateurCasEquipe generateur;
    private final CasCswebRepository cas;

    // ---------- 1. Commune -> équipe ----------

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public void affecterCommune(Requetes.AffecterCommune r) {
        if (!communes.existsById(r.communeCode())) throw ErreurMetier.introuvable("Commune inconnue : " + r.communeCode());
        Equipe e = equipeDuTerritoire(r.equipeId());
        communeDuTerritoire(r.communeCode());
        if (!e.isActif()) throw ErreurMetier.invalide("L'équipe " + e.getCode() + " est désactivée");
        if (preZds.findByCommuneCodeOrderByCode(r.communeCode()).isEmpty()) {
            throw ErreurMetier.invalide("La commune " + r.communeCode() + " n'a pas encore de pré-ZD : importez son dossier SIG (ou ses pré-ZD) avant de l'affecter");
        }
        cahierCommunePossible(r.communeCode());
        if (!affectations.existsByCommuneCodeAndEquipeId(r.communeCode(), r.equipeId())) {
            affectations.save(AffectationCommune.builder().communeCode(r.communeCode()).equipeId(r.equipeId())
                    .affectePar(courant.utilisateur().login()).build());
            journal.tracer("COMMUNE_AFFECTEE", "COMMUNE", r.communeCode(), Map.of("equipe", e.getCode()));
        }
        // toute la commune : toutes les pré-ZD encore libres ; une partie : les pré-ZD choisies
        List<String> codes = r.preZdCodes() != null && !r.preZdCodes().isEmpty() ? r.preZdCodes()
                : Boolean.TRUE.equals(r.toutesLesPreZd()) ? preZds.findByCommuneCodeOrderByCode(r.communeCode()).stream()
                        .filter(p -> p.getEquipeId() == null).map(PreZd::getCode).toList() : List.of();
        Map<String, PreZd> chargees = preZds.findAllById(codes).stream().collect(Collectors.toMap(PreZd::getCode, p -> p));
        for (String c : codes) {
            PreZd p = chargees.get(c);
            if (p == null) throw ErreurMetier.introuvable("Pré-ZD introuvable : " + c);
            if (!r.communeCode().equals(p.getCommuneCode())) throw ErreurMetier.invalide("La pré-ZD " + c + " n'est pas dans la commune " + r.communeCode());
        }
        if (!codes.isEmpty()) affecterPreZd(new Requetes.AffecterPreZd(codes, r.equipeId()));
        else depot.demanderManifestes(Set.of(r.equipeId())); // le cahier commune part dans CSWeb même sans pré-ZD choisie
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public void retirerCommune(String communeCode, Long equipeId) {
        AffectationCommune a = affectations.findByCommuneCodeAndEquipeId(communeCode, equipeId)
                .orElseThrow(() -> ErreurMetier.introuvable("Affectation introuvable"));
        communeDuTerritoire(communeCode);
        if (preZds.countByCommuneCodeAndEquipeId(communeCode, equipeId) > 0) {
            throw ErreurMetier.conflit("L'équipe a encore des pré-ZD dans cette commune : retirez-les d'abord");
        }
        affectations.delete(a);
        journal.tracer("COMMUNE_RETIREE", "COMMUNE", communeCode, Map.of("equipeId", equipeId));
    }

    // ---------- 2. Pré-ZD -> équipe ----------

    @Transactional(readOnly = true)
    public List<Vues.PreZdVue> listerPreZd(String commune, Long equipeId, StatutPreZd statut) {
        UtilisateurSession u = courant.utilisateur();
        List<PreZd> liste;
        if (u.role() == Role.AGENT) {
            // l'agent ne voit que les pré-ZD où il a des îlots
            liste = preZds.findAllById(perimetre.preZdDeLAgent(u)).stream().sorted(Comparator.comparing(PreZd::getCode)).toList();
        } else if (equipeId != null) {
            perimetre.equipeVisible(equipeId);
            liste = preZds.findByEquipeIdOrderByCode(equipeId);
        } else if (u.voitToutLePays()) {
            liste = commune != null ? preZds.findByCommuneCodeOrderByCode(commune) : preZds.findAllByOrderByCode();
        } else {
            // territoire (région, district, communes de l'équipe) : pré-ZD affectées ou non
            Set<String> cv = perimetre.communesVisibles().orElse(Set.of());
            Set<Long> visibles = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
            liste = preZds.findAllByOrderByCode().stream()
                    .filter(p -> cv.contains(p.getCommuneCode()) || (p.getEquipeId() != null && visibles.contains(p.getEquipeId()))).toList();
        }
        return liste.stream()
                .filter(p -> commune == null || commune.equals(p.getCommuneCode()))
                .filter(p -> statut == null || statut == p.getStatut())
                .collect(vuesPreZd());
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public List<Vues.PreZdVue> affecterPreZd(Requetes.AffecterPreZd r) {
        Equipe e = r.equipeId() == null ? null : equipeDuTerritoire(r.equipeId());
        Set<Long> touchees = new HashSet<>();
        List<PreZd> modifiees = new ArrayList<>();
        Map<String, PreZd> chargees = preZds.findAllById(r.preZdCodes()).stream().collect(Collectors.toMap(PreZd::getCode, p -> p));
        Set<String> communesDeLEquipe = e == null ? Set.of()
                : affectations.findByEquipeId(e.getId()).stream().map(AffectationCommune::getCommuneCode).collect(Collectors.toSet());
        Set<String> communesVerifiees = new HashSet<>();
        for (String code : r.preZdCodes()) {
            PreZd p = chargees.get(code);
            if (p == null) throw ErreurMetier.introuvable("Pré-ZD introuvable : " + code);
            communeDuTerritoire(p.getCommuneCode());
            if (p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS || p.getStatut() == StatutPreZd.VALIDEE) {
                throw ErreurMetier.conflit("La pré-ZD " + code + " a déjà un découpage soumis ou validé");
            }
            if (e != null && !communesDeLEquipe.contains(p.getCommuneCode())) {
                throw ErreurMetier.invalide("L'équipe " + e.getCode() + " n'est pas affectée à la commune " + p.getCommuneCode()
                        + " : affectez d'abord la commune");
            }
            if (e != null && communesVerifiees.add(p.getCommuneCode())) cahierCommunePossible(p.getCommuneCode());
            if (Objects.equals(p.getEquipeId(), r.equipeId())) continue;
            if (p.getEquipeId() != null) touchees.add(p.getEquipeId());
            p.setEquipeId(r.equipeId());
            p.setStatut(e == null ? StatutPreZd.A_AFFECTER : StatutPreZd.AFFECTEE);
            p.setAffectePar(courant.utilisateur().login());
            p.setAffecteLe(Instant.now());
            modifiees.add(p);
            journal.tracer(e == null ? "PREZD_DESAFFECTEE" : "PREZD_AFFECTEE", "PRE_ZD", code,
                    e == null ? Map.of() : Map.of("equipe", e.getCode()));
        }
        // changement d'équipe : les lots d'îlots de l'ancienne équipe sont annulés, en une requête
        if (!modifiees.isEmpty()) ilots.desaffecterParPreZd(modifiees.stream().map(PreZd::getCode).toList());
        if (e != null) touchees.add(e.getId());
        depot.demanderManifestes(touchees);
        return modifiees.stream().collect(vuesPreZd());
    }

    // ---------- règles communes aux affectations 1 et 2 ----------

    /**
     * Territoire du coordonnateur (14/12/2026) : l'administrateur et le national partout ; le régional et le départemental
     * n'affectent que les communes de leur territoire, à des équipes de leur territoire.
     */
    private void communeDuTerritoire(String communeCode) {
        if (!courant.utilisateur().estNational()) perimetre.communeVisible(communeCode);
    }

    private Equipe equipeDuTerritoire(Long equipeId) {
        return courant.utilisateur().estNational()
                ? equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"))
                : perimetre.equipeGeree(equipeId);
    }

    /** Le cahier commune (et sa liste de fokontany) part vers la tablette du chef avant toute assignation dans la commune. */
    private void cahierCommunePossible(String communeCode) {
        generateur.obstacleCahierCommune(communeCode).ifPresent(m -> {
            throw ErreurMetier.invalide("Affectation impossible dans la commune " + communeCode + " : " + m);
        });
    }

    // ---------- 3. Lot d'îlots -> agent (chef d'équipe) ----------

    @Transactional(readOnly = true)
    public List<Vues.IlotVue> listerIlots(String preZdCode) {
        perimetre.preZdVisible(preZdCode);
        UtilisateurSession u = courant.utilisateur();
        return vuesIlots(ilots.findByPreZdCodeOrderByNumero(preZdCode).stream()
                .filter(i -> u.role() != Role.AGENT || u.id().equals(i.getAgentId())).toList());
    }

    @Transactional(readOnly = true)
    public List<Vues.IlotVue> mesIlots() {
        return vuesIlots(ilots.findByAgentId(courant.utilisateur().id()));
    }

    @Transactional
    public List<Vues.IlotVue> creerIlots(String preZdCode, Requetes.CreerIlots r) {
        PreZd p = perimetre.preZdDuChef(preZdCode);
        List<Ilot> crees = new ArrayList<>();
        for (String n : r.numeros()) {
            if (ilots.findByPreZdCodeAndNumero(p.getCode(), n).isPresent()) throw ErreurMetier.conflit("L'îlot " + n + " existe déjà");
            crees.add(ilots.save(Ilot.builder().preZdCode(p.getCode()).numero(n).build()));
        }
        journal.tracer("ILOTS_CREES", "PRE_ZD", preZdCode, Map.of("numeros", r.numeros()));
        return vuesIlots(crees);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public List<Vues.IlotVue> affecterIlots(Requetes.AffecterIlots r) {
        UtilisateurSession chef = courant.utilisateur();
        if (chef.role() != Role.CHEF_EQUIPE) throw ErreurMetier.interdit("Seul le chef d'équipe confie les lots d'îlots aux agents");
        Utilisateur agent = null;
        if (r.agentId() != null) {
            agent = utilisateurs.findById(r.agentId()).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
            if (agent.getRole() != Role.AGENT || !agent.isActif() || !Objects.equals(agent.getEquipeId(), chef.equipeId())) {
                throw ErreurMetier.invalide("Le destinataire doit être un agent actif de votre équipe");
            }
        }
        List<Ilot> liste = ilots.findAllById(r.ilotIds());
        if (liste.size() != r.ilotIds().size()) throw ErreurMetier.introuvable("Îlot introuvable");
        Set<String> preZdTouchees = new TreeSet<>();
        for (Ilot i : liste) {
            PreZd p = perimetre.preZdDuChef(i.getPreZdCode());
            if (p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS || p.getStatut() == StatutPreZd.VALIDEE) {
                throw ErreurMetier.conflit("La pré-ZD " + p.getCode() + " est close (découpage soumis ou validé)");
            }
            i.setAgentId(agent == null ? null : agent.getId());
            i.setAffectePar(chef.login());
            i.setAffecteLe(agent == null ? null : Instant.now());
            if (agent != null && p.getStatut() == StatutPreZd.AFFECTEE) p.setStatut(StatutPreZd.EN_COURS);
            preZdTouchees.add(p.getCode());
        }
        journal.tracer(agent == null ? "ILOTS_RETIRES" : "ILOTS_AFFECTES", "ILOT", null, Map.of(
                "ilots", liste.stream().map(i -> i.getPreZdCode() + "/" + i.getNumero()).toList(),
                "agent", agent == null ? "-" : agent.getLogin()));
        depot.demanderManifestes(Set.of(chef.equipeId()));
        return vuesIlots(liste);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.IlotVue changerStatutIlot(Long id, StatutIlot statut) {
        Ilot i = ilots.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Îlot introuvable"));
        perimetre.preZdDuChef(i.getPreZdCode());
        i.setStatut(statut);
        journal.tracer("ILOT_STATUT", "ILOT", id, Map.of("statut", statut.name()));
        return vuesIlots(List.of(i)).get(0);
    }

    // ---------- vues ----------

    private java.util.stream.Collector<PreZd, ?, List<Vues.PreZdVue>> vuesPreZd() {
        return Collectors.collectingAndThen(Collectors.toList(), liste -> {
            Map<Long, String> codesEq = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
            Map<String, Commune> cs = communes.findAll().stream().collect(Collectors.toMap(Commune::getCode, c -> c));
            Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d));
            Map<String, String> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, Region::getNom));
            List<String> codes = liste.stream().map(PreZd::getCode).toList();
            Map<String, Long> nbLocalites = localites.compterParPreZd().stream().collect(Collectors.toMap(o -> (String) o[0], o -> (Long) o[1]));
            String[] tableau = codes.toArray(String[]::new);
            Map<String, Object[]> dates = codes.isEmpty() ? Map.of() : preZds.datesDesLimites(tableau).stream().collect(Collectors.toMap(o -> (String) o[0], o -> o));
            Map<String, Object[]> suivis = codes.isEmpty() ? Map.of() : cas.suiviLimites(tableau).stream().collect(Collectors.toMap(o -> (String) o[0], o -> o, (a, b) -> a));
            Set<String> avecLimite = codes.isEmpty() ? Set.of() : new HashSet<>(preZds.codesAvecLimite()); // limite en base → RP_LIM de REF_PREZD
            Map<String, List<Ilot>> parPreZd = ilots.findByPreZdCodeIn(codes).stream().collect(Collectors.groupingBy(Ilot::getPreZdCode));
            List<PaquetCarte> publies = codes.isEmpty() ? List.of() : paquets.findByStatutAndPreZdCodeIn(StatutPaquet.PUBLIE, codes);
            Map<String, PaquetCarte> cartes = new HashMap<>(), limites = new HashMap<>();
            for (PaquetCarte x : publies) {
                if (x.getType() == TypePaquet.RASTER_PREZD) cartes.merge(x.getPreZdCode(), x, (a, b) -> a.getVersion() >= b.getVersion() ? a : b);
                if (x.getType() == TypePaquet.LIMITE_PREZD) limites.merge(x.getPreZdCode(), x, (a, b) -> a.getVersion() >= b.getVersion() ? a : b);
            }
            return liste.stream().map(p -> {
                List<Ilot> is = parPreZd.getOrDefault(p.getCode(), List.of());
                Commune c = cs.get(p.getCommuneCode());
                District d = c == null ? null : ds.get(c.getDistrictCode());
                PaquetCarte carte = cartes.get(p.getCode());
                return new Vues.PreZdVue(p.getCode(), mg.instat.rgph4.domain.service.NommageCsweb.codeCsweb(p.getCode()), p.getCommuneCode(),
                        c == null ? null : c.getNom(), d == null ? null : d.getCode(), d == null ? null : d.getNom(),
                        d == null ? null : d.getRegionCode(), d == null ? null : rs.get(d.getRegionCode()), p.getNumero(),
                        p.getPopulationEstimee(), p.getMenagesEstimes(), p.getEquipeId(),
                        p.getEquipeId() == null ? null : codesEq.get(p.getEquipeId()), p.getStatut(), is.size(),
                        (int) is.stream().filter(i -> i.getAgentId() != null).count(),
                        (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(),
                        (int) is.stream().filter(i -> Boolean.TRUE.equals(i.getAvecGeometrie())).count(),
                        carte == null ? null : carte.getVersion(), Vues.CarteVue.de(carte), Vues.CarteVue.de(limites.get(p.getCode())), avecLimite.contains(p.getCode()), suivi(dates.get(p.getCode()), suivis.get(p.getCode())),
                        nbLocalites.getOrDefault(p.getCode(), 0L).intValue(),
                        new Vues.ClotureVue(p.isCloturee(), p.getClotureLe(), p.getCloturePar(), p.getClotureIlots(), p.getClotureUd(), p.getClotureMenages()));
            }).toList();
        });
    }

    private static Vues.SuiviLimites suivi(Object[] d, Object[] s) {
        return new Vues.SuiviLimites(d == null ? null : instant(d[1]), d == null ? null : instant(d[2]),
                s == null ? null : entier(s[1]), s == null ? null : entier(s[2]), s == null ? null : instant(s[3]), s == null ? null : (String) s[4],
                s == null ? 0 : entier(s[5]), s == null ? 0 : entier(s[6]), s == null ? 0 : entier(s[7]), s == null ? 0 : entier(s[8]), s == null ? null : instant(s[9]));
    }

    private static Integer entier(Object o) { return o == null ? null : ((Number) o).intValue(); }

    private static Instant instant(Object o) {
        if (o == null) return null;
        if (o instanceof Instant i) return i;
        if (o instanceof java.sql.Timestamp t) return t.toInstant();
        if (o instanceof java.time.OffsetDateTime t) return t.toInstant();
        if (o instanceof java.time.LocalDateTime t) return t.atZone(java.time.ZoneId.systemDefault()).toInstant();
        return null;
    }

    private List<Vues.IlotVue> vuesIlots(List<Ilot> liste) {
        Set<Long> ids = liste.stream().map(Ilot::getAgentId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Utilisateur> agents = utilisateurs.findAllById(ids).stream().collect(Collectors.toMap(Utilisateur::getId, u -> u));
        return liste.stream().map(i -> {
            Utilisateur a = i.getAgentId() == null ? null : agents.get(i.getAgentId());
            return new Vues.IlotVue(i.getId(), i.getPreZdCode(), i.getNumero(), i.getAgentId(), a == null ? null : a.getLogin(),
                    a == null ? null : a.nomComplet(), i.getStatut(), i.getStructuresAttendues(), i.getAffecteLe());
        }).toList();
    }
}
