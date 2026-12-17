package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Référentiel géographique : régions, districts, communes, pré-ZD, îlots, importés depuis le labo SIG (CSV et GeoJSON).
 * Formats CSV (séparateur ; ou ,, ligne d'en-tête obligatoire) :
 *  - communes : region_code;region_nom;district_code;district_nom;commune_code;commune_nom;milieu[;longitude;latitude;nb_fokontany;nb_zd;population_projetee]
 *  - pre_zd   : pre_zd_code;population_estimee;menages_estimes     (pre_zd_code = COMMUNE_PPP)
 *  - ilots    : pre_zd_code;ilot_numero;structures_attendues
 */
@Service
@RequiredArgsConstructor
public class ServiceReferentiel {

    public static final Pattern CODE_PREZD = Pattern.compile("^([0-9A-Za-z]{2,8})_([0-9]{3})$");

    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final AffectationCommuneRepository affectations;
    private final EquipeRepository equipes;
    private final PaquetCarteRepository paquets;
    private final ServiceCarteCommune carteCommune;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public List<Region> regions() { return regions.findAll(org.springframework.data.domain.Sort.by("nom")); }

    public List<District> districts(String region) {
        return region == null ? districts.findAll(org.springframework.data.domain.Sort.by("nom")) : districts.findByRegionCodeOrderByNom(region);
    }

    @Transactional(readOnly = true)
    public List<Vues.CommuneVue> communes(String region, String district) {
        List<Commune> liste = district != null ? communes.findByDistrictCodeOrderByNom(district)
                : region != null ? communes.findByRegion(region) : communes.findAll(org.springframework.data.domain.Sort.by("nom"));
        Optional<Set<String>> visibles = perimetre.communesVisibles();
        if (visibles.isPresent()) liste = liste.stream().filter(c -> visibles.get().contains(c.getCode())).toList();
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d));
        Map<Long, String> codesEq = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
        Set<String> codes = liste.stream().map(Commune::getCode).collect(Collectors.toSet());
        boolean toutLePays = district == null && region == null && visibles.isEmpty();
        Map<String, List<String>> eqParCommune = (toutLePays ? affectations.findAll() : codes.isEmpty() ? List.<AffectationCommune>of() : affectations.findByCommuneCodeIn(codes))
                .stream().collect(Collectors.groupingBy(AffectationCommune::getCommuneCode, Collectors.mapping(a -> codesEq.get(a.getEquipeId()), Collectors.toList())));
        Map<String, String> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, Region::getNom));
        List<PreZd> toutes = toutLePays ? preZds.findAll() : codes.isEmpty() ? List.of() : preZds.findByCommuneCodeInOrderByCode(codes);
        Map<String, Long> nbPreZd = toutes.stream().collect(Collectors.groupingBy(PreZd::getCommuneCode, Collectors.counting()));
        Map<String, Long> affectees = toutes.stream().filter(p -> p.getEquipeId() != null).collect(Collectors.groupingBy(PreZd::getCommuneCode, Collectors.counting()));
        Map<String, Long> completes = preZdIntrantsComplets(toutes);
        Set<String> avecCarte = carteCommune.communesAvecCarte();
        return liste.stream().map(c -> {
            District d = ds.get(c.getDistrictCode());
            return new Vues.CommuneVue(c.getCode(), c.getNom(), c.getDistrictCode(), d == null ? null : d.getNom(),
                    d == null ? null : d.getRegionCode(), d == null ? null : rs.get(d.getRegionCode()), c.getMilieu(), c.getPopulationProjetee(),
                    eqParCommune.getOrDefault(c.getCode(), List.of()).stream().sorted().toList(), nbPreZd.getOrDefault(c.getCode(), 0L),
                    affectees.getOrDefault(c.getCode(), 0L), completes.getOrDefault(c.getCode(), 0L), avecCarte.contains(c.getCode()));
        }).toList();
    }

    /**
     * Nombre de pré-ZD par commune dont la carte est publiée et qui ont, en base, leur limite et celles de tous leurs îlots
     * (depuis le 14/12/2026 les limites partent dans les cas REF_PREZD et ILOT, plus en fichiers GeoJSON).
     */
    private Map<String, Long> preZdIntrantsComplets(List<PreZd> toutes) {
        Set<String> cartes = new HashSet<>(), limites = new HashSet<>(preZds.codesAvecLimite());
        for (PaquetCarte x : paquets.findByStatut(StatutPaquet.PUBLIE)) {
            if (x.getPreZdCode() == null) continue;
            if (x.getType() == TypePaquet.RASTER_PREZD) cartes.add(x.getPreZdCode());
        }
        Map<String, long[]> parPreZd = new HashMap<>();
        for (Object[] r : ilots.compterParPreZd()) {
            parPreZd.put((String) r[0], new long[]{((Number) r[1]).longValue(), r[2] == null ? 0 : ((Number) r[2]).longValue()});
        }
        return toutes.stream().filter(p -> {
            long[] n = parPreZd.getOrDefault(p.getCode(), new long[2]);
            return mg.instat.rgph4.domain.service.IntrantsPreZd.complets(cartes.contains(p.getCode()), limites.contains(p.getCode()), (int) n[0], (int) n[1]);
        }).collect(Collectors.groupingBy(PreZd::getCommuneCode, Collectors.counting()));
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Map<String, Integer> importerCommunes(InputStream csv) throws IOException {
        int nr = 0, nd = 0, nc = 0;
        int np = 0, ligne = 1;
        for (String[] l : lireCsv(csv, 6)) {
            ligne++;
            if (!regions.existsById(l[0])) nr++;
            regions.save(Region.builder().code(l[0]).nom(l[1]).build());
            if (!districts.existsById(l[2])) nd++;
            districts.save(District.builder().code(l[2]).nom(l[3]).regionCode(l[0]).build());
            Commune c = communes.findById(l[4]).orElse(null);
            if (c == null) { c = Commune.builder().code(l[4]).build(); nc++; }
            c.setNom(l[5]);
            c.setDistrictCode(l[2]);
            c.setMilieu(l.length > 6 ? vide(l[6]) : null);
            if (l.length > 9) c.setNbFokontany(entier(l[9]));
            if (l.length > 10) c.setNbZdPrevues(entier(l[10]));
            if (l.length > 11) c.setPopulationProjetee(entier(l[11]));
            communes.saveAndFlush(c);
            Double lon = l.length > 7 ? reel(l[7]) : null, lat = l.length > 8 ? reel(l[8]) : null;
            if (lon != null && lat != null) {
                if (lon < 42 || lon > 51 || lat < -26 || lat > -11)
                    throw ErreurMetier.invalide("Ligne " + ligne + " : coordonnées hors de Madagascar (" + l[7] + " ; " + l[8] + ")");
                jdbc.update("UPDATE communes SET point = ST_SetSRID(ST_MakePoint(?, ?), 4326) WHERE code = ? AND geom IS NULL", lon, lat, l[4]);
                np++;
            }
        }
        mg.instat.rgph4.infrastructure.seed.Amorcage.recalculerPoints(jdbc);
        Map<String, Integer> res = Map.of("regions", nr, "districts", nd, "communes", nc, "points", np);
        journal.tracer("IMPORT_COMMUNES", "REFERENTIEL", null, new HashMap<>(res));
        return res;
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Map<String, Integer> importerPreZd(InputStream csv) throws IOException {
        List<String[]> lignes = lireCsv(csv, 1);
        Set<String> communesConnues = new HashSet<>(), communesVues = new HashSet<>();
        List<Object[]> lots = new ArrayList<>();
        int ligne = 1;
        for (String[] l : lignes) {
            ligne++;
            var m = CODE_PREZD.matcher(l[0]);
            if (!m.matches()) throw ErreurMetier.invalide("Ligne " + ligne + " : code pré-ZD invalide « " + l[0] + " » (attendu COMMUNE_PPP)");
            String commune = m.group(1);
            if (communesVues.add(commune) && communes.existsById(commune)) communesConnues.add(commune);
            if (!communesConnues.contains(commune)) throw ErreurMetier.invalide("Ligne " + ligne + " : commune inconnue " + commune);
            lots.add(new Object[]{l[0], commune, m.group(2), l.length > 1 ? entier(l[1]) : null, l.length > 2 ? entier(l[2]) : null});
        }
        Set<String> existantes = new HashSet<>(jdbc.queryForList("SELECT code FROM pre_zd WHERE code = ANY(?)", String.class,
                (Object) lots.stream().map(o -> (String) o[0]).toArray(String[]::new)));
        int crees = 0, majs = 0;
        Set<String> vues = new HashSet<>();
        for (Object[] o : lots) { if (!vues.add((String) o[0])) continue; if (existantes.contains((String) o[0])) majs++; else crees++; }
        // Insertion par lots : une pré-ZD déjà connue garde son équipe et son statut, seules les estimations changent.
        jdbc.batchUpdate("INSERT INTO pre_zd (code, commune_code, numero, population_estimee, menages_estimes) VALUES (?, ?, ?, ?, ?) "
                + "ON CONFLICT (code) DO UPDATE SET population_estimee = EXCLUDED.population_estimee, menages_estimes = EXCLUDED.menages_estimes", lots);
        Map<String, Integer> res = Map.of("creees", crees, "misesAJour", majs);
        journal.tracer("IMPORT_PREZD", "REFERENTIEL", null, new HashMap<>(res));
        return res;
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Map<String, Integer> importerIlots(InputStream csv) throws IOException {
        List<String[]> lignes = lireCsv(csv, 2);
        Set<String> preZdConnues = new HashSet<>(), preZdVues = new HashSet<>();
        List<Object[]> lots = new ArrayList<>();
        int ligne = 1;
        for (String[] l : lignes) {
            ligne++;
            if (preZdVues.add(l[0]) && preZds.existsById(l[0])) preZdConnues.add(l[0]);
            if (!preZdConnues.contains(l[0])) throw ErreurMetier.invalide("Ligne " + ligne + " : pré-ZD inconnue " + l[0]);
            lots.add(new Object[]{l[0], l[1], l.length > 2 ? entier(l[2]) : null});
        }
        Set<String> existants = new HashSet<>(jdbc.queryForList("SELECT pre_zd_code || '/' || numero FROM ilots WHERE pre_zd_code = ANY(?)", String.class,
                (Object) preZdConnues.toArray(String[]::new)));
        int crees = 0;
        Set<String> vus = new HashSet<>();
        for (Object[] o : lots) { String cle = o[0] + "/" + o[1]; if (vus.add(cle) && !existants.contains(cle)) crees++; }
        // Un îlot déjà connu garde son agent, son statut et sa limite ; seul le nombre de structures attendues change.
        jdbc.batchUpdate("INSERT INTO ilots (pre_zd_code, numero, structures_attendues) VALUES (?, ?, ?) "
                + "ON CONFLICT (pre_zd_code, numero) DO UPDATE SET structures_attendues = EXCLUDED.structures_attendues", lots);
        journal.tracer("IMPORT_ILOTS", "REFERENTIEL", null, Map.of("crees", crees));
        return Map.of("crees", crees);
    }

    /** Géométries en GeoJSON (FeatureCollection, WGS84) ; chaque entité porte la propriété « code ». */
    @Transactional
    public Map<String, Integer> importerGeometries(String niveau, InputStream geojson) throws IOException {
        return importerGeometries(niveau, geojson, false);
    }

    /** seulementManquantes : ne remplit que les unités sans contour (chargement initial), sans remplacer un contour déjà importé. */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Map<String, Integer> importerGeometries(String niveau, InputStream geojson, boolean seulementManquantes) throws IOException {
        String table = switch (niveau) {
            case "commune" -> "communes";
            case "prezd" -> "pre_zd";
            default -> throw ErreurMetier.invalide("Niveau inconnu : commune ou prezd");
        };
        JsonNode racine = json.readTree(geojson);
        int maj = 0, ignores = 0;
        List<String> misesAJour = new ArrayList<>();
        for (JsonNode f : racine.path("features")) {
            String code = f.path("properties").path("code").asText(null);
            JsonNode g = f.get("geometry");
            if (code == null || g == null || g.isNull()) { ignores++; continue; }
            int n = jdbc.update("UPDATE " + table + " SET geom = ST_Multi(ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)) WHERE code = ?"
                    + (seulementManquantes ? " AND geom IS NULL" : ""), json.writeValueAsString(g), code);
            if (n == 0) ignores++; else { maj += n; misesAJour.add(code); }
        }
        if ("commune".equals(niveau)) mg.instat.rgph4.infrastructure.seed.Amorcage.recalculerContoursSuperieurs(jdbc, misesAJour);
        journal.tracer("IMPORT_GEOMETRIES", "REFERENTIEL", niveau, Map.of("misesAJour", maj, "ignorees", ignores));
        return Map.of("misesAJour", maj, "ignorees", ignores);
    }

    /** Pré-ZD en GeoJSON pour la carte de l'interface. */
    public String preZdGeoJson(Collection<String> codes) {
        if (codes.isEmpty()) return "{\"type\":\"FeatureCollection\",\"features\":[]}";
        String marques = String.join(",", Collections.nCopies(codes.size(), "?"));
        return jdbc.queryForObject("""
                SELECT json_build_object('type','FeatureCollection','features', coalesce(json_agg(json_build_object(
                  'type','Feature','geometry', ST_AsGeoJSON(p.geom, 6)::json,
                  'properties', json_build_object('code', p.code, 'statut', p.statut, 'equipe', e.code))), '[]'::json))::text
                FROM pre_zd p LEFT JOIN equipes e ON e.id = p.equipe_id
                WHERE p.geom IS NOT NULL AND p.code IN (""" + marques + ")", String.class, codes.toArray());
    }

    /** Modèle de fichier (en-tête + exemple) proposé au téléchargement sur chaque import. */
    public static String modele(String type) {
        return switch (type) {
            case "communes" -> "region_code;region_nom;district_code;district_nom;commune_code;commune_nom;milieu;longitude;latitude;nb_fokontany;nb_zd;population_projetee\n"
                    + "11;Analamanga;111;Antananarivo Renivohitra;11105;5e Arrondissement;URBAIN;47.539501;-18.880245;27;224;98500\n"
                    + "11;Analamanga;116;Antananarivo Avaradrano;11614;Masindray;RURAL;47.629687;-18.98742;11;15;12300\n";
            case "pre-zd" -> "pre_zd_code;population_estimee;menages_estimes\n110101_001;950;190\n";
            case "ilots" -> "pre_zd_code;ilot_numero;structures_attendues\n110101_001;01;25\n";
            case "materiel" -> "type;numero_serie;modele;identifiant_appareil;zone\nTABLETTE;SN-2026-0001;Samsung Tab A9;a1b2c3d4e5f6;116\nPOWER_BANK;PB-0001;Anker 20000;;116\nGPS;GPS-0001;Garmin eTrex 10;;\nCARTE_SIM;8926100000000000001;Telma;;\n";
            case "localites" -> "pre_zd_code;nom;type;menages_estimes;longitude;latitude\n110101_001;Ambohimanga;VILLAGE;120;47.5201;-18.9012\n110101_001;Ankadibe;HAMEAU;15;;\n";
            case "comptes" -> "login;nom;prenom;telephone;email;profil;zone;mot_de_passe\n"
                    + "rakoto.j;RAKOTO;Jean;0340000001;jean.rakoto@instat.mg;SUPERVISEUR_REGIONAL;11;\n"
                    + "rabe.m;RABE;Marie;0340000002;;SUPERVISEUR_DEPARTEMENTAL;116;\n"
                    + "randria.p;RANDRIA;Paul;0340000003;;CONTROLEUR;116;\n"
                    + "rasoa.l;RASOA;Lala;;;GEOMATICIEN;;MotDePasseInitial2026\n";
            // colonnes equipe et fonction facultatives (14/12/2026) : les lignes d'un même repère d'équipe forment une équipe, son chef = CHEF
            // colonne matricule facultative (16/12/2026) : retrouve la note de l'évaluation QCM saisie sur la tablette
            // banque de l'évaluation QCM (17/12/2026) ; le classeur banque_qcm.xlsx du mobile est accepté tel quel
            case "qcm" -> ServiceBanqueQcm.MODELE;
            case "equipes-agents", "agents" -> "nom;prenom;telephone;email;zone;equipe;fonction;matricule\n"
                    + "RAKOTO;Jean;0340000001;;116;A;CHEF;A00001\nRABE;Marie;0340000002;;116;A;AGENT;A00002\nRANDRIA;Paul;0340000003;;116;A;AGENT;A00003\n"
                    + "RASOA;Lala;0340000004;;116;B;CHEF;A00004\nRAZAFY;Hery;0340000005;;116;B;AGENT;A00005\nRAHARISON;Tiana;0340000006;;116;;;A00006\n";
            case "geometries-communes" -> "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":{\"code\":\"110101\"},\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[47.50,-18.90],[47.55,-18.90],[47.55,-18.95],[47.50,-18.95],[47.50,-18.90]]]}}]}\n";
            case "geometries-prezd", "limite-prezd" -> "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":{\"code\":\"110101_001\"},\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[47.50,-18.90],[47.52,-18.90],[47.52,-18.92],[47.50,-18.92],[47.50,-18.90]]]}}]}\n";
            case "limite-ilot" -> "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":{\"pre_zd\":\"110101_001\",\"ilot\":\"01\"},\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[47.50,-18.90],[47.51,-18.90],[47.51,-18.91],[47.50,-18.91],[47.50,-18.90]]]}}]}\n";
            case "sig-commune" -> """
                    Dossier SIG d'une commune : un fichier .zip contenant les shapefiles (WGS84) produits par le labo cartographique.
                    Chaque couche = .shp + .dbf (+ .cpg pour l'encodage) ; le nom de fichier commence par le préfixe de la couche :
                      lim_com_<COMMUNE>   (1 entité)  : ZDR_REG, ZDR_LREG, ZDR_DIST, ZDR_LDIST, C_COM_N (5 chiffres), ZDR_LCOM, MILIEU (1 urbain, 2 rural), NB_FKT, NB_ZD
                      lim_fkt_<COMMUNE>   (facultatif): C_FKT_N (commune + 3 chiffres), ZDR_FKT, ZDR_LFK
                      lim_pzd_<COMMUNE> ou lim_zdp_*  : C_ZDR (commune + 3 chiffres, ex. 11614002 -> pré-ZD 11614_002), ZDR_POP, NMEN_AV
                      lim_ilot_<COMMUNE>  (facultatif): C_ZDR, LILOT (3 chiffres), EXT (00 = sans extension), NBATI_AV
                      bati_com_<COMMUNE>  (facultatif): C_ZDR, LILOT, EXT, LBATI, CODEBATI, NMEN_AV, NPOP_AV
                    L'import crée ou met à jour la région, le district, la commune, les fokontany, les pré-ZD et les îlots avec leurs contours,
                    charge les bâtis comme données test des concessions, puis publie dans CSWeb les limites lim_<code>.geojson et
                    ilot_<code>_<ilot>.geojson. Il peut être rejoué.
                    """;
            default -> throw ErreurMetier.invalide("Modèle inconnu : " + type);
        };
    }

    static List<String[]> lireCsv(InputStream in, int colonnesMin) throws IOException { return lireCsv(in, colonnesMin, true); }

    /** Lit un CSV (en-tête obligatoire) ; premiereObligatoire = false accepte une première colonne vide. */
    static List<String[]> lireCsv(InputStream in, int colonnesMin, boolean premiereObligatoire) throws IOException {
        List<String[]> lignes = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String entete = r.readLine();
            if (entete == null) throw ErreurMetier.invalide("Fichier vide");
            String sep = entete.contains(";") ? ";" : ",";
            String l;
            int n = 1;
            while ((l = r.readLine()) != null) {
                n++;
                if (l.isBlank()) continue;
                String[] c = Arrays.stream(l.split(sep, -1)).map(s -> s.trim().replaceAll("^\"|\"$", "")).toArray(String[]::new);
                if (c.length < colonnesMin || (premiereObligatoire && c[0].isEmpty())) throw ErreurMetier.invalide("Ligne " + n + " incomplète");
                lignes.add(c);
            }
        }
        return lignes;
    }

    private static Integer entier(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { throw ErreurMetier.invalide("Nombre invalide : " + s); }
    }

    private static Double reel(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Double.parseDouble(s.trim().replace(',', '.')); } catch (NumberFormatException e) { throw ErreurMetier.invalide("Coordonnée invalide : " + s); }
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s; }
}
