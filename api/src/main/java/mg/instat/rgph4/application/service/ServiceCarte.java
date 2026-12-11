package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.VuesCarte;
import mg.instat.rgph4.application.dto.VuesCarte.Unite;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.ClasseUnite;
import mg.instat.rgph4.domain.service.SituationCarte;
import mg.instat.rgph4.infrastructure.carte.LecteurMbtiles;
import mg.instat.rgph4.application.dto.LigneConcession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Carte en cascade : régions → districts → communes → pré-ZD → concessions. Les indicateurs sont calculés une fois
 * par pré-ZD (statuts de la plateforme + volumes CSWeb ou démo) puis agrégés par niveau ; les contours sont servis en
 * GeoJSON avec ces indicateurs en propriétés. Le périmètre du profil limite les communes prises en compte.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceCarte {

    private static final Map<Integer, String> TYPES = Map.of(1, "Bâtiment", 2, "Infrastructure hors structure", 3, "Site sans-abri", 4, "Point à supprimer", 5, "Point de repère");
    private static final Map<Integer, String> FORMES = Map.of(1, "Isolé en matériaux précaires", 2, "Isolé en dur", 3, "En bande", 4, "Immeuble", 5, "En construction");
    private static final Map<Integer, String> ETAGES = Map.of(1, "Rez-de-chaussée", 2, "R+1", 3, "R+2", 4, "R+3", 5, "R+4 et plus");
    private static final Map<String, String> USAGES = Map.of("A", "Habitation de ménages", "B", "Infrastructure", "C", "Refuge de sans-abris", "D", "Non occupé", "E", "Autre usage du ménage");

    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final PaquetCarteRepository paquets;
    private final ServicePerimetre perimetre;
    private final FournisseurConcessions concessions;
    private final LecteurMbtiles mbtiles;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    // ---------------------------------------------------------------- niveaux

    @Transactional(readOnly = true)
    public VuesCarte.Niveau regions() {
        Cadre k = cadre();
        Map<String, List<Unite>> parRegion = k.preZd.stream().collect(Collectors.groupingBy(u -> k.regionDe(u.parentCode())));
        List<Unite> unites = regions.findAll().stream().filter(r -> k.regionsVisibles.contains(r.getCode()))
                .map(r -> agreger("region", r.getCode(), r.getNom(), null, parRegion.getOrDefault(r.getCode(), List.of()),
                        k.communes.values().stream().filter(c -> r.getCode().equals(k.regionDe(c.getCode()))).toList()))
                .sorted(Comparator.comparing(Unite::nom)).toList();
        return new VuesCarte.Niveau("region", null, null, "Madagascar", unites, geojson("regions", unites), concessions.breakout(), concessions.demo(), null);
    }

    @Transactional(readOnly = true)
    public VuesCarte.Niveau districts(String regionCode) {
        Region r = regions.findById(regionCode).orElseThrow(() -> ErreurMetier.introuvable("Région introuvable : " + regionCode));
        Cadre k = cadre();
        Map<String, List<Unite>> parDistrict = k.preZd.stream().filter(u -> regionCode.equals(k.regionDe(u.parentCode())))
                .collect(Collectors.groupingBy(u -> k.districtDe(u.parentCode())));
        List<Unite> unites = districts.findByRegionCodeOrderByNom(regionCode).stream().filter(d -> k.districtsVisibles.contains(d.getCode()))
                .map(d -> agreger("district", d.getCode(), d.getNom(), regionCode, parDistrict.getOrDefault(d.getCode(), List.of()),
                        k.communes.values().stream().filter(c -> d.getCode().equals(c.getDistrictCode())).toList())).toList();
        return new VuesCarte.Niveau("district", "region", r.getCode(), r.getNom(), unites, geojson("districts", unites), concessions.breakout(), concessions.demo(), null);
    }

    @Transactional(readOnly = true)
    public VuesCarte.Niveau communes(String districtCode) {
        District d = districts.findById(districtCode).orElseThrow(() -> ErreurMetier.introuvable("District introuvable : " + districtCode));
        Cadre k = cadre();
        Map<String, List<Unite>> parCommune = k.preZd.stream().filter(u -> districtCode.equals(k.districtDe(u.parentCode())))
                .collect(Collectors.groupingBy(Unite::parentCode));
        List<Unite> unites = communes.findByDistrictCodeOrderByNom(districtCode).stream().filter(c -> k.communes.containsKey(c.getCode()))
                .map(c -> agreger("commune", c.getCode(), c.getNom(), districtCode, parCommune.getOrDefault(c.getCode(), List.of()), List.of(c))).toList();
        return new VuesCarte.Niveau("commune", "district", d.getCode(), d.getNom(), unites, geojson("communes", unites), concessions.breakout(), concessions.demo(), null);
    }

    @Transactional(readOnly = true)
    public VuesCarte.Niveau preZd(String communeCode) {
        Commune c = perimetre.communeVisible(communeCode);
        List<Unite> unites = cadre().preZd.stream().filter(u -> communeCode.equals(u.parentCode())).sorted(Comparator.comparing(Unite::code)).toList();
        return new VuesCarte.Niveau("prezd", "commune", c.getCode(), c.getNom(), unites, geojson("pre_zd", unites), concessions.breakout(), concessions.demo(), fokontanyGeojson(communeCode));
    }

    // ---------------------------------------------------------------- pré-ZD : tableau de bord, concessions, tuiles

    @Transactional(readOnly = true)
    public VuesCarte.TableauPreZd tableauPreZd(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        Commune c = perimetre.communeVisible(p.getCommuneCode());
        District d = districts.findById(c.getDistrictCode()).orElse(null);
        Region r = d == null ? null : regions.findById(d.getRegionCode()).orElse(null);
        Equipe e = p.getEquipeId() == null ? null : equipes.findById(p.getEquipeId()).orElse(null);
        List<Ilot> is = ilots.findByPreZdCodeOrderByNumero(code);
        List<LigneConcession> cs = concessions.concessions(code).orElse(List.of());
        Map<String, String> noms = nomsAgents(cs);
        Unite u = unitePreZd(p, is, volume(cs), derniere(cs), e);

        // répartition par classe d'affichage (forme du bâtiment ou type d'unité), mêmes clés que les points de la carte
        List<VuesCarte.Repartition> parType = cs.stream().collect(Collectors.groupingBy(x -> ClasseUnite.de(x.type(), x.forme()),
                        () -> new TreeMap<>(Comparator.comparingInt(ClasseUnite::rang)), Collectors.counting()))
                .entrySet().stream().map(x -> new VuesCarte.Repartition(x.getKey(), ClasseUnite.libelle(x.getKey()), x.getValue())).toList();
        List<VuesCarte.Repartition> parAgent = cs.stream().filter(x -> x.agentLogin() != null).collect(Collectors.groupingBy(LigneConcession::agentLogin, TreeMap::new, Collectors.counting()))
                .entrySet().stream().map(x -> new VuesCarte.Repartition(x.getKey(), noms.getOrDefault(x.getKey(), x.getKey()), x.getValue())).toList();
        List<VuesCarte.Repartition> parIlot = cs.stream().collect(Collectors.groupingBy(x -> x.ilot() == null ? "?" : x.ilot(), TreeMap::new, Collectors.counting()))
                .entrySet().stream().map(x -> new VuesCarte.Repartition(x.getKey(), "Îlot " + x.getKey(), x.getValue())).toList();
        Map<LocalDate, long[]> jours = new TreeMap<>();
        for (LigneConcession x : cs) {
            if (x.dateReleve() == null) continue;
            long[] v = jours.computeIfAbsent(LocalDate.ofInstant(x.dateReleve(), ZoneId.systemDefault()), k -> new long[2]);
            if (x.type() != 4) v[0]++;
            v[1] += x.nbMenages() == null ? 0 : x.nbMenages();
        }
        List<VuesCarte.VolumeJour> parJour = jours.entrySet().stream().map(x -> new VuesCarte.VolumeJour(x.getKey(), x.getValue()[0], x.getValue()[1])).toList();
        boolean carte = !paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, p.getCommuneCode(), code, StatutPaquet.PUBLIE).isEmpty();

        return new VuesCarte.TableauPreZd(u, c.getNom(), d == null ? null : d.getNom(), r == null ? null : r.getNom(),
                e == null ? null : e.getCode(), e == null ? null : e.getNom(), p.getStatut().name(), p.getMenagesEstimes(), p.getPopulationEstimee(),
                cs.size(), cs.stream().filter(x -> x.type() == 1).count(), cs.stream().filter(x -> x.type() == 2).count(),
                cs.stream().filter(x -> x.type() == 3).count(), cs.stream().filter(x -> x.type() == 4).count(),
                cs.stream().mapToLong(x -> x.nbMenages() == null ? 0 : x.nbMenages()).sum(), cs.stream().mapToLong(x -> x.nbPersonnes() == null ? 0 : x.nbPersonnes()).sum(),
                parType, parAgent, parIlot, parJour, ilotsGeojson(code, is, cs), limiteGeojson(code), carte, concessions.breakout(), concessions.demo(), concessions.source(code));
    }

    /** Concessions de la pré-ZD en GeoJSON (points). */
    @Transactional(readOnly = true)
    public String concessionsGeojson(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        perimetre.communeVisible(p.getCommuneCode());
        List<LigneConcession> cs = concessions.concessions(code).orElse(List.of());
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        for (LigneConcession x : cs) {
            ObjectNode f = features.addObject().put("type", "Feature");
            f.putObject("geometry").put("type", "Point").putArray("coordinates").add(x.longitude()).add(x.latitude());
            ObjectNode pr = f.putObject("properties");
            String classe = ClasseUnite.de(x.type(), x.forme());
            pr.put("cle", x.cle()).put("type", x.type()).put("typeLibelle", TYPES.getOrDefault(x.type(), "Autre")).put("ilot", x.ilot())
                    .put("classe", classe).put("classeLibelle", ClasseUnite.libelle(classe));
            if (x.numero() != null) pr.put("numero", x.numero());
            if (x.nbMenages() != null) pr.put("nbMenages", x.nbMenages());
            pr.put("agentLogin", x.agentLogin());
            if (x.dateReleve() != null) pr.put("dateReleve", x.dateReleve().toString());
        }
        return fc.toString();
    }

    /**
     * Bâtiments initiaux de la pré-ZD (bâtis détectés au bureau par le labo SIG, table batiments) en GeoJSON : un point au
     * centroïde, propriétés code, ilot, numero, menagesAv, populationAv. Affichés sous les unités relevées (demande d'Oumar, 10/12/2026).
     */
    @Transactional(readOnly = true)
    public String batisInitiauxGeojson(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        perimetre.communeVisible(p.getCommuneCode());
        return jdbc.queryForObject("""
                SELECT json_build_object('type','FeatureCollection','features', COALESCE(json_agg(json_build_object(
                  'type','Feature','geometry', ST_AsGeoJSON(point, 7)::json,
                  'properties', json_build_object('code', code, 'ilot', ilot_numero, 'numero', numero,
                                                  'menagesAv', menages_av, 'populationAv', population_av))
                  ORDER BY ilot_numero, numero), '[]'::json))::text
                FROM batiments WHERE pre_zd_code = ? AND point IS NOT NULL""", String.class, code);
    }

    @Transactional(readOnly = true)
    public VuesCarte.Concession concession(String preZdCode, String cle) {
        PreZd p = preZds.findById(preZdCode).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + preZdCode));
        perimetre.communeVisible(p.getCommuneCode());
        LigneConcession x = concessions.concessions(preZdCode).orElse(List.of()).stream().filter(c -> cle.equals(c.cle())).findFirst()
                .orElseThrow(() -> ErreurMetier.introuvable("Concession introuvable : " + cle));
        Map<String, String> noms = nomsAgents(List.of(x));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("Clé CSPro", x.cle());
        if (x.precisionGps() != null) details.put("Précision GPS", x.precisionGps());
        if (x.forme() != null) details.put("Forme du bâtiment", FORMES.getOrDefault(x.forme(), String.valueOf(x.forme())));
        if (x.etages() != null) details.put("Étages", ETAGES.getOrDefault(x.etages(), String.valueOf(x.etages())));
        if (x.occupation() != null) details.put("Occupation", x.occupation() == 1 ? "Occupé" : "Non occupé");
        if (x.usageLocal() != null) details.put("Usage du local", USAGES.getOrDefault(x.usageLocal(), x.usageLocal()));
        if (x.nbLocaux() != null) details.put("Locaux", x.nbLocaux());
        if (x.nbMenages() != null) details.put("Ménages", x.nbMenages());
        if (x.nbPersonnes() != null) details.put("Personnes", x.nbPersonnes());
        if (x.chefLogin() != null) details.put("Chef d'équipe", x.chefLogin());
        return new VuesCarte.Concession(x.cle(), x.preZd(), x.ilot(), x.numero(), x.type(), TYPES.getOrDefault(x.type(), "Autre"), x.latitude(), x.longitude(),
                x.precisionGps(), x.forme() == null ? null : FORMES.get(x.forme()), x.etages() == null ? null : ETAGES.get(x.etages()),
                x.occupation() == null ? null : x.occupation() == 1 ? "Occupé" : "Non occupé", x.usageLocal() == null ? null : USAGES.getOrDefault(x.usageLocal(), x.usageLocal()),
                x.nbLocaux(), x.nbMenages(), x.nbPersonnes(), x.agentLogin(), noms.get(x.agentLogin()), x.chefLogin(), x.dateReleve(), details);
    }

    /** Tuile du MBTiles publié de la pré-ZD (fond de carte), ou vide. */
    @Transactional(readOnly = true)
    public Optional<byte[]> tuile(String code, int z, int x, int y) {
        return rasterPublie(code).flatMap(pc -> mbtiles.tuile(Paths.get(pc.getCheminStockage()), z, x, y));
    }

    @Transactional(readOnly = true)
    public Optional<LecteurMbtiles.Metadonnees> metadonneesRaster(String code) {
        return rasterPublie(code).flatMap(pc -> mbtiles.metadonnees(Paths.get(pc.getCheminStockage())));
    }

    private Optional<PaquetCarte> rasterPublie(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        perimetre.communeVisible(p.getCommuneCode());
        return paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, p.getCommuneCode(), code, StatutPaquet.PUBLIE)
                .stream().max(Comparator.comparing(PaquetCarte::getVersion));
    }

    // ---------------------------------------------------------------- calcul par pré-ZD

    /**
     * Cadre d'une requête : communes visibles du profil (toutes pour le national), leurs district et région, et une Unite par
     * pré-ZD chargée. Les unités sans pré-ZD restent listées (situation SANS_DECOUPAGE) : la liste nationale des communes
     * s'affiche en entier, le découpage arrivant commune par commune.
     */
    private final class Cadre {
        final Map<String, Commune> communes;
        final Map<String, String> districtRegion;
        final Set<String> districtsVisibles, regionsVisibles;
        final List<Unite> preZd;

        Cadre() {
            Optional<Set<String>> visibles = perimetre.communesVisibles();
            communes = ServiceCarte.this.communes.findAll().stream().filter(c -> visibles.isEmpty() || visibles.get().contains(c.getCode()))
                    .collect(Collectors.toMap(Commune::getCode, Function.identity(), (a, b) -> a, LinkedHashMap::new));
            districtRegion = districts.findAll().stream().collect(Collectors.toMap(District::getCode, District::getRegionCode, (a, b) -> a));
            districtsVisibles = communes.values().stream().map(Commune::getDistrictCode).collect(Collectors.toSet());
            regionsVisibles = districtsVisibles.stream().map(d -> districtRegion.getOrDefault(d, "?")).collect(Collectors.toSet());
            List<PreZd> liste = visibles.isEmpty() ? preZds.findAllByOrderByCode() : preZds.findByCommuneCodeInOrderByCode(communes.keySet());
            Map<String, long[]> is = new HashMap<>();
            for (Object[] r : ilots.compterStatutsParPreZd()) is.put((String) r[0], new long[]{((Number) r[1]).longValue(), ((Number) r[3]).longValue()});
            Map<String, long[]> vol = concessions.volumes(liste.stream().map(PreZd::getCode).toList()).orElse(Map.of());
            Map<Long, Equipe> eq = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Function.identity()));
            preZd = liste.stream().map(p -> { long[] n = is.getOrDefault(p.getCode(), new long[2]);
                    return unitePreZd(p, n[0], n[1], vol.get(p.getCode()), null, p.getEquipeId() == null ? null : eq.get(p.getEquipeId())); }).toList();
        }

        String districtDe(String commune) { Commune c = communes.get(commune); return c == null ? "?" : c.getDistrictCode(); }
        String regionDe(String commune) { return districtRegion.getOrDefault(districtDe(commune), "?"); }
    }

    private Cadre cadre() { return new Cadre(); }

    private Unite unitePreZd(PreZd p, List<Ilot> is, long[] vol, Instant derniere, Equipe e) {
        return unitePreZd(p, is.size(), is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(), vol, derniere, e);
    }

    /** nbIlots et termines viennent d'un agrégat SQL : les îlots ne sont pas chargés pour les niveaux supérieurs. */
    private Unite unitePreZd(PreZd p, long nbIlots, long termines, long[] vol, Instant derniere, Equipe e) {
        boolean affectee = p.getEquipeId() != null && p.getStatut() != StatutPreZd.A_AFFECTER;
        boolean terminee = p.getStatut() == StatutPreZd.VALIDEE || (nbIlots > 0 && termines == nbIlots);
        long structures = vol == null ? 0 : vol[0], menages = vol == null ? 0 : vol[1];
        boolean enCours = affectee && !terminee && (termines > 0 || structures > 0 || p.getStatut() == StatutPreZd.EN_COURS || p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS);
        String situation = !affectee ? SituationCarte.NON_AFFECTEE : terminee ? SituationCarte.TERMINEE : enCours ? SituationCarte.EN_COURS : SituationCarte.AFFECTEE;
        return new Unite("prezd", p.getCode(), "Pré-ZD " + p.getNumero(), p.getCommuneCode(), situation, 1, affectee ? 1 : 0, enCours ? 1 : 0,
                terminee ? 1 : 0, nbIlots, termines, structures, menages, SituationCarte.taux(nbIlots, termines, 1, terminee ? 1 : 0),
                derniere, true, e == null ? List.of() : List.of(e.getCode()), 0, SituationCarte.tauxDonnees(1, enCours ? 1 : 0, terminee ? 1 : 0));
    }

    /** Agrège les pré-ZD de l'unité ; les communes qu'elle couvre donnent le nombre de ZD prévues (liste nationale). */
    private Unite agreger(String niveau, String code, String nom, String parent, List<Unite> pz, List<Commune> coms) {
        long nb = pz.size(), aff = pz.stream().mapToLong(Unite::preZdAffectees).sum(), enCours = pz.stream().mapToLong(Unite::preZdEnCours).sum(),
                term = pz.stream().mapToLong(Unite::preZdTerminees).sum(), nbI = pz.stream().mapToLong(Unite::nbIlots).sum(),
                iT = pz.stream().mapToLong(Unite::ilotsTermines).sum(), st = pz.stream().mapToLong(Unite::structures).sum(), me = pz.stream().mapToLong(Unite::menages).sum();
        Instant derniere = pz.stream().map(Unite::derniereDonnee).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        List<String> eqs = pz.stream().flatMap(u -> u.equipes().stream()).distinct().sorted().toList();
        long zd = coms.stream().mapToLong(c -> c.getNbZdPrevues() == null ? 0 : c.getNbZdPrevues()).sum();
        return new Unite(niveau, code, nom, parent, SituationCarte.de(nb, aff, term, iT, st), nb, aff, enCours, term, nbI, iT, st, me,
                SituationCarte.taux(nbI, iT, nb, term), derniere, true, eqs, zd, SituationCarte.tauxDonnees(nb, enCours, term));
    }

    private static long[] volume(List<LigneConcession> cs) {
        return new long[]{cs.stream().filter(x -> x.type() != 4).count(), cs.stream().mapToLong(x -> x.nbMenages() == null ? 0 : x.nbMenages()).sum()};
    }

    private static Instant derniere(List<LigneConcession> cs) {
        return cs.stream().map(LigneConcession::dateReleve).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
    }

    private Map<String, String> nomsAgents(List<LigneConcession> cs) {
        Map<String, String> m = new HashMap<>();
        cs.stream().map(LigneConcession::agentLogin).filter(Objects::nonNull).distinct()
                .forEach(l -> utilisateurs.findByLoginIgnoreCase(l).ifPresent(u -> m.put(l, u.nomComplet())));
        return m;
    }

    // ---------------------------------------------------------------- GeoJSON

    /**
     * Contours des unités en FeatureCollection, chaque entité portant l'Unite en propriétés. Une unité sans contour mais avec un
     * point (liste nationale des communes) est servie en Point ; une unité sans l'un ni l'autre est omise.
     */
    private String geojson(String table, List<Unite> unites) {
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        if (unites.isEmpty()) return fc.toString();
        Map<String, Unite> parCode = unites.stream().collect(Collectors.toMap(Unite::code, Function.identity()));
        String marques = String.join(",", Collections.nCopies(unites.size(), "?"));
        boolean avecPoint = !"pre_zd".equals(table);
        String g = avecPoint
                ? "COALESCE(ST_AsGeoJSON(ST_SimplifyPreserveTopology(geom, " + tolerance(table) + "), 6), ST_AsGeoJSON(point, 6))"
                : "ST_AsGeoJSON(ST_SimplifyPreserveTopology(geom, " + tolerance(table) + "), 6)";
        String ou = avecPoint ? "(geom IS NOT NULL OR point IS NOT NULL)" : "geom IS NOT NULL";
        jdbc.query("SELECT code, " + g + " AS g FROM " + table + " WHERE " + ou + " AND code IN (" + marques + ")", rs -> {
            Unite u = parCode.get(rs.getString("code"));
            if (u == null) return;
            try {
                ObjectNode f = features.addObject().put("type", "Feature");
                f.set("geometry", json.readTree(rs.getString("g")));
                f.set("properties", json.valueToTree(u));
            } catch (Exception ex) { log.warn("Géométrie illisible pour {} : {}", u.code(), ex.getMessage()); }
        }, parCode.keySet().toArray());
        return fc.toString();
    }

    private static String tolerance(String table) {
        return switch (table) { case "regions" -> "0.002"; case "districts" -> "0.001"; case "communes" -> "0.0003"; default -> "0"; };
    }

    private String ilotsGeojson(String preZd, List<Ilot> is, List<LigneConcession> cs) {
        Map<String, Long> parIlot = cs.stream().filter(x -> x.ilot() != null).collect(Collectors.groupingBy(LigneConcession::ilot, Collectors.counting()));
        Map<Long, String> agents = new HashMap<>();
        is.stream().map(Ilot::getAgentId).filter(Objects::nonNull).distinct().forEach(id -> utilisateurs.findById(id).ifPresent(u -> agents.put(id, u.getLogin())));
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        jdbc.query("SELECT numero, ST_AsGeoJSON(geom, 6) AS g FROM ilots WHERE pre_zd_code = ? AND geom IS NOT NULL ORDER BY numero", rs -> {
            String numero = rs.getString("numero");
            Ilot i = is.stream().filter(x -> x.getNumero().equals(numero)).findFirst().orElse(null);
            try {
                ObjectNode f = features.addObject().put("type", "Feature");
                f.set("geometry", json.readTree(rs.getString("g")));
                ObjectNode pr = f.putObject("properties").put("numero", numero).put("concessions", parIlot.getOrDefault(numero, 0L));
                if (i != null) { pr.put("statut", i.getStatut().name()).put("agentLogin", i.getAgentId() == null ? null : agents.get(i.getAgentId())); }
            } catch (Exception ex) { log.warn("Géométrie d'îlot illisible {} : {}", numero, ex.getMessage()); }
        }, preZd);
        return fc.toString();
    }

    /** Fokontany de la commune (dossier SIG), en surimpression de la carte des pré-ZD ; null s'il n'y en a pas. */
    private String fokontanyGeojson(String commune) {
        String g = jdbc.queryForObject("""
                SELECT json_build_object('type','FeatureCollection','features', json_agg(json_build_object(
                  'type','Feature','geometry', ST_AsGeoJSON(ST_SimplifyPreserveTopology(geom, 0.00002), 6)::json,
                  'properties', json_build_object('code', code, 'nom', nom, 'numero', numero))))::text
                FROM fokontany WHERE commune_code = ? AND geom IS NOT NULL""", String.class, commune);
        return g == null || g.contains("\"features\" : null") || g.contains("\"features\":null") ? null : g;
    }

    private String limiteGeojson(String preZd) {
        String g = jdbc.query("SELECT ST_AsGeoJSON(geom, 6) FROM pre_zd WHERE code = ? AND geom IS NOT NULL", rs -> rs.next() ? rs.getString(1) : null, preZd);
        return g == null ? null : "{\"type\":\"Feature\",\"properties\":{\"code\":\"" + preZd + "\"},\"geometry\":" + g + "}";
    }
}
