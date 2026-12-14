package mg.instat.rgph4.infrastructure.seed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Au premier démarrage : crée le compte administrateur (APP_ADMIN_LOGIN / APP_ADMIN_MOT_DE_PASSE).
 * Avec APP_DEMO=true : ajoute un jeu de démonstration fictif (codes 99xx) pour la formation et les tests.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Amorcage implements ApplicationRunner {

    private final UtilisateurRepository utilisateurs;
    private final JdbcTemplate jdbc;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final CommuneRepository communes;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final PasswordEncoder encodeur;
    private final mg.instat.rgph4.application.service.ServiceDroits droits;

    @Value("${app.admin.login:admin}") private String adminLogin;
    @Value("${app.admin.mot-de-passe:}") private String adminMdp;
    @Value("${app.demo:false}") private boolean demo;
    @Value("${app.demo.mot-de-passe:}") private String demoMdp;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        droits.semerRolesSysteme();
        if (utilisateurs.count() == 0) {
            if (adminMdp == null || adminMdp.length() < 12) {
                throw new IllegalStateException("Premier démarrage : définissez APP_ADMIN_MOT_DE_PASSE (12 caractères minimum)");
            }
            utilisateurs.save(Utilisateur.builder().login(adminLogin.toLowerCase()).nom("Administrateur").role(Role.ADMIN)
                    .motDePasse(encodeur.encode(adminMdp)).build());
            log.info("Compte administrateur « {} » créé", adminLogin);
        }
        if (demo && (demoMdp == null || demoMdp.isBlank()))
            throw new IllegalStateException("APP_DEMO=true exige APP_DEMO_MOT_DE_PASSE (mot de passe commun des comptes .demo) : aucune valeur par défaut");
        if (demo && !regions.existsById("99")) demo();
    }

    private void demo() {
        regions.save(Region.builder().code("99").nom("Région démo").build());
        districts.save(District.builder().code("9901").nom("District démo").regionCode("99").build());
        String[][] cs = {{"9901", "Commune démo A", "URBAIN"}, {"9902", "Commune démo B", "RURAL"}};
        for (String[] c : cs) communes.save(Commune.builder().code(c[0]).nom(c[1]).districtCode("9901").milieu(c[2]).build());
        Equipe e1 = equipes.save(Equipe.builder().code("EQ-D01").nom("Équipe démo 1").regionCode("99").districtCode("9901").build());
        Equipe e2 = equipes.save(Equipe.builder().code("EQ-D02").nom("Équipe démo 2").regionCode("99").districtCode("9901").build());
        String h = encodeur.encode(demoMdp);
        utilisateurs.save(Utilisateur.builder().login("national.demo").nom("Superviseur national").prenom("Démo").role(Role.SUPERVISEUR_NATIONAL).motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("regional.demo").nom("Superviseur régional").prenom("Démo").role(Role.SUPERVISEUR_REGIONAL).regionCode("99").motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("departemental.demo").nom("Superviseur départemental").prenom("Démo").role(Role.SUPERVISEUR_DEPARTEMENTAL).regionCode("99").districtCode("9901").motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("controleur.demo").nom("Contrôleur").prenom("Démo").role(Role.CONTROLEUR).regionCode("99").districtCode("9901").motDePasse(h).build());
        int n = 0;
        for (Equipe e : new Equipe[]{e1, e2}) {
            n++;
            utilisateurs.save(Utilisateur.builder().login("chef" + n + ".demo").nom("Chef " + n).prenom("Démo").role(Role.CHEF_EQUIPE)
                    .equipeId(e.getId()).regionCode("99").districtCode("9901").motDePasse(h).build());
            for (int a = 1; a <= 3; a++) {
                utilisateurs.save(Utilisateur.builder().login("agent" + n + a + ".demo").nom("Agent " + n + "." + a).prenom("Démo")
                        .role(Role.AGENT).equipeId(e.getId()).regionCode("99").districtCode("9901").motDePasse(h).build());
            }
        }
        for (String c : new String[]{"9901", "9902"}) {
            for (int p = 1; p <= 4; p++) {
                String code = c + "_" + String.format("%03d", p);
                preZds.save(PreZd.builder().code(code).communeCode(c).numero(String.format("%03d", p))
                        .populationEstimee(900 + 37 * p).menagesEstimes(180 + 8 * p).build());
                for (int i = 1; i <= 6; i++) ilots.save(Ilot.builder().preZdCode(code).numero(String.format("%02d", i)).structuresAttendues(20 + i).build());
            }
        }
        // fokontany de démonstration (sans contour) : le cahier commune en a besoin avant toute affectation (règle du 14/12/2026)
        for (String c : new String[]{"9901", "9902"})
            for (int f = 1; f <= 2; f++) jdbc.update("INSERT INTO fokontany (code, commune_code, numero, nom) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
                    c + String.format("%03d", f), c, String.format("%03d", f), "Fokontany démo " + c + "-" + f);
        geometriesDemo();
        log.info("Jeu de démonstration créé (mot de passe commun des comptes .demo défini par APP_DEMO_MOT_DE_PASSE)");
    }

    /**
     * Contours de démonstration (quartier au nord d'Antananarivo) : deux communes côte à côte, quatre pré-ZD par commune
     * (grille 2 × 2), six îlots par pré-ZD (grille 3 × 2). Les régions et districts sont déduits par fusion.
     */
    private void geometriesDemo() {
        double lon0 = 47.50, lat0 = -18.93, largeur = 0.06, hauteur = 0.06;
        String[] cs = {"9901", "9902"};
        for (int c = 0; c < cs.length; c++) {
            double cx = lon0 + c * largeur;
            jdbc.update("UPDATE communes SET geom = ST_Multi(ST_MakeEnvelope(?, ?, ?, ?, 4326)) WHERE code = ?", cx, lat0, cx + largeur, lat0 + hauteur, cs[c]);
            for (int p = 1; p <= 4; p++) {
                double px = cx + ((p - 1) % 2) * largeur / 2, py = lat0 + ((p - 1) / 2) * hauteur / 2;
                String code = cs[c] + "_" + String.format("%03d", p);
                jdbc.update("UPDATE pre_zd SET geom = ST_Multi(ST_MakeEnvelope(?, ?, ?, ?, 4326)) WHERE code = ?", px, py, px + largeur / 2, py + hauteur / 2, code);
                for (int i = 1; i <= 6; i++) {
                    double ix = px + ((i - 1) % 3) * largeur / 6, iy = py + ((i - 1) / 3) * hauteur / 4;
                    jdbc.update("UPDATE ilots SET geom = ST_Multi(ST_MakeEnvelope(?, ?, ?, ?, 4326)) WHERE pre_zd_code = ? AND numero = ?",
                            ix, iy, ix + largeur / 6, iy + hauteur / 4, code, String.format("%02d", i));
                }
            }
        }
        recalculerContoursSuperieurs(jdbc);
    }

    /** Régions et districts = fusion des communes (appelé après tout import de géométries communes). */
    public static void recalculerContoursSuperieurs(JdbcTemplate jdbc) {
        jdbc.update("UPDATE districts d SET geom = sub.g FROM (SELECT district_code, ST_Multi(ST_Union(geom)) AS g FROM communes WHERE geom IS NOT NULL GROUP BY district_code) sub WHERE sub.district_code = d.code");
        jdbc.update("UPDATE regions r SET geom = sub.g FROM (SELECT region_code, ST_Multi(ST_Union(geom)) AS g FROM districts WHERE geom IS NOT NULL GROUP BY region_code) sub WHERE sub.region_code = r.code");
        recalculerPoints(jdbc);
    }

    /** Même recalcul, limité aux districts et régions des communes données (import d'un dossier SIG, d'un GeoJSON partiel). */
    public static void recalculerContoursSuperieurs(JdbcTemplate jdbc, java.util.Collection<String> communes) {
        if (communes.isEmpty()) return;
        String[] codes = communes.toArray(String[]::new);
        jdbc.update("UPDATE districts d SET geom = sub.g FROM (SELECT district_code, ST_Multi(ST_Union(geom)) AS g FROM communes "
                + "WHERE geom IS NOT NULL AND district_code IN (SELECT DISTINCT district_code FROM communes WHERE code = ANY(?)) GROUP BY district_code) sub "
                + "WHERE sub.district_code = d.code", (Object) codes);
        jdbc.update("UPDATE regions r SET geom = sub.g FROM (SELECT region_code, ST_Multi(ST_Union(geom)) AS g FROM districts "
                + "WHERE geom IS NOT NULL AND region_code IN (SELECT DISTINCT d.region_code FROM districts d JOIN communes c ON c.district_code = d.code WHERE c.code = ANY(?)) "
                + "GROUP BY region_code) sub WHERE sub.region_code = r.code", (Object) codes);
        jdbc.update("UPDATE communes SET point = ST_PointOnSurface(geom) WHERE geom IS NOT NULL AND code = ANY(?)", (Object) codes);
        jdbc.update("UPDATE districts d SET point = COALESCE(ST_PointOnSurface(d.geom), sub.p) FROM (SELECT district_code, ST_Centroid(ST_Collect(point)) AS p "
                + "FROM communes WHERE point IS NOT NULL GROUP BY district_code) sub WHERE sub.district_code = d.code "
                + "AND d.code IN (SELECT DISTINCT district_code FROM communes WHERE code = ANY(?))", (Object) codes);
        jdbc.update("UPDATE regions r SET point = COALESCE(ST_PointOnSurface(r.geom), sub.p) FROM (SELECT region_code, ST_Centroid(ST_Collect(point)) AS p "
                + "FROM districts WHERE point IS NOT NULL GROUP BY region_code) sub WHERE sub.region_code = r.code "
                + "AND r.code IN (SELECT DISTINCT d.region_code FROM districts d JOIN communes c ON c.district_code = d.code WHERE c.code = ANY(?))", (Object) codes);
    }

    /** Points des unités pour la carte : contour quand il existe, sinon point de la liste des communes, puis centroïdes vers le haut. */
    public static void recalculerPoints(JdbcTemplate jdbc) {
        jdbc.update("UPDATE communes SET point = ST_PointOnSurface(geom) WHERE geom IS NOT NULL");
        jdbc.update("UPDATE districts d SET point = COALESCE(ST_PointOnSurface(d.geom), sub.p) FROM (SELECT district_code, ST_Centroid(ST_Collect(point)) AS p FROM communes WHERE point IS NOT NULL GROUP BY district_code) sub WHERE sub.district_code = d.code");
        jdbc.update("UPDATE regions r SET point = COALESCE(ST_PointOnSurface(r.geom), sub.p) FROM (SELECT region_code, ST_Centroid(ST_Collect(point)) AS p FROM districts WHERE point IS NOT NULL GROUP BY region_code) sub WHERE sub.region_code = r.code");
    }
}
