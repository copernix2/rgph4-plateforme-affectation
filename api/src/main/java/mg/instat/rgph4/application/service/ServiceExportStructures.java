package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import mg.instat.rgph4.application.dto.LigneConcession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.domain.entity.Commune;
import mg.instat.rgph4.domain.entity.District;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.Region;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.DistrictRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Sprint G13 : export national, régional ou par district des structures et ménages relevés (CSV et GeoJSON),
 * avec filtre de dates de relevé, pour les analyses du BCR. Les lignes viennent du port {@link FournisseurConcessions}
 * (breakout CSWeb, bâtis SIG ou démonstration) et sont limitées au périmètre de l'utilisateur.
 */
@Service
public class ServiceExportStructures {

    static final Map<Integer, String> TYPES = Map.of(1, "Bâtiment", 2, "Infrastructure hors structure", 3, "Site sans-abri", 4, "Point à supprimer");
    static final String ENTETE_CSV = "region;region_nom;district;district_nom;commune;commune_nom;pre_zd;ilot;numero;type;type_libelle;latitude;longitude;precision_gps;forme;etages;occupation;usage_local;nb_locaux;nb_menages;nb_personnes;agent;chef;date_releve;source";

    /** Filtre de l'export : territoire (codes facultatifs, emboîtés) et période de relevé (dates locales incluses). */
    public record Filtre(String region, String district, String commune, LocalDate du, LocalDate au) {}

    /** Une structure exportée, enrichie du territoire. */
    public record LigneExport(String regionCode, String regionNom, String districtCode, String districtNom, String communeCode, String communeNom,
                              String source, LigneConcession c) {}

    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final FournisseurConcessions concessions;
    private final ServicePerimetre perimetre;
    private final ObjectMapper json;
    private final ZoneId fuseau;

    public ServiceExportStructures(PreZdRepository preZds, CommuneRepository communes, DistrictRepository districts, RegionRepository regions,
                                   FournisseurConcessions concessions, ServicePerimetre perimetre, ObjectMapper json,
                                   @org.springframework.beans.factory.annotation.Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau) {
        this.preZds = preZds; this.communes = communes; this.districts = districts; this.regions = regions;
        this.concessions = concessions; this.perimetre = perimetre; this.json = json; this.fuseau = ZoneId.of(fuseau);
    }

    /** Lignes exportées, dans l'ordre commune, pré-ZD, îlot, numéro (vide si aucune source n'est branchée). */
    @Transactional(readOnly = true)
    public List<LigneExport> lignes(Filtre f) {
        if (f.du() != null && f.au() != null && f.au().isBefore(f.du())) throw new ErreurMetier(HttpStatus.BAD_REQUEST, "La date de fin précède la date de début");
        Optional<Set<String>> visibles = perimetre.communesVisibles();
        Map<String, District> ds = new HashMap<>(); districts.findAll().forEach(d -> ds.putIfAbsent(d.getCode(), d));
        Map<String, Region> rs = new HashMap<>(); regions.findAll().forEach(r -> rs.putIfAbsent(r.getCode(), r));
        Instant debut = f.du() == null ? null : f.du().atStartOfDay(fuseau).toInstant();
        Instant fin = f.au() == null ? null : f.au().plusDays(1).atStartOfDay(fuseau).toInstant();
        List<LigneExport> res = new ArrayList<>();
        for (Commune c : communes.findAll().stream().sorted(Comparator.comparing(Commune::getCode)).toList()) {
            if (visibles.isPresent() && !visibles.get().contains(c.getCode())) continue;
            if (vide(f.commune()) == null ? false : !f.commune().equals(c.getCode())) continue;
            District d = ds.get(c.getDistrictCode());
            if (vide(f.district()) != null && !f.district().equals(c.getDistrictCode())) continue;
            Region r = d == null ? null : rs.get(d.getRegionCode());
            if (vide(f.region()) != null && (d == null || !f.region().equals(d.getRegionCode()))) continue;
            for (PreZd p : preZds.findByCommuneCodeOrderByCode(c.getCode())) {
                List<LigneConcession> l = concessions.concessions(p.getCode()).orElse(List.of());
                if (l.isEmpty()) continue;
                String source = concessions.source(p.getCode());
                l.stream().filter(x -> dans(x.dateReleve(), debut, fin))
                        .sorted(Comparator.comparing((LigneConcession x) -> x.ilot() == null ? "" : x.ilot()).thenComparing(x -> x.numero() == null ? 0 : x.numero()))
                        .forEach(x -> res.add(new LigneExport(d == null ? null : d.getRegionCode(), r == null ? null : r.getNom(), c.getDistrictCode(),
                                d == null ? null : d.getNom(), c.getCode(), c.getNom(), source, x)));
            }
        }
        return res;
    }

