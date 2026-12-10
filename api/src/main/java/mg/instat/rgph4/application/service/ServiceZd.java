package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.EcrivainShapefile;
import mg.instat.rgph4.domain.service.NommageCsweb;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * ZD validées (sprints G11 et G12). Une ZD est la réunion des îlots qu'un découpage validé lui attribue ; sa géométrie est
 * l'union des limites d'îlots importées. G11 : export GeoJSON, shapefile et table de correspondance pré-ZD → ZD → îlots pour
 * le labo SIG. G12 : à la validation, la limite de chaque ZD est publiée dans CSWeb (lim/zd_<pré-ZD>_<ZD>.geojson) par le
 * circuit des paquets, et le manifeste de l'équipe la référence.
 */
@Service
public class ServiceZd {

    private static final Logger log = LoggerFactory.getLogger(ServiceZd.class);

    private final DecoupageRepository decoupages;
    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final ServicePerimetre perimetre;
    private final ServiceFichiersPreZd fichiers;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public ServiceZd(DecoupageRepository decoupages, PreZdRepository preZds, CommuneRepository communes, DistrictRepository districts, RegionRepository regions,
                     ServicePerimetre perimetre, ServiceFichiersPreZd fichiers, JdbcTemplate jdbc, ObjectMapper json) {
        this.decoupages = decoupages; this.preZds = preZds; this.communes = communes; this.districts = districts; this.regions = regions;
        this.perimetre = perimetre; this.fichiers = fichiers; this.jdbc = jdbc; this.json = json;
    }

    // ------------------------------------------------------------------ G12 : limites vers CSWeb

    /**
     * Publie la limite de chaque ZD du découpage validé de la commune (union des îlots, éventuellement de plusieurs pré-ZD) ; le fichier
     * lim/zd_<pré-ZD>_<ZD>.geojson est rattaché à la pré-ZD de son premier îlot. Retourne les numéros publiés (ZD sans géométrie ignorées).
     */
    @Transactional
    public List<String> publierLimites(Decoupage d, List<PreZd> ps) {
        List<String> publies = new ArrayList<>();
        Map<String, PreZd> parCsweb = new LinkedHashMap<>();
        ps.forEach(p -> parCsweb.put(NommageCsweb.codeCsweb(p.getCode()), p));
        for (Zd z : d.getZds()) {
            List<String[]> il = ilots(z.getIlots(), parCsweb.keySet().stream().map(c -> parCsweb.get(c).getCode()).toList());
            String g = geometrie(il);
            if (g == null || il.isEmpty()) { log.info("ZD {} de la commune {} : aucune limite d'îlot importée, pas de fichier zd_", z.getNumero(), d.getCommuneCode()); continue; }
            PreZd p = preZds.findById(il.get(0)[0]).orElse(null);
            if (p == null) continue;
            ObjectNode f = json.createObjectNode().put("type", "Feature");
            try { f.set("geometry", json.readTree(g)); } catch (IOException e) { continue; }
            ObjectNode pr = f.putObject("properties").put("zd", z.getNumero()).put("code_zd", codeZd(d.getCommuneCode(), z.getNumero()))
                    .put("commune", d.getCommuneCode()).put("pre_zd", p.getCode()).put("code_csweb", NommageCsweb.codeCsweb(p.getCode())).put("version", d.getVersion());
            ArrayNode arr = pr.putArray("ilots"); Arrays.stream(z.getIlots()).forEach(arr::add);
            if (z.getMenages() != null) pr.put("menages", z.getMenages());
            if (z.getPopulation() != null) pr.put("population", z.getPopulation());
            try {
                fichiers.publierContenu(p, NommageCsweb.nomFichier(TypePaquet.LIMITE_ZD, p.getCode(), z.getNumero()), f.toString().getBytes(StandardCharsets.UTF_8));
                publies.add(z.getNumero());
            } catch (IOException e) { log.warn("Limite de la ZD {} de la commune {} non publiée : {}", z.getNumero(), d.getCommuneCode(), e.getMessage()); }
        }
        return publies;
    }

    /** Code d'une ZD : commune + numéro de ZD sur 3 chiffres (la clé ZD_DICT y ajoute l'équipe, qui n'est pas une donnée géographique). */
    public static String codeZd(String commune, String numero) {
        String n = numero.replaceAll("\\D", "");
        return commune + "_" + (n.isEmpty() ? numero : String.format("%03d", Integer.parseInt(n)));
    }

