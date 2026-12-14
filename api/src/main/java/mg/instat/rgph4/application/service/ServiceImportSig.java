package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.CodesSig;
import mg.instat.rgph4.infrastructure.seed.Amorcage;
import mg.instat.rgph4.infrastructure.sig.LecteurShapefile;
import mg.instat.rgph4.infrastructure.sig.LecteurShapefile.Entite;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Import du dossier SIG d'une commune, tel que le produit le labo cartographique (zip de shapefiles WGS84) :
 *  lim_com_* (commune : région, district, milieu, nb de fokontany et de ZD prévues, contour), lim_fkt_* (fokontany), lim_pzd_* ou lim_zdp_* (pré-ZD : population et ménages
 *  estimés, contour), lim_ilot_* (îlots : bâtis attendus, contour) et bati_com_* (bâtis numérisés, données test des concessions).
 * Les codes sont convertis par {@link CodesSig}. Les limites des pré-ZD et des îlots partent ensuite vers les tablettes dans les cas
 * REF_PREZD et ILOT des équipes (refonte du 14/12/2026, plus de fichiers GeoJSON). Import rejouable (mise à jour des lignes existantes).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ServiceImportSig {

    private static final long TAILLE_MAX = 400L * 1024 * 1024;
    /** Garde-fous contre les archives piégées : nombre d'entrées et taux de compression par entrée. */
    private static final int ENTREES_MAX = 500;
    private static final long TAUX_COMPRESSION_MAX = 200;

    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;
    private final JdbcTemplate jdbc;

    /**
     * applique = false : rien n'a été écrit, car des îlots déjà entamés changeraient de limite (ilotsEntames) ;
     * le client redemande avec confirmer = true après accord de l'utilisateur (règle d'Oumar du 14/12/2026).
     */
    public record Resultat(String commune, String communeNom, int fokontany, int preZd, int ilots, int batiments, int limitesPubliees, List<String> avertissements,
                           boolean applique, List<IlotEntame> ilotsEntames) {
        public Resultat(String commune, String communeNom, int fokontany, int preZd, int ilots, int batiments, int limitesPubliees, List<String> avertissements) {
            this(commune, communeNom, fokontany, preZd, ilots, batiments, limitesPubliees, avertissements, true, List.of());
        }
        public Resultat avecAvertissements(List<String> supplement) {
            List<String> l = new ArrayList<>(avertissements); l.addAll(supplement);
            return new Resultat(commune, communeNom, fokontany, preZd, ilots, batiments, limitesPubliees, l, applique, ilotsEntames);
        }
    }

    /** Îlot dont la collecte a commencé (statut sur la plateforme, ou cas ILOT validé / redessiné sur la tablette) et dont la limite changerait. */
    public record IlotEntame(String preZd, String ilot, String statut, String equipe, boolean reprisParTablette) {}

    /** Couches reconnues par le préfixe de leur nom de fichier. */
    private record Couche(String prefixe, boolean obligatoire) {}
    private static final List<Couche> COUCHES = List.of(new Couche("lim_com", true), new Couche("lim_fkt", false), new Couche("lim_pzd", true),
            new Couche("lim_ilot", false), new Couche("bati", false));
    /** Autres préfixes rencontrés dans les dossiers du labo, ramenés à la couche canonique (lim_zdp_* = pré-ZD). */
    private static final Map<String, String> ALIAS = Map.of("lim_zdp", "lim_pzd");


    /**
     * Charge le dossier SIG d'une commune. Les statuts de collecte des îlots (plateforme et cas ILOT) ne sont jamais touchés : seule la
     * limite change. Si des îlots déjà entamés changeraient de limite et que confirmer est faux, rien n'est écrit et la liste est rendue.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Resultat importer(InputStream zip, boolean confirmer) throws IOException {
        Map<String, Map<String, byte[]>> fichiersParCouche = lireZip(zip);
        for (Couche c : COUCHES) if (c.obligatoire() && !fichiersParCouche.containsKey(c.prefixe()))
            throw ErreurMetier.invalide("Le zip ne contient pas la couche " + c.prefixe() + "_*.shp (+ .dbf)");
        List<String> avertissements = new ArrayList<>();
        if (!confirmer) {
            List<IlotEntame> entames = ilotsEntamesModifies(couche(fichiersParCouche, "lim_ilot"));
            if (!entames.isEmpty()) {
                List<Entite> com = couche(fichiersParCouche, "lim_com");
                String codeCommune = com.isEmpty() ? null : com.get(0).attributs().get("C_COM_N");
                return new Resultat(codeCommune, codeCommune == null ? null : communes.findById(codeCommune).map(Commune::getNom).orElse(null),
                        0, 0, 0, 0, 0, List.of(), false, entames);
            }
        }

        // Commune (et sa région, son district)
        List<Entite> com = couche(fichiersParCouche, "lim_com");
        if (com.size() != 1) throw ErreurMetier.invalide("lim_com doit contenir exactement une commune (" + com.size() + " trouvée(s))");
        Map<String, String> a = com.get(0).attributs();
        String codeRegion = requis(a, "ZDR_REG"), codeDistrict = requis(a, "ZDR_DIST"), codeCommune = requis(a, "C_COM_N");
        regions.saveAndFlush(Region.builder().code(codeRegion).nom(CodesSig.libelle(a.getOrDefault("ZDR_LREG", codeRegion))).build());
        districts.saveAndFlush(District.builder().code(codeDistrict).nom(CodesSig.libelle(a.getOrDefault("ZDR_LDIST", codeDistrict))).regionCode(codeRegion).build());
        Commune commune = communes.findById(codeCommune).orElse(Commune.builder().code(codeCommune).build());
        commune.setNom(CodesSig.libelle(a.getOrDefault("ZDR_LCOM", codeCommune)));
        commune.setDistrictCode(codeDistrict);
        commune.setMilieu(CodesSig.milieu(a.get("MILIEU")));
        if (a.get("NB_FKT") != null && !a.get("NB_FKT").isBlank()) commune.setNbFokontany(entier(a.get("NB_FKT")));
        if (a.get("NB_ZD") != null && !a.get("NB_ZD").isBlank()) commune.setNbZdPrevues(entier(a.get("NB_ZD")));
        communes.saveAndFlush(commune); // les écritures JDBC qui suivent s'appuient sur ces lignes
        geometrie("communes", "code", codeCommune, com.get(0).geometrieGeoJson());

        // Fokontany
        int nFkt = 0;
        for (Entite e : couche(fichiersParCouche, "lim_fkt")) {
            Map<String, String> f = e.attributs();
            String numero = String.format("%03d", entier(f.getOrDefault("ZDR_FKT", "0")));
            String code = f.getOrDefault("C_FKT_N", codeCommune + numero);
            jdbc.update("""
                    INSERT INTO fokontany (code, commune_code, numero, nom) VALUES (?, ?, ?, ?)
                    ON CONFLICT (code) DO UPDATE SET nom = EXCLUDED.nom, numero = EXCLUDED.numero, commune_code = EXCLUDED.commune_code""",
                    code, codeCommune, numero, CodesSig.libelle(f.getOrDefault("ZDR_LFK", code)));
            geometrie("fokontany", "code", code, e.geometrieGeoJson());
            nFkt++;
        }

        // Pré-ZD
        int nPzd = 0;
        Set<String> codesPreZd = new LinkedHashSet<>();
        for (Entite e : couche(fichiersParCouche, "lim_pzd")) {
            Map<String, String> f = e.attributs();
            String code = CodesSig.codePreZd(f.containsKey("C_ZDR") ? f.get("C_ZDR") : codeCommune + String.format("%03d", entier(f.getOrDefault("ZDR", "0"))));
            if (!code.startsWith(codeCommune + "_")) { avertissements.add("Pré-ZD " + code + " ignorée : hors de la commune " + codeCommune); continue; }
            PreZd p = preZds.findById(code).orElse(PreZd.builder().code(code).communeCode(codeCommune).numero(code.substring(code.indexOf('_') + 1)).build());
            if (f.containsKey("ZDR_POP")) p.setPopulationEstimee(entier(f.get("ZDR_POP")));
            if (f.containsKey("NMEN_AV")) p.setMenagesEstimes(entier(f.get("NMEN_AV")));
            preZds.saveAndFlush(p);
            geometrie("pre_zd", "code", code, e.geometrieGeoJson());
            codesPreZd.add(code);
            nPzd++;
        }

        // Îlots
        int nIlots = 0;
        for (Entite e : couche(fichiersParCouche, "lim_ilot")) {
            Map<String, String> f = e.attributs();
            String code = CodesSig.codePreZd(requis(f, "C_ZDR"));
            if (!codesPreZd.contains(code) && !preZds.existsById(code)) { avertissements.add("Îlot " + f.get("CODEILOT") + " ignoré : pré-ZD " + code + " inconnue"); continue; }
            String numero = CodesSig.numeroIlot(f.getOrDefault("LILOT", f.get("NILOT")), f.get("EXT"));
            Ilot i = ilots.findByPreZdCodeAndNumero(code, numero).orElse(Ilot.builder().preZdCode(code).numero(numero).build());
            if (f.containsKey("NBATI_AV")) i.setStructuresAttendues(entier(f.get("NBATI_AV")));
            ilots.saveAndFlush(i);
            jdbc.update("UPDATE ilots SET geom = ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)), 3)) WHERE pre_zd_code = ? AND numero = ?",
                    e.geometrieGeoJson(), code, numero);
            nIlots++;
        }

        // Bâtis (données test des concessions)
        int nBati = 0;
        List<Object[]> lots = new ArrayList<>();
        for (Entite e : couche(fichiersParCouche, "bati")) {
            Map<String, String> f = e.attributs();
            String code = CodesSig.codePreZd(requis(f, "C_ZDR"));
            if (!codesPreZd.contains(code) && !preZds.existsById(code)) continue;
            String ilot = CodesSig.numeroIlot(f.getOrDefault("LILOT", f.get("NILOT")), f.get("EXT"));
            String numero = f.getOrDefault("LBATI", f.getOrDefault("NBATI", String.valueOf(nBati + 1)));
            String cle = f.getOrDefault("CODEBATI", code.replace("_", "") + ilot + numero);
            lots.add(new Object[]{cle, code, ilot, numero, entier(f.get("NMEN_AV")), entier(f.get("NPOP_AV")), e.geometrieGeoJson()});
            nBati++;
        }
        if (nBati > 0) {
            jdbc.update("DELETE FROM batiments WHERE pre_zd_code LIKE ?", codeCommune + "\\_%");
            jdbc.batchUpdate("""
                    INSERT INTO batiments (code, pre_zd_code, ilot_numero, numero, menages_av, population_av, geom, point)
                    SELECT ?, ?, ?, ?, ?, ?, g, ST_PointOnSurface(g)
                    FROM (SELECT ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)), 3)) AS g) s
                    ON CONFLICT (code) DO UPDATE SET pre_zd_code = EXCLUDED.pre_zd_code, ilot_numero = EXCLUDED.ilot_numero, numero = EXCLUDED.numero,
                      menages_av = EXCLUDED.menages_av, population_av = EXCLUDED.population_av, geom = EXCLUDED.geom, point = EXCLUDED.point""", lots);
        }

        Amorcage.recalculerContoursSuperieurs(jdbc, List.of(codeCommune));

        // Refonte du 14/12/2026 (Oumar) : plus de lim_*.geojson ni d'ilot_*.geojson ; les limites voyagent dans les cas REF_PREZD (RP_LIM)
        // et ILOT (IL_GEO) des équipes, régénérés ci-dessous. « Limites » = pré-ZD et îlots qui ont une géométrie en base.
        int publiees = 0;
        Set<Long> equipesTouchees = new HashSet<>();
        for (String code : codesPreZd) {
            PreZd p = preZds.findById(code).orElseThrow();
            Integer n = jdbc.queryForObject("SELECT (SELECT count(*) FROM pre_zd WHERE code = ? AND geom IS NOT NULL) + (SELECT count(*) FROM ilots WHERE pre_zd_code = ? AND geom IS NOT NULL)",
                    Integer.class, code, code);
            publiees += n == null ? 0 : n;
            if (p.getEquipeId() != null) equipesTouchees.add(p.getEquipeId());
        }
        if (!equipesTouchees.isEmpty()) depot.demanderManifestes(equipesTouchees);

        Resultat r = new Resultat(codeCommune, commune.getNom(), nFkt, nPzd, nIlots, nBati, publiees, avertissements);
        journal.tracer("IMPORT_SIG_COMMUNE", "REFERENTIEL", codeCommune, Map.of("fokontany", nFkt, "preZd", nPzd, "ilots", nIlots, "batiments", nBati,
                "limitesPubliees", publiees, "avertissements", avertissements.size()));
        log.info("Dossier SIG importé pour la commune {} : {} pré-ZD, {} îlots, {} bâtis, {} limites en base (envoyées dans les cas à l'affectation)", codeCommune, nPzd, nIlots, nBati, publiees);
        return r;
    }

    private void geometrie(String table, String colonne, String code, String geojson) {
        if (geojson == null) return;
        jdbc.update("UPDATE " + table + " SET geom = ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)), 3)) WHERE " + colonne + " = ?", geojson, code);
    }

    /** Îlots du fichier déjà existants, entamés, et dont la limite changerait (une limite identique ne demande pas de confirmation). */
    private List<IlotEntame> ilotsEntamesModifies(List<Entite> fichier) {
        List<IlotEntame> res = new ArrayList<>();
        for (Entite e : fichier) {
            Map<String, String> f = e.attributs();
            if (f.get("C_ZDR") == null || f.get("C_ZDR").isBlank()) continue;
            String code = CodesSig.codePreZd(f.get("C_ZDR"));
            String numero = CodesSig.numeroIlot(f.getOrDefault("LILOT", f.get("NILOT")), f.get("EXT"));
            List<IlotEntame> l = jdbc.query("""
                    SELECT i.statut, e.code AS equipe,
                           EXISTS (SELECT 1 FROM cas_csweb c WHERE c.dictionnaire = 'ILOT_DICT' AND c.pre_zd_code = i.pre_zd_code
                                   AND c.libelle = 'Îlot ' || i.numero || ' ' || i.pre_zd_code AND c.repris_par_tablette) AS repris,
                           i.geom IS NULL OR NOT ST_Equals(i.geom, ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)), 3))) AS change
                    FROM ilots i JOIN pre_zd p ON p.code = i.pre_zd_code LEFT JOIN equipes e ON e.id = p.equipe_id
                    WHERE i.pre_zd_code = ? AND i.numero = ?""",
                    (rs, n) -> rs.getBoolean("change") && (!"A_FAIRE".equals(rs.getString("statut")) || rs.getBoolean("repris"))
                            ? new IlotEntame(code, numero, rs.getString("statut"), rs.getString("equipe"), rs.getBoolean("repris")) : null,
                    e.geometrieGeoJson(), code, numero);
            l.stream().filter(Objects::nonNull).forEach(res::add);
        }
        return res;
    }

    private static List<Entite> couche(Map<String, Map<String, byte[]>> fichiers, String prefixe) throws IOException {
        Map<String, byte[]> f = fichiers.get(prefixe);
        if (f == null) return List.of();
        if (!f.containsKey("shp") || !f.containsKey("dbf")) throw ErreurMetier.invalide("Couche " + prefixe + " : il faut le .shp et le .dbf");
        try { return LecteurShapefile.lire(f.get("shp"), f.get("dbf"), f.get("cpg")); }
        catch (IOException e) { throw ErreurMetier.invalide("Couche " + prefixe + " : " + e.getMessage()); }
    }

    /** Regroupe les fichiers du zip par couche (préfixe du nom) et extension (shp, dbf, cpg). Les sous-dossiers sont ignorés. */
    private static Map<String, Map<String, byte[]>> lireZip(InputStream in) throws IOException {
        Map<String, Map<String, byte[]>> res = new HashMap<>();
        long total = 0;
        int entrees = 0;
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (++entrees > ENTREES_MAX) throw ErreurMetier.invalide("Le zip compte plus de " + ENTREES_MAX + " fichiers : ce n'est pas un dossier SIG");
                if (e.isDirectory()) continue;
                String nom = e.getName().substring(e.getName().lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                int point = nom.lastIndexOf('.');
                if (point < 0) continue;
                String ext = nom.substring(point + 1), base = nom.substring(0, point);
                if (!ext.equals("shp") && !ext.equals("dbf") && !ext.equals("cpg")) continue;
                String prefixe = COUCHES.stream().map(Couche::prefixe).filter(base::startsWith).findFirst()
                        .orElseGet(() -> ALIAS.entrySet().stream().filter(x -> base.startsWith(x.getKey())).map(Map.Entry::getValue).findFirst().orElse(null));
                if (prefixe == null) continue;
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                long lu = copierBorne(z, b, TAILLE_MAX - total);
                total += lu;
                if (total > TAILLE_MAX) throw ErreurMetier.invalide("Le dossier SIG décompressé dépasse 400 Mo");
                if (e.getCompressedSize() > 0 && lu > e.getCompressedSize() * TAUX_COMPRESSION_MAX)
                    throw ErreurMetier.invalide("Fichier « " + nom + " » anormalement compressé : archive refusée");
                res.computeIfAbsent(prefixe, k -> new HashMap<>()).put(ext, b.toByteArray());
            }
        }
        if (res.isEmpty()) throw ErreurMetier.invalide("Le zip ne contient aucun shapefile reconnu (lim_com, lim_fkt, lim_pzd ou lim_zdp, lim_ilot, bati)");
        return res;
    }

    /** Copie au plus « max » octets (+ 1 pour détecter le dépassement) sans jamais lire une entrée entière en aveugle. */
    private static long copierBorne(InputStream in, OutputStream out, long max) throws IOException {
        byte[] tampon = new byte[64 * 1024];
        long total = 0;
        int n;
        while (total <= max && (n = in.read(tampon)) > 0) { out.write(tampon, 0, n); total += n; }
        return total;
    }

    private static String requis(Map<String, String> a, String champ) {
        String v = a.get(champ);
        if (v == null || v.isBlank()) throw ErreurMetier.invalide("Attribut " + champ + " absent du shapefile");
        return v.trim();
    }

    private static Integer entier(String s) {
        if (s == null || s.isBlank()) return null;
        try { return (int) Math.round(Double.parseDouble(s.trim())); } catch (NumberFormatException e) { return null; }
    }
}
