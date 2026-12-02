package mg.instat.rgph4.infrastructure.carte;

import mg.instat.rgph4.infrastructure.config.SourcesReporting.LigneConcession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Concessions de démonstration : points tirés dans le contour de la pré-ZD (ST_GeneratePoints, graine fixe = même
 * jeu à chaque appel), rattachés à l'îlot qui les contient, répartis entre les agents de l'équipe affectée.
 * Seules les pré-ZD affectées en ont ; une pré-ZD validée est « complète », une pré-ZD seulement affectée a peu de points.
 */
@Component
public class ConcessionsDemo {

    private final JdbcTemplate jdbc;

    public ConcessionsDemo(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<LigneConcession> concessions(String preZdCode) {
        Map<String, Object> p = jdbc.queryForMap("""
                SELECT p.statut, p.menages_estimes, p.equipe_id, (p.geom IS NOT NULL) AS avec_geom,
                       (SELECT count(*) FROM ilots i WHERE i.pre_zd_code = p.code) AS nb_ilots
                FROM pre_zd p WHERE p.code = ?""", preZdCode);
        String statut = (String) p.get("statut");
        if (p.get("equipe_id") == null || !Boolean.TRUE.equals(p.get("avec_geom")) || "A_AFFECTER".equals(statut)) return List.of();
        int estimes = p.get("menages_estimes") == null ? 200 : ((Number) p.get("menages_estimes")).intValue();
        int graine = Math.abs(preZdCode.hashCode() % 1000);
        double part = switch (statut) { case "VALIDEE" -> 1.0; case "DECOUPAGE_SOUMIS" -> 0.9; case "EN_COURS" -> 0.35 + (graine % 40) / 100.0; default -> 0.08; };
        int n = Math.max(3, (int) Math.round(estimes * 0.8 * part));
        List<String> agents = jdbc.queryForList("SELECT login FROM utilisateurs WHERE equipe_id = ? AND role = 'AGENT' AND actif ORDER BY login",
                String.class, ((Number) p.get("equipe_id")).longValue());
        String chef = jdbc.query("SELECT login FROM utilisateurs WHERE equipe_id = ? AND role = 'CHEF_EQUIPE' ORDER BY login LIMIT 1",
                rs -> rs.next() ? rs.getString(1) : null, ((Number) p.get("equipe_id")).longValue());
        List<Map<String, Object>> pts = jdbc.queryForList("""
                SELECT ST_X(g) AS lon, ST_Y(g) AS lat,
                       (SELECT i.numero FROM ilots i WHERE i.pre_zd_code = ? AND i.geom IS NOT NULL AND ST_Contains(i.geom, g) LIMIT 1) AS ilot
                FROM (SELECT (ST_Dump(ST_GeneratePoints(geom, ?, ?))).geom AS g FROM pre_zd WHERE code = ?) s""",
                preZdCode, n, graine, preZdCode);
        List<String> ilots = jdbc.queryForList("SELECT numero FROM ilots WHERE pre_zd_code = ? ORDER BY numero", String.class, preZdCode);
        Random alea = new Random(graine);
        Instant debut = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(9, ChronoUnit.DAYS);
        List<LigneConcession> res = new ArrayList<>(pts.size());
        int k = 0;
        for (Map<String, Object> pt : pts) {
            k++;
            int tirage = alea.nextInt(100);
            int type = tirage < 86 ? 1 : tirage < 95 ? 2 : tirage < 98 ? 3 : 4;
            String ilot = pt.get("ilot") != null ? (String) pt.get("ilot") : ilots.isEmpty() ? null : ilots.get(k % ilots.size());
            String agent = agents.isEmpty() ? null : agents.get(ilot == null ? k % agents.size() : Math.abs(ilot.hashCode()) % agents.size());
            Integer locaux = null, menages = null, personnes = null;
            if (type == 1) {
                locaux = 1 + (alea.nextInt(10) < 2 ? alea.nextInt(3) + 1 : 0);
                menages = alea.nextInt(10) < 1 ? 0 : locaux + (alea.nextInt(4) == 0 ? 1 : 0);
            } else if (type == 3) {
                menages = 1;
            }
            if (menages != null) personnes = menages == 0 ? 0 : menages * (2 + alea.nextInt(5));
            Instant date = debut.plus(Math.min(9L, ((k - 1) * 10L) / Math.max(1, pts.size())), ChronoUnit.DAYS).plusSeconds(28800 + alea.nextInt(36000));
            res.add(new LigneConcession("D" + graine + "-" + k, preZdCode, ilot, k, type, (Double) pt.get("lat"), (Double) pt.get("lon"),
                    1 + alea.nextInt(3), type == 1 ? 1 + alea.nextInt(5) : null, type == 1 ? 1 + alea.nextInt(3) : null,
                    type == 1 ? (menages != null && menages == 0 ? 2 : 1) : null, type == 1 ? (menages != null && menages == 0 ? "D" : "A") : null,
                    locaux, menages, personnes, agent, chef, date));
        }
        return res;
    }
}