    /** Îlots d'une ZD en (pré-ZD plateforme, numéro), à partir des codes complets ; un code hors des pré-ZD données est ignoré. */
    static List<String[]> ilots(String[] codes, Collection<String> preZdCodes) {
        List<String[]> r = new ArrayList<>();
        if (codes == null) return r;
        List<String> tries = preZdCodes.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();
        for (String c : codes) {
            for (String p : tries) {
                String pref = NommageCsweb.codeCsweb(p);
                if (c.startsWith(pref) && c.length() > pref.length()) { r.add(new String[]{p, c.substring(pref.length())}); break; }
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ G11 : export

    /** Périmètre d'un export : une commune, un district ou une région (le premier renseigné l'emporte) ; vide = tout le périmètre visible. */
    public record FiltreZd(String commune, String district, String region) {
        public static FiltreZd de(String commune, String district, String region) { return new FiltreZd(vide(commune), vide(district), vide(region)); }
        private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
        public boolean accepte(Commune c, District d) {
            if (commune != null) return commune.equals(c.getCode());
            if (district != null) return district.equals(c.getDistrictCode());
            if (region != null) return d != null && region.equals(d.getRegionCode());
            return true;
        }
        /** Suffixe des noms de fichiers : _<commune>, _<district>, _<région> ou rien. */
        public String suffixe() { return commune != null ? "_" + commune : district != null ? "_" + district : region != null ? "_" + region : ""; }
    }

    public record ZdExport(List<String> preZds, String numero, String codeZd, String communeCode, String communeNom, String districtCode, String districtNom,
                           String regionCode, String regionNom, String equipeCode, List<String> ilots, Integer menages, Integer population, int version,
                           String validePar, java.time.Instant valideLe, String geometrie) {}

    /** ZD des découpages validés du périmètre (dernière version validée par commune et équipe), filtrées par commune, district ou région. */
    @Transactional(readOnly = true)
    public List<ZdExport> zdValidees(FiltreZd filtre) {
        Optional<Set<String>> visibles = perimetre.communesVisibles();
        Map<String, Commune> cs = communes.findAll().stream().collect(Collectors.toMap(Commune::getCode, c -> c));
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, x -> x, (a, b) -> a));
        Map<String, Region> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, x -> x, (a, b) -> a));
        Map<String, Decoupage> dernier = new TreeMap<>();
        for (Decoupage d : decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.VALIDE)) {
            String cle = d.getCommuneCode() + "/" + d.getEquipeId();
            Decoupage prev = dernier.get(cle);
            if (prev == null || prev.getVersion() < d.getVersion()) dernier.put(cle, d);
        }
        Map<Long, String> codesEquipes = perimetre.equipesVisibles().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode, (a, b) -> a));
        List<ZdExport> res = new ArrayList<>();
        for (Decoupage d : dernier.values()) {
            Commune c = cs.get(d.getCommuneCode());
            if (c == null) continue;
            if (visibles.isPresent() && !visibles.get().contains(c.getCode())) continue;
            District di = ds.get(c.getDistrictCode());
            if (!filtre.accepte(c, di)) continue;
            List<String> pzCommune = preZds.findByCommuneCodeOrderByCode(c.getCode()).stream().map(PreZd::getCode).toList();
            Region r = di == null ? null : rs.get(di.getRegionCode());
            String equipe = d.getEquipeId() == null ? null : codesEquipes.get(d.getEquipeId());
            List<Zd> zds = d.getZds().stream().sorted(Comparator.comparing(Zd::getNumero)).toList();
            for (Zd z : zds) {
                List<String[]> il = ilots(z.getIlots(), pzCommune);
                List<String> pz = il.stream().map(x -> x[0]).distinct().sorted().toList();
                res.add(new ZdExport(pz, z.getNumero(), codeZd(c.getCode(), z.getNumero()), c.getCode(), c.getNom(), c.getDistrictCode(),
                        di == null ? null : di.getNom(), di == null ? null : di.getRegionCode(), r == null ? null : r.getNom(), equipe, Arrays.asList(z.getIlots()),
                        z.getMenages(), z.getPopulation(), d.getVersion(), d.getDecidePar(), d.getDecideLe(), geometrie(il)));
            }
        }
        return res;
    }

    @Transactional(readOnly = true)
    public Vues.SyntheseZd synthese(FiltreZd filtre) {
        List<ZdExport> l = zdValidees(filtre);
        return new Vues.SyntheseZd(l.size(), (int) l.stream().flatMap(z -> z.preZds().stream()).distinct().count(), (int) l.stream().map(ZdExport::communeCode).distinct().count(),
                (int) l.stream().filter(z -> z.geometrie() == null).count(), l.stream().mapToLong(z -> z.menages() == null ? 0 : z.menages()).sum(),
                l.stream().mapToLong(z -> z.population() == null ? 0 : z.population()).sum(),
                l.stream().map(z -> new Vues.ZdValideeVue(z.preZds(), z.numero(), z.codeZd(), z.communeCode(), z.communeNom(), z.districtNom(), z.regionNom(), z.equipeCode(),
                        z.ilots(), z.menages(), z.population(), z.version(), z.validePar(), z.valideLe(), z.geometrie() != null)).toList());
    }

    /** Communes au découpage validé du périmètre, une ligne par commune (plusieurs équipes possibles : dernière validation). */
    @Transactional(readOnly = true)
    public List<Vues.CommuneValideeVue> communesValidees(FiltreZd filtre) {
        Map<String, List<ZdExport>> parCommune = new TreeMap<>();
        for (ZdExport z : zdValidees(filtre)) parCommune.computeIfAbsent(z.communeCode(), k -> new ArrayList<>()).add(z);
        List<Vues.CommuneValideeVue> res = new ArrayList<>();
        for (List<ZdExport> l : parCommune.values()) {
            ZdExport d = l.stream().max(Comparator.comparing(z -> z.valideLe() == null ? java.time.Instant.EPOCH : z.valideLe())).orElseThrow();
            res.add(new Vues.CommuneValideeVue(d.communeCode(), d.communeNom(), d.districtCode(), d.districtNom(), d.regionCode(), d.regionNom(),
                    l.stream().map(ZdExport::equipeCode).filter(Objects::nonNull).distinct().sorted().collect(Collectors.joining(" ")),
                    l.size(), (int) l.stream().flatMap(z -> z.preZds().stream()).distinct().count(), l.stream().mapToInt(z -> z.ilots().size()).sum(),
                    (int) l.stream().filter(z -> z.geometrie() == null).count(), l.stream().mapToLong(z -> z.menages() == null ? 0 : z.menages()).sum(),
                    l.stream().mapToLong(z -> z.population() == null ? 0 : z.population()).sum(), d.version(), d.validePar(), d.valideLe()));
        }
        return res;
    }

    /**
     * Dossier d'une commune au découpage validé, pour le labo SIG : zd_validees_<commune>.geojson, le shapefile des ZD (5 fichiers),
     * la table de correspondance et ilots_<commune>.geojson (chaque îlot avec sa ZD). Vide (Optional) si la commune n'a pas de découpage validé.
     */
    @Transactional(readOnly = true)
    public Optional<byte[]> dossierCommune(String commune) throws IOException {
        FiltreZd f = FiltreZd.de(commune, null, null);
        List<ZdExport> zds = zdValidees(f);
        if (zds.isEmpty()) return Optional.empty();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.setComment("Découpage validé de la commune " + commune + " (version " + zds.get(0).version() + ")");
            ajouter(z, "zd_validees_" + commune + ".geojson", geojson(f).getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> e : fichiersShapefile(f, zds).entrySet()) ajouter(z, e.getKey(), e.getValue());
            ajouter(z, "correspondance_zd_" + commune + ".csv", ("\uFEFF" + correspondanceCsv(f)).getBytes(StandardCharsets.UTF_8));
            ajouter(z, "ilots_" + commune + ".geojson", ilotsGeojson(commune, zds).getBytes(StandardCharsets.UTF_8));
            ajouter(z, "LISEZMOI.txt", lisezMoi(commune, zds).getBytes(StandardCharsets.UTF_8));
        }
        return Optional.of(out.toByteArray());
    }

    private static void ajouter(ZipOutputStream z, String nom, byte[] octets) throws IOException {
        z.putNextEntry(new ZipEntry(nom)); z.write(octets); z.closeEntry();
    }

    private static String lisezMoi(String commune, List<ZdExport> zds) {
        ZdExport d = zds.get(0);
        return "Découpage en zones de dénombrement (ZD) validé de la commune " + commune + " " + (d.communeNom() == null ? "" : d.communeNom()) + "\n"
                + "District " + n(d.districtCode()) + " " + n(d.districtNom()) + " ; région " + n(d.regionCode()) + " " + n(d.regionNom()) + "\n"
                + "Version " + d.version() + ", validée par " + n(d.validePar()) + " le " + (d.valideLe() == null ? "" : d.valideLe().toString()) + "\n"
                + zds.size() + " ZD, " + zds.stream().mapToInt(z -> z.ilots().size()).sum() + " îlots\n\n"
                + "zd_validees_" + commune + ".geojson / .shp : une entité par ZD (union des limites d'îlots, WGS 84), code_zd = commune_numéro\n"
                + "ilots_" + commune + ".geojson : une entité par îlot avec sa ZD (code_zd), sa pré-ZD et son numéro\n"
                + "correspondance_zd_" + commune + ".csv : table pré-ZD -> ZD -> îlot (séparateur ;)\n"
                + "Une ZD sans géométrie signale des limites d'îlots non importées dans la plateforme.\n";
    }

    /** Îlots de la commune, chacun avec sa ZD (FeatureCollection ; géométrie nulle si la limite n'est pas importée). */
    String ilotsGeojson(String commune, List<ZdExport> zds) {
        List<String> pzCommune = preZds.findByCommuneCodeOrderByCode(commune).stream().map(PreZd::getCode).toList();
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        for (ZdExport z : zds) {
            for (String[] il : ilots(z.ilots().toArray(String[]::new), pzCommune)) {
                String g = jdbc.query("SELECT ST_AsGeoJSON(geom, 6) FROM ilots WHERE pre_zd_code = ? AND numero = ? AND geom IS NOT NULL",
                        rs -> rs.next() ? rs.getString(1) : null, il[0], il[1]);
                ObjectNode f = features.addObject().put("type", "Feature");
                try { f.set("geometry", g == null ? json.nullNode() : json.readTree(g)); } catch (IOException e) { f.putNull("geometry"); }
                f.putObject("properties").put("code_zd", z.codeZd()).put("zd", z.numero()).put("pre_zd", il[0]).put("code_csweb", NommageCsweb.codeCsweb(il[0]))
                        .put("ilot", il[1]).put("commune", commune).put("equipe", z.equipeCode()).put("version", z.version());
            }
        }
        return fc.toString();
    }

    @Transactional(readOnly = true)
    public String geojson(FiltreZd filtre) {
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        for (ZdExport z : zdValidees(filtre)) {
            ObjectNode f = features.addObject().put("type", "Feature");
            try { f.set("geometry", z.geometrie() == null ? json.nullNode() : json.readTree(z.geometrie())); } catch (IOException e) { f.putNull("geometry"); }
            ObjectNode pr = f.putObject("properties").put("code_zd", z.codeZd()).put("zd", z.numero()).put("pre_zd", String.join(" ", z.preZds())).put("commune", z.communeCode())
                    .put("commune_nom", z.communeNom()).put("district", z.districtCode()).put("district_nom", z.districtNom()).put("region", z.regionCode())
                    .put("region_nom", z.regionNom()).put("equipe", z.equipeCode()).put("menages", z.menages()).put("population", z.population())
                    .put("version", z.version()).put("valide_par", z.validePar()).put("valide_le", z.valideLe() == null ? null : z.valideLe().toString());
            ArrayNode il = pr.putArray("ilots"); z.ilots().forEach(il::add);
            pr.put("nb_ilots", z.ilots().size());
        }
        return fc.toString();
    }

    @Transactional(readOnly = true)
    public String correspondanceCsv(FiltreZd filtre) {
        StringBuilder sb = new StringBuilder("code_zd;pre_zd;zd;ilot;commune;commune_nom;district;district_nom;region;region_nom;equipe;menages_zd;population_zd;nb_ilots_zd;version;valide_par;valide_le\n");
        for (ZdExport z : zdValidees(filtre)) {
            for (String i : z.ilots()) {
                sb.append(String.join(";", z.codeZd(), String.join(" ", z.preZds()), z.numero(), i, z.communeCode(), csv(z.communeNom()), n(z.districtCode()), csv(z.districtNom()), n(z.regionCode()),
                        csv(z.regionNom()), n(z.equipeCode()), n(z.menages()), n(z.population()), String.valueOf(z.ilots().size()), String.valueOf(z.version()), n(z.validePar()),
                        z.valideLe() == null ? "" : z.valideLe().toString())).append('\n');
            }
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public byte[] shapefile(FiltreZd filtre) throws IOException {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zip)) {
            for (Map.Entry<String, byte[]> e : fichiersShapefile(filtre, zdValidees(filtre)).entrySet()) ajouter(z, e.getKey(), e.getValue());
        }
        return zip.toByteArray();
    }

    /** Fichiers du shapefile des ZD données (zd_validees<suffixe>.shp/.shx/.dbf/.prj/.cpg). */
    private Map<String, byte[]> fichiersShapefile(FiltreZd filtre, List<ZdExport> zds) throws IOException {
        List<EcrivainShapefile.Champ> champs = List.of(new EcrivainShapefile.Champ("CODE_ZD", 'C', 12), new EcrivainShapefile.Champ("PRE_ZD", 'C', 120),
                new EcrivainShapefile.Champ("ZD", 'C', 4), new EcrivainShapefile.Champ("COMMUNE", 'C', 10), new EcrivainShapefile.Champ("COMMUNE_N", 'C', 60),
                new EcrivainShapefile.Champ("DISTRICT", 'C', 10), new EcrivainShapefile.Champ("DISTRICT_N", 'C', 60), new EcrivainShapefile.Champ("REGION", 'C', 4),
                new EcrivainShapefile.Champ("REGION_N", 'C', 60), new EcrivainShapefile.Champ("EQUIPE", 'C', 20), new EcrivainShapefile.Champ("ILOTS", 'C', 254),
                new EcrivainShapefile.Champ("NB_ILOTS", 'N', 6), new EcrivainShapefile.Champ("MENAGES", 'N', 8), new EcrivainShapefile.Champ("POPULATION", 'N', 10),
                new EcrivainShapefile.Champ("VERSION", 'N', 4), new EcrivainShapefile.Champ("VALIDE_PAR", 'C', 40), new EcrivainShapefile.Champ("VALIDE_LE", 'C', 10));
        List<EcrivainShapefile.Entite> entites = new ArrayList<>();
        for (ZdExport z : zds) {
            List<List<double[]>> anneaux = new ArrayList<>(); List<Boolean> ext = new ArrayList<>();
            if (z.geometrie() != null) anneaux(json.readTree(z.geometrie()), anneaux, ext);
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("CODE_ZD", z.codeZd()); a.put("PRE_ZD", String.join(" ", z.preZds())); a.put("ZD", z.numero()); a.put("COMMUNE", z.communeCode()); a.put("COMMUNE_N", z.communeNom());
            a.put("DISTRICT", z.districtCode()); a.put("DISTRICT_N", z.districtNom()); a.put("REGION", z.regionCode()); a.put("REGION_N", z.regionNom()); a.put("EQUIPE", z.equipeCode());
            a.put("ILOTS", String.join(" ", z.ilots())); a.put("NB_ILOTS", z.ilots().size()); a.put("MENAGES", z.menages()); a.put("POPULATION", z.population());
            a.put("VERSION", z.version()); a.put("VALIDE_PAR", z.validePar()); a.put("VALIDE_LE", z.valideLe() == null ? null : z.valideLe().toString().substring(0, 10));
            entites.add(new EcrivainShapefile.Entite(anneaux, ext, a));
        }
        return EcrivainShapefile.fichiers("zd_validees" + filtre.suffixe(), champs, entites);
    }

    // ------------------------------------------------------------------ outils

    /** Union des limites des îlots (MultiPolygon GeoJSON), ou null si aucun îlot n'a de géométrie. */
    String geometrie(List<String[]> ilots) {
        if (ilots == null || ilots.isEmpty()) return null;
        String[] cles = ilots.stream().map(x -> x[0] + "/" + x[1]).toArray(String[]::new);
        return jdbc.query("SELECT ST_AsGeoJSON(ST_Multi(ST_Union(geom)), 6) FROM ilots WHERE pre_zd_code || '/' || numero = ANY(?) AND geom IS NOT NULL",
                rs -> rs.next() ? rs.getString(1) : null, (Object) cles);
    }

    private static void anneaux(JsonNode g, List<List<double[]>> anneaux, List<Boolean> ext) {
        String t = g.path("type").asText("");
        if ("Polygon".equals(t)) polygone(g.path("coordinates"), anneaux, ext);
        else if ("MultiPolygon".equals(t)) g.path("coordinates").forEach(p -> polygone(p, anneaux, ext));
    }

    private static void polygone(JsonNode rings, List<List<double[]>> anneaux, List<Boolean> ext) {
        boolean premier = true;
        for (JsonNode ring : rings) {
            List<double[]> a = new ArrayList<>();
            ring.forEach(pt -> a.add(new double[]{pt.get(0).asDouble(), pt.get(1).asDouble()}));
            anneaux.add(a); ext.add(premier); premier = false;
        }
    }

    private static String csv(String s) { return s == null ? "" : s.replace(';', ','); }
    private static String n(Object o) { return o == null ? "" : String.valueOf(o); }
}
