package mg.instat.rgph4.infrastructure.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sources de reporting en lecture seule, toutes deux facultatives (comme la base de reporting de Nujum) :
 *  - base de breakout CSWeb (PostgreSQL) : vue v_avancement_ilot(pre_zd_code, ilot_numero, agent_login, structures, menages, derniere_maj)
 *  - base de métadonnées CSWeb (MySQL)  : cspro_sync_history, pour la dernière synchronisation de chaque compte.
 * Volontairement hors du contexte des DataSource Spring pour ne pas perturber la base principale.
 */
@Slf4j
@Component
public class SourcesReporting {

    private final JdbcTemplate breakout;
    private final JdbcTemplate metadonnees;

    public SourcesReporting(@Value("${reporting.breakout.url:}") String bUrl, @Value("${reporting.breakout.utilisateur:}") String bUser,
                            @Value("${reporting.breakout.mot-de-passe:}") String bMdp,
                            @Value("${reporting.csweb.url:}") String cUrl, @Value("${reporting.csweb.utilisateur:}") String cUser,
                            @Value("${reporting.csweb.mot-de-passe:}") String cMdp) {
        this.breakout = creer("breakout", bUrl, bUser, bMdp);
        this.metadonnees = creer("csweb-metadonnees", cUrl, cUser, cMdp);
    }

    private static JdbcTemplate creer(String nom, String url, String user, String mdp) {
        if (url == null || url.isBlank()) return null;
        HikariConfig c = new HikariConfig();
        c.setPoolName("reporting-" + nom);
        c.setJdbcUrl(url);
        c.setUsername(user);
        c.setPassword(mdp);
        c.setReadOnly(true);
        c.setMaximumPoolSize(3);
        c.setMinimumIdle(0);
        c.setInitializationFailTimeout(-1); // l'API démarre même si la base est injoignable
        return new JdbcTemplate(new HikariDataSource(c));
    }

    public record LigneBreakout(String preZd, String ilot, String agent, long structures, long menages, Instant derniereMaj) {}

    /** Lignes de la vue d'avancement, ou vide si la vue n'existe pas encore ou si la base est injoignable. */
    public Optional<List<LigneBreakout>> avancementIlots() {
        if (breakout == null) return Optional.empty();
        try {
            return Optional.of(breakout.query("SELECT pre_zd_code, ilot_numero, agent_login, structures, menages, derniere_maj FROM v_avancement_ilot",
                    (rs, i) -> new LigneBreakout(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5),
                            rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant())));
        } catch (Exception e) {
            log.warn("Vue v_avancement_ilot indisponible : {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Dernière synchronisation CSWeb par login (en minuscules). */
    public Map<String, Instant> dernieresSynchros() {
        Map<String, Instant> res = new HashMap<>();
        if (metadonnees == null) return res;
        try {
            metadonnees.query("SELECT LOWER(username), MAX(created_time) FROM cspro_sync_history WHERE username IS NOT NULL GROUP BY LOWER(username)",
                    rs -> { res.put(rs.getString(1), rs.getTimestamp(2).toInstant()); });
        } catch (Exception e) {
            log.warn("Historique de synchronisation CSWeb indisponible : {}", e.getMessage());
        }
        return res;
    }
}
