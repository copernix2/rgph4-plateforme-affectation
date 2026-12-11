package mg.instat.rgph4.infrastructure.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import mg.instat.rgph4.application.dto.LigneBreakout;
import mg.instat.rgph4.application.dto.LigneConcession;
import mg.instat.rgph4.application.dto.LigneJour;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.port.SourceAvancement;
import mg.instat.rgph4.infrastructure.reporting.RequetesBreakoutCarto2027;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sources de reporting en lecture seule, toutes deux facultatives (comme la base de reporting de Nujum) :
 *  - base de breakout CSWeb (PostgreSQL) : tables du breakout des dictionnaires UD et LOC de CARTO2027, interrogées directement
 *    par les requêtes de RequetesBreakoutCarto2027 (plus de vues à poser à la main : elles se perdaient à la redéclaration des dictionnaires)
 *  - base de métadonnées CSWeb (MySQL)  : cspro_sync_history, pour la dernière synchronisation de chaque compte.
 * Volontairement hors du contexte des DataSource Spring pour ne pas perturber la base principale.
 */
@Slf4j
@Component
public class SourcesReporting implements SourceAvancement {

    private final JdbcTemplate breakout;
    private final JdbcTemplate metadonnees;
    /** Dernier état constaté de chaque source (mis à jour à chaque lecture). */
    private volatile SituationSource situationBreakout = SituationSource.NON_CONFIGUREE;
    private volatile SituationSource situationSynchros = SituationSource.NON_CONFIGUREE;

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

    /** Avancement par îlot, ou vide si le breakout UD n'existe pas encore ou si la base est injoignable. */
    @Override public Optional<List<LigneBreakout>> avancementIlots() {
        if (breakout == null) return Optional.empty();
        try {
            situationBreakout = SituationSource.DISPONIBLE;
            return Optional.of(breakout.query(RequetesBreakoutCarto2027.AVANCEMENT_ILOT, (rs, i) -> new LigneBreakout(
                    rs.getString("pre_zd_code"), rs.getString("ilot_numero"), rs.getString("agent_login"),
                    rs.getLong("structures"), rs.getLong("menages"),
                    rs.getTimestamp("derniere_maj") == null ? null : rs.getTimestamp("derniere_maj").toInstant(),
                    optionnel(rs, "structures_sans_gps"), optionnel(rs, "structures_hors_pre_zd"), optionnel(rs, "doublons"))));
        } catch (Exception e) {
            situationBreakout = SituationSource.depuis(e);
            log.warn("Avancement par îlot (breakout UD) indisponible ({}) : {}", situationBreakout.etat(), e.getMessage());
            return Optional.empty();
        }
    }

    /** Volumes par jour et par pré-ZD (pour le rythme et la date de fin projetée), ou vide si le breakout UD n'existe pas. */
    @Override public Optional<List<LigneJour>> avancementParJour() {
        if (breakout == null) return Optional.empty();
        try {
            return Optional.of(breakout.query(RequetesBreakoutCarto2027.AVANCEMENT_JOUR,
                    (rs, i) -> new LigneJour(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getLong(3), rs.getLong(4))));
        } catch (Exception e) {
            log.debug("Avancement par jour (breakout UD) indisponible : {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override public boolean breakoutConfigure() { return breakout != null; }

    /** État de la base de breakout tel que constaté à la dernière lecture. */
    @Override public SituationSource situationBreakout() { return breakout == null ? SituationSource.NON_CONFIGUREE : situationBreakout; }

    /** État de l'historique de synchronisation CSWeb (base de métadonnées) tel que constaté à la dernière lecture. */
    @Override public SituationSource situationSynchros() { return metadonnees == null ? SituationSource.NON_CONFIGUREE : situationSynchros; }

    /** Concessions d'une pré-ZD, ou vide si la base de breakout n'est pas branchée ou si le breakout UD/LOC manque. */
    public Optional<List<LigneConcession>> concessions(String preZdCode) {
        if (breakout == null) return Optional.empty();
        try {
            return Optional.of(breakout.query(RequetesBreakoutCarto2027.CONCESSIONS,
                    (rs, i) -> new LigneConcession(rs.getString("cle"), rs.getString("pre_zd_code"), rs.getString("ilot_numero"),
                            entier(rs, "numero"), rs.getInt("type"), rs.getDouble("latitude"), rs.getDouble("longitude"),
                            entier(rs, "precision_gps"), entier(rs, "forme"), entier(rs, "etages"), entier(rs, "occupation"),
                            rs.getString("usage_local"), entier(rs, "nb_locaux"), entier(rs, "nb_menages"), entier(rs, "nb_personnes"),
                            rs.getString("agent_login"), rs.getString("chef_login"),
                            rs.getTimestamp("date_releve") == null ? null : rs.getTimestamp("date_releve").toInstant()), preZdCode));
        } catch (Exception e) {
            situationBreakout = SituationSource.depuis(e);
            log.warn("Concessions (breakout UD/LOC) indisponibles ({}) : {}", situationBreakout.etat(), e.getMessage());
            return Optional.empty();
        }
    }

    private static Integer entier(ResultSet rs, String colonne) {
        try { int v = rs.getInt(colonne); return rs.wasNull() ? null : v; } catch (SQLException e) { return null; }
    }

    private static long optionnel(ResultSet rs, String colonne) {
        try { return rs.getLong(colonne); } catch (SQLException e) { return 0; }
    }

    /** Appareils par login : identifiant d'appareil CSPro (colonne device), première et dernière synchro, nombre de synchros. */
    @Override public List<mg.instat.rgph4.application.dto.LigneAppareil> appareils() {
        List<mg.instat.rgph4.application.dto.LigneAppareil> res = new ArrayList<>();
        if (metadonnees == null) return res;
        try {
            metadonnees.query("SELECT LOWER(username), device, MIN(created_time), MAX(created_time), COUNT(*) FROM cspro_sync_history "
                            + "WHERE username IS NOT NULL GROUP BY LOWER(username), device ORDER BY 1, 4 DESC",
                    rs -> { res.add(new mg.instat.rgph4.application.dto.LigneAppareil(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant(), rs.getLong(5))); });
            situationSynchros = SituationSource.DISPONIBLE;
        } catch (Exception e) {
            situationSynchros = SituationSource.depuis(e);
            log.warn("Historique des appareils CSWeb indisponible ({}) : {}", situationSynchros.etat(), e.getMessage());
        }
        return res;
    }

    /** Dernière synchronisation CSWeb par login (en minuscules). */
    @Override public Map<String, Instant> dernieresSynchros() {
        Map<String, Instant> res = new HashMap<>();
        if (metadonnees == null) return res;
        try {
            metadonnees.query("SELECT LOWER(username), MAX(created_time) FROM cspro_sync_history WHERE username IS NOT NULL GROUP BY LOWER(username)",
                    rs -> { res.put(rs.getString(1), rs.getTimestamp(2).toInstant()); });
            situationSynchros = SituationSource.DISPONIBLE;
        } catch (Exception e) {
            situationSynchros = SituationSource.depuis(e);
            log.warn("Historique de synchronisation CSWeb indisponible ({}) : {}", situationSynchros.etat(), e.getMessage());
        }
        return res;
    }
}