    @Transactional(readOnly = true)
    public Vues.SyntheseExportStructures synthese(Filtre f) {
        List<LigneExport> l = lignes(f);
        Map<String, Long> parType = new TreeMap<>();
        l.forEach(x -> parType.merge(TYPES.getOrDefault(x.c().type(), "Autre"), 1L, Long::sum));
        return new Vues.SyntheseExportStructures(l.size(), l.stream().mapToLong(x -> n(x.c().nbMenages())).sum(), l.stream().mapToLong(x -> n(x.c().nbPersonnes())).sum(),
                (int) l.stream().map(LigneExport::communeCode).distinct().count(), (int) l.stream().map(x -> x.c().preZd()).distinct().count(),
                l.stream().map(x -> x.c().dateReleve()).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null),
                l.stream().map(x -> x.c().dateReleve()).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null), parType,
                l.stream().map(LigneExport::source).filter(Objects::nonNull).distinct().sorted().toList());
    }

    @Transactional(readOnly = true)
    public String csv(Filtre f) {
        StringBuilder sb = new StringBuilder(ENTETE_CSV).append('\n');
        for (LigneExport x : lignes(f)) {
            LigneConcession c = x.c();
            sb.append(s(x.regionCode())).append(';').append(s(x.regionNom())).append(';').append(s(x.districtCode())).append(';').append(s(x.districtNom())).append(';')
              .append(s(x.communeCode())).append(';').append(s(x.communeNom())).append(';').append(s(c.preZd())).append(';').append(s(c.ilot())).append(';')
              .append(c.numero() == null ? "" : c.numero()).append(';').append(c.type()).append(';').append(TYPES.getOrDefault(c.type(), "Autre")).append(';')
              .append(c.latitude()).append(';').append(c.longitude()).append(';').append(c.precisionGps() == null ? "" : c.precisionGps()).append(';')
              .append(c.forme() == null ? "" : c.forme()).append(';').append(c.etages() == null ? "" : c.etages()).append(';').append(c.occupation() == null ? "" : c.occupation()).append(';')
              .append(s(c.usageLocal())).append(';').append(c.nbLocaux() == null ? "" : c.nbLocaux()).append(';').append(c.nbMenages() == null ? "" : c.nbMenages()).append(';')
              .append(c.nbPersonnes() == null ? "" : c.nbPersonnes()).append(';').append(s(c.agentLogin())).append(';').append(s(c.chefLogin())).append(';')
              .append(c.dateReleve() == null ? "" : c.dateReleve()).append(';').append(s(x.source())).append('\n');
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public String geojson(Filtre f) {
        ObjectNode fc = json.createObjectNode().put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        for (LigneExport x : lignes(f)) {
            LigneConcession c = x.c();
            ObjectNode ft = features.addObject().put("type", "Feature");
            ft.putObject("geometry").put("type", "Point").putArray("coordinates").add(c.longitude()).add(c.latitude());
            ObjectNode pr = ft.putObject("properties").put("cle", c.cle()).put("region", x.regionCode()).put("region_nom", x.regionNom()).put("district", x.districtCode())
                    .put("district_nom", x.districtNom()).put("commune", x.communeCode()).put("commune_nom", x.communeNom()).put("pre_zd", c.preZd()).put("ilot", c.ilot())
                    .put("numero", c.numero()).put("type", c.type()).put("type_libelle", TYPES.getOrDefault(c.type(), "Autre")).put("precision_gps", c.precisionGps())
                    .put("forme", c.forme()).put("etages", c.etages()).put("occupation", c.occupation()).put("usage_local", c.usageLocal()).put("nb_locaux", c.nbLocaux())
                    .put("nb_menages", c.nbMenages()).put("nb_personnes", c.nbPersonnes()).put("agent", c.agentLogin()).put("chef", c.chefLogin()).put("source", x.source());
            pr.put("date_releve", c.dateReleve() == null ? null : c.dateReleve().toString());
        }
        return fc.toString();
    }

    private static boolean dans(Instant t, Instant debut, Instant fin) {
        if (debut == null && fin == null) return true;
        if (t == null) return false;
        return (debut == null || !t.isBefore(debut)) && (fin == null || t.isBefore(fin));
    }
    private static String vide(String s) { return s == null || s.isBlank() ? null : s; }
    private static String s(String v) { return v == null ? "" : v.replace(';', ','); }
    private static long n(Integer i) { return i == null ? 0 : i; }
}
