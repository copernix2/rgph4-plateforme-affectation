package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.Localite;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.repository.LocaliteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Sprint G3 : localités attendues par pré-ZD (villages, hameaux, quartiers), saisies, importées en CSV ou proposées depuis
 * les fokontany du SIG. Reprises dans le manifeste de l'équipe pour que l'agent sache ce qu'il doit trouver.
 */
@Service
public class ServiceLocalites {

    private final LocaliteRepository localites;
    private final PreZdRepository preZds;
    private final ServicePerimetre perimetre;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;
    private final JdbcTemplate jdbc;

    public ServiceLocalites(LocaliteRepository localites, PreZdRepository preZds, ServicePerimetre perimetre, ServiceDepotCsweb depot, ServiceJournal journal, JdbcTemplate jdbc) {
        this.localites = localites; this.preZds = preZds; this.perimetre = perimetre; this.depot = depot; this.journal = journal; this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Vues.LocaliteVue> lister(String preZdCode) {
        perimetre.preZdVisible(preZdCode);
        return localites.findByPreZdCodeOrderByOrdreAscNomAsc(preZdCode).stream().map(Vues.LocaliteVue::de).toList();
    }

    /** Remplace la liste des localités d'une pré-ZD (saisie) ; noms dédoublonnés sans tenir compte de la casse. */
    @Transactional
    public List<Vues.LocaliteVue> remplacer(String preZdCode, List<Requetes.LocaliteSaisie> saisies) {
        PreZd p = perimetre.preZdVisible(preZdCode);
        List<Localite> nouvelles = normaliser(preZdCode, saisies, Localite.Source.SAISIE);
        localites.deleteByPreZdCode(preZdCode);
        localites.flush();
        List<Localite> enregistrees = localites.saveAll(nouvelles);
        journal.tracer("LOCALITES_MODIFIEES", "PRE_ZD", preZdCode, Map.of("nombre", enregistrees.size()));
        republier(p);
        return enregistrees.stream().map(Vues.LocaliteVue::de).toList();
    }

    /** Import CSV pre_zd_code;nom;type;menages_estimes;longitude;latitude : les pré-ZD présentes dans le fichier sont remplacées. */
    @Transactional
    public Vues.ResultatImportLocalites importer(InputStream csv) throws IOException {
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 2);
        Map<String, List<Requetes.LocaliteSaisie>> parPreZd = new LinkedHashMap<>();
        List<Vues.LocaliteImportee> res = new ArrayList<>();
        int n = 1, erreurs = 0;
        for (String[] l : lignes) {
            n++;
            String code = l[0].trim(), nom = l[1].trim();
            try {
                if (code.isEmpty()) throw ErreurMetier.invalide("code de pré-ZD manquant");
                if (nom.isEmpty()) throw ErreurMetier.invalide("nom manquant");
                if (!parPreZd.containsKey(code)) perimetre.preZdVisible(code);
                Localite.Type type = col(l, 2) == null ? Localite.Type.VILLAGE : type(col(l, 2));
                Integer menages = col(l, 3) == null ? null : entier(col(l, 3), "menages_estimes");
                Double lon = col(l, 4) == null ? null : reel(col(l, 4), "longitude"), lat = col(l, 5) == null ? null : reel(col(l, 5), "latitude");
                if ((lon == null) != (lat == null)) throw ErreurMetier.invalide("longitude et latitude vont ensemble");
                parPreZd.computeIfAbsent(code, k -> new ArrayList<>()).add(new Requetes.LocaliteSaisie(nom, type, menages, lon, lat));
                res.add(new Vues.LocaliteImportee(n, "OK", code, nom, null));
            } catch (ErreurMetier ex) {
                erreurs++;
                res.add(new Vues.LocaliteImportee(n, "ERREUR", code, nom, ex.getMessage()));
            }
        }
        int total = 0;
        for (Map.Entry<String, List<Requetes.LocaliteSaisie>> e : parPreZd.entrySet()) {
            PreZd p = preZds.findById(e.getKey()).orElseThrow();
            List<Localite> nouvelles = normaliser(e.getKey(), e.getValue(), Localite.Source.IMPORT);
            localites.deleteByPreZdCode(e.getKey());
            localites.flush();
            total += localites.saveAll(nouvelles).size();
            republier(p);
        }
        journal.tracer("LOCALITES_IMPORTEES", "PRE_ZD", null, Map.of("preZd", parPreZd.size(), "localites", total, "erreurs", erreurs));
        return new Vues.ResultatImportLocalites(parPreZd.size(), total, erreurs, res);
    }

