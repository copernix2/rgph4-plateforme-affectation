package mg.instat.rgph4.infrastructure.carte;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.infrastructure.config.SourcesReporting.LigneConcession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Concessions « test » tirées des bâtis numérisés au bureau (table batiments, dossier SIG importé) : un bâtiment = une unité
 * de type 1 au centroïde du polygone, avec les ménages et la population estimés du labo. L'agent est celui du lot d'îlots.
 */
@Component
@RequiredArgsConstructor
public class ConcessionsSig {

    private final JdbcTemplate jdbc;

    public boolean disponible(String preZdCode) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM batiments WHERE pre_zd_code = ?", Integer.class, preZdCode);
        return n != null && n > 0;
    }

    public List<LigneConcession> concessions(String preZdCode) {
        return jdbc.query("""
                SELECT b.code, b.ilot_numero, b.numero, ST_Y(b.point) AS lat, ST_X(b.point) AS lon, b.menages_av, b.population_av,
                       a.login AS agent_login, c.login AS chef_login
                FROM batiments b
                LEFT JOIN ilots i ON i.pre_zd_code = b.pre_zd_code AND i.numero = b.ilot_numero
                LEFT JOIN utilisateurs a ON a.id = i.agent_id
                LEFT JOIN pre_zd p ON p.code = b.pre_zd_code
                LEFT JOIN utilisateurs c ON c.equipe_id = p.equipe_id AND c.role = 'CHEF_EQUIPE'
                WHERE b.pre_zd_code = ? AND b.point IS NOT NULL
                ORDER BY b.ilot_numero, b.numero""",
                (rs, i) -> new LigneConcession(rs.getString("code"), preZdCode, rs.getString("ilot_numero"), entier(rs.getString("numero")), 1,
                        rs.getDouble("lat"), rs.getDouble("lon"), null, null, null, null, null, null,
                        (Integer) rs.getObject("menages_av"), (Integer) rs.getObject("population_av"),
                        rs.getString("agent_login"), rs.getString("chef_login"), null), preZdCode);
    }

    /** {structures, ménages} par pré-ZD, pour celles qui ont des bâtis. */
    public Map<String, long[]> volumes(Collection<String> preZdCodes) {
        Map<String, long[]> m = new HashMap<>();
        if (preZdCodes.isEmpty()) return m;
        String marques = String.join(",", Collections.nCopies(preZdCodes.size(), "?"));
        jdbc.query("SELECT pre_zd_code, count(*) AS n, coalesce(sum(menages_av), 0) AS men FROM batiments WHERE pre_zd_code IN (" + marques + ") GROUP BY pre_zd_code",
                rs -> { m.put(rs.getString(1), new long[]{rs.getLong(2), rs.getLong(3)}); }, preZdCodes.toArray());
        return m;
    }

    private static Integer entier(String s) {
        try { return s == null ? null : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return null; }
    }
}
