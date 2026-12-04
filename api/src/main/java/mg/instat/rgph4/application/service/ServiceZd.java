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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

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

    /** Publie la limite de chaque ZD du découpage validé ; retourne les numéros publiés (les ZD sans géométrie d'îlot sont ignorées). */
    @Transactional
    public List<String> publierLimites(Decoupage d, PreZd p) {
        List<String> publies = new ArrayList<>();
        for (Zd z : d.getZds()) {
            String g = geometrie(p.getCode(), z.getIlots());
            if (g == null) { log.info("ZD {} de {} : aucune limite d'îlot importée, pas de fichier zd_", z.getNumero(), p.getCode()); continue; }
            ObjectNode f = json.createObjectNode().put("type", "Feature");
            try { f.set("geometry", json.readTree(g)); } catch (IOException e) { continue; }
            ObjectNode pr = f.putObject("properties").put("zd", z.getNumero()).put("pre_zd", p.getCode()).put("code_csweb", NommageCsweb.codeCsweb(p.getCode()))
                    .put("commune", p.getCommuneCode()).put("version", d.getVersion());
            ArrayNode il = pr.putArray("ilots"); Arrays.stream(z.getIlots()).forEach(il::add);
            if (z.getMenages() != null) pr.put("menages", z.getMenages());
            if (z.getPopulation() != null) pr.put("population", z.getPopulation());
            try {
                fichiers.publierContenu(p, NommageCsweb.nomFichier(TypePaquet.LIMITE_ZD, p.getCode(), z.getNumero()), f.toString().getBytes(StandardCharsets.UTF_8));
                publies.add(z.getNumero());
            } catch (IOException e) { log.warn("Limite de la ZD {} de {} non publiée : {}", z.getNumero(), p.getCode(), e.getMessage()); }
        }
        return publies;
    }

    // ------------------------------------------------------------------ G11 : export

    public record ZdExport(String preZdCode, String numero, String codeZd, String communeCode, String communeNom, String districtCode, String districtNom,
                           String regionCode, String regionNom, String equipeCode, List<String> ilots, Integer menages, Integer population, int version,
                           String validePar, java.time.Instant valideLe, String geometrie) {}

    /** ZD des découpages validés du périmètre (dernière version validée par pré-ZD), filtrées par commune ou district. */
    @Transactional(readOnly = true)
    public List<ZdExport> zdValidees(String commune, String district) {
        Optional<Set<String>> visibles = perimetre.communesVisibles();
        Map<String, Commune> cs = communes.findAll().stream().collect(Collectors.toMap(Commune::getCode, c -> c));
        Map<String, District> ds = districts.findAll().stream().collect(Collectors.toMap(District::getCode, x -> x, (a, b) -> a));
        Map<String, Region> rs = regions.findAll().stream().collect(Collectors.toMap(Region::getCode, x -> x, (a, b) -> a));
        Map<String, PreZd> pz = preZds.findAll().stream().collect(Collectors.toMap(PreZd::getCode, x -> x));
        Map<String, Decoupage> dernier = new TreeMap<>();
        for (Decoupage d : decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.VALIDE)) {
            Decoupage prev = dernier.get(d.getPreZdCode());
            if (prev == null || prev.getVersion() < d.getVersion()) dernier.put(d.getPreZdCode(), d);
        }
        List<ZdExport> res = new ArrayList<>();
        for (Decoupage d : dernier.values()) {
            PreZd p = pz.get(d.getPreZdCode());
            if (p == null || p.getStatut() != StatutPreZd.VALIDEE) continue;
            Commune c = cs.get(p.getCommuneCode());
            if (c == null) continue;
            if (visibles.isPresent() && !visibles.get().contains(c.getCode())) continue;
            if (commune != null && !commune.isBlank() && !commune.equals(c.getCode())) continue;
            if (district != null && !district.isBlank() && !district.equals(c.getDistrictCode())) continue;
            District di = ds.get(c.getDistrictCode());
            Region r = di == null ? null : rs.get(di.getRegionCode());
            String equipe = p.getEquipeId() == null ? null : perimetre.equipesVisibles().stream().filter(e -> e.getId().equals(p.getEquipeId())).map(Equipe::getCode).findFirst().orElse(null);
            List<Zd> zds = d.getZds().stream().sorted(Comparator.comparing(Zd::getNumero)).toList();
            for (Zd z : zds) {
                res.add(new ZdExport(p.getCode(), z.getNumero(), NommageCsweb.codeCsweb(p.getCode()) + "_" + z.getNumero(), c.getCode(), c.getNom(), c.getDistrictCode(),
                        di == null ? null : di.getNom(), di == null ? null : di.getRegionCode(), r == null ? null : r.getNom(), equipe, Arrays.asList(z.getIlots()),
                        z.getMenages(), z.getPopulation(), d.getVersion(), d.getDecidePar(), d.getDecideLe(), geometrie(p.getCode(), z.getIlots())));
            }
        }
        return res;
    }

    @Transactional(readOnly = true)
    public Vues.SyntheseZd synthese(String commune, String district) {
        List<ZdExport> l = zdValidees(commune, district);
        return new Vues.SyntheseZd(l.size(), (int) l.stream().map(ZdExport::preZdCode).distinct().count(), (int) l.stream().map(ZdExport::communeCode).distinct().count(),
                (int) l.stream().filter(z -> z.geometrie() == null).count(), l.stream().mapToLong(z -> z.menages() == null ? 0 : z.menages()).sum(),
                l.stream().mapToLong(z -> z.population() == null ? 0 : z.population()).sum(),
                l.stream().map(z -> new Vues.ZdValideeVue(z.preZdCode(), z.numero(), z.codeZd(), z.communeCode(), z.communeNom(), z.districtNom(), z.regionNom(), z.equipeCode(),
                        z.ilots(), z.menages(), z.population(), z.version(), z.validePar(), z.valideLe(), z.geometrie() != null)).toList());
    }

    @Transactional(readOnly = true)
    public String geojson(String commune, String district) {
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        for (ZdExport z : zdValidees(commune, district)) {
            ObjectNode f = features.addObject().put("type", "Feature");
            try { f.set("geometry", z.geometrie() == null ? json.nullNode() : json.readTree(z.geometrie())); } catch (IOException e) { f.putNull("geometry"); }
            ObjectNode pr = f.putObject("properties").put("code_zd", z.codeZd()).put("zd", z.numero()).put("pre_zd", z.preZdCode()).put("commune", z.communeCode())
                    .put("commune_nom", z.communeNom()).put("district", z.districtCode()).put("district_nom", z.districtNom()).put("region", z.regionCode())
                    .put("region_nom", z.regionNom()).put("equipe", z.equipeCode()).put("menages", z.menages()).put("population", z.population())
                    .put("version", z.version()).put("valide_par", z.validePar()).put("valide_le", z.valideLe() == null ? null : z.valideLe().toString());
            ArrayNode il = pr.putArray("ilots"); z.ilots().forEach(il::add);
            pr.put("nb_ilots", z.ilots().size());
        }
        return fc.toString();
    }

    @Transactional(readOnly = true)
    public String correspondanceCsv(String commune, String district) {
        StringBuilder sb = new StringBuilder("code_zd;pre_zd;zd;ilot;commune;commune_nom;district;district_nom;region;region_nom;equipe;menages_zd;population_zd;nb_ilots_zd;version;valide_par;valide_le\n");
        for (ZdExport z : zdValidees(commune, district)) {
            for (String i : z.ilots()) {
                sb.append(String.join(";", z.codeZd(), z.preZdCode(), z.numero(), i, z.communeCode(), csv(z.communeNom()), n(z.districtCode()), csv(z.districtNom()), n(z.regionCode()),
                        csv(z.regionNom()), n(z.equipeCode()), n(z.menages()), n(z.population()), String.valueOf(z.ilots().size()), String.valueOf(z.version()), n(z.validePar()),
                        z.valideLe() == null ? "" : z.valideLe().toString())).append('\n');
            }
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public byte[] shapefile(String commune, String district) throws IOException {
        List<EcrivainShapefile.Champ> champs = List.of(new EcrivainShapefile.Champ("CODE_ZD", 'C', 16), new EcrivainShapefile.Champ("PRE_ZD", 'C', 12),
                new EcrivainShapefile.Champ("ZD", 'C', 4), new EcrivainShapefile.Champ("COMMUNE", 'C', 10), new EcrivainShapefile.Champ("COMMUNE_N", 'C', 60),
                new EcrivainShapefile.Champ("DISTRICT", 'C', 10), new EcrivainShapefile.Champ("DISTRICT_N", 'C', 60), new EcrivainShapefile.Champ("REGION", 'C', 4),
                new EcrivainShapefile.Champ("REGION_N", 'C', 60), new EcrivainShapefile.Champ("EQUIPE", 'C', 20), new EcrivainShapefile.Champ("ILOTS", 'C', 254),
                new EcrivainShapefile.Champ("NB_ILOTS", 'N', 6), new EcrivainShapefile.Champ("MENAGES", 'N', 8), new EcrivainShapefile.Champ("POPULATION", 'N', 10),
                new EcrivainShapefile.Champ("VERSION", 'N', 4), new EcrivainShapefile.Champ("VALIDE_PAR", 'C', 40), new EcrivainShapefile.Champ("VALIDE_LE", 'C', 10));
        List<EcrivainShapefile.Entite> entites = new ArrayList<>();
        for (ZdExport z : zdValidees(commune, district)) {
            List<List<double[]>> anneaux = new ArrayList<>(); List<Boolean> ext = new ArrayList<>();
            if (z.geometrie() != null) anneaux(json.readTree(z.geometrie()), anneaux, ext);
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("CODE_ZD", z.codeZd()); a.put("PRE_ZD", z.preZdCode()); a.put("ZD", z.numero()); a.put("COMMUNE", z.communeCode()); a.put("COMMUNE_N", z.communeNom());
            a.put("DISTRICT", z.districtCode()); a.put("DISTRICT_N", z.districtNom()); a.put("REGION", z.regionCode()); a.put("REGION_N", z.regionNom()); a.put("EQUIPE", z.equipeCode());
            a.put("ILOTS", String.join(" ", z.ilots())); a.put("NB_ILOTS", z.ilots().size()); a.put("MENAGES", z.menages()); a.put("POPULATION", z.population());
            a.put("VERSION", z.version()); a.put("VALIDE_PAR", z.validePar()); a.put("VALIDE_LE", z.valideLe() == null ? null : z.valideLe().toString().substring(0, 10));
            entites.add(new EcrivainShapefile.Entite(anneaux, ext, a));
        }
        String base = "zd_validees" + (commune != null && !commune.isBlank() ? "_" + commune : district != null && !district.isBlank() ? "_" + district : "");
        return EcrivainShapefile.zip(base, champs, entites);
    }

    // ------------------------------------------------------------------ outils

    /** Union des limites des îlots (MultiPolygon GeoJSON), ou null si aucun îlot n'a de géométrie. */
    String geometrie(String preZd, String[] ilots) {
        if (ilots == null || ilots.length == 0) return null;
        return jdbc.query("SELECT ST_AsGeoJSON(ST_Multi(ST_Union(geom)), 6) FROM ilots WHERE pre_zd_code = ? AND numero = ANY(?) AND geom IS NOT NULL",
                rs -> rs.next() ? rs.getString(1) : null, preZd, ilots);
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