    /** Propose les fokontany du SIG dont le contour croise celui de la pré-ZD (rien si l'un des deux manque). */
    @Transactional(readOnly = true)
    public List<Requetes.LocaliteSaisie> proposerDepuisSig(String preZdCode) {
        perimetre.preZdVisible(preZdCode);
        return jdbc.query("""
                SELECT f.nom, ST_X(ST_PointOnSurface(ST_Intersection(f.geom, p.geom))) AS lon, ST_Y(ST_PointOnSurface(ST_Intersection(f.geom, p.geom))) AS lat
                FROM fokontany f JOIN pre_zd p ON p.code = ? AND f.commune_code = p.commune_code
                WHERE p.geom IS NOT NULL AND f.geom IS NOT NULL AND ST_Intersects(f.geom, p.geom)
                  AND ST_Area(ST_Intersection(f.geom, p.geom)) > ST_Area(p.geom) * 0.02
                ORDER BY f.numero""", (rs, i) -> new Requetes.LocaliteSaisie(rs.getString("nom"), Localite.Type.VILLAGE, null,
                rs.getObject("lon") == null ? null : rs.getDouble("lon"), rs.getObject("lat") == null ? null : rs.getDouble("lat")), preZdCode);
    }

    private static List<Localite> normaliser(String preZdCode, List<Requetes.LocaliteSaisie> saisies, Localite.Source source) {
        List<Localite> res = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        int ordre = 0;
        for (Requetes.LocaliteSaisie s : saisies == null ? List.<Requetes.LocaliteSaisie>of() : saisies) {
            String nom = s.nom() == null ? "" : s.nom().trim();
            if (nom.isEmpty()) throw ErreurMetier.invalide("Nom de localité manquant");
            if (!vus.add(nom.toLowerCase(Locale.ROOT))) throw ErreurMetier.invalide("Localité en double : " + nom);
            if (s.menagesEstimes() != null && s.menagesEstimes() < 0) throw ErreurMetier.invalide("Ménages estimés négatifs pour " + nom);
            if ((s.longitude() == null) != (s.latitude() == null)) throw ErreurMetier.invalide("Longitude et latitude vont ensemble pour " + nom);
            if (s.latitude() != null && (Math.abs(s.latitude()) > 90 || Math.abs(s.longitude()) > 180)) throw ErreurMetier.invalide("Coordonnées hors limites pour " + nom);
            res.add(Localite.builder().preZdCode(preZdCode).nom(nom).type(s.type() == null ? Localite.Type.VILLAGE : s.type()).menagesEstimes(s.menagesEstimes())
                    .longitude(s.longitude()).latitude(s.latitude()).source(source).ordre(ordre++).build());
        }
        return res;
    }

    private void republier(PreZd p) { if (p.getEquipeId() != null) depot.demanderManifestes(List.of(p.getEquipeId())); }

    private static String col(String[] l, int i) { return l.length > i && l[i] != null && !l[i].trim().isEmpty() ? l[i].trim() : null; }
    private static Localite.Type type(String s) {
        try { return Localite.Type.valueOf(s.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide("type « " + s + " » inconnu (VILLAGE, HAMEAU, QUARTIER, AUTRE)"); }
    }
    private static Integer entier(String s, String champ) {
        try { return Integer.valueOf(s.trim()); } catch (NumberFormatException e) { throw ErreurMetier.invalide(champ + " « " + s + " » n'est pas un entier"); }
    }
    private static Double reel(String s, String champ) {
        try { return Double.valueOf(s.trim().replace(',', '.')); } catch (NumberFormatException e) { throw ErreurMetier.invalide(champ + " « " + s + " » n'est pas un nombre"); }
    }
}
