package mg.instat.rgph4.infrastructure.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import mg.instat.rgph4.application.dto.SituationSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sources de reporting en lecture seule, toutes deux facultatives (comme la base de reporting de Nujum) :
 *  - base de breakout CSWeb (PostgreSQL) : vue v_avancement_ilot(pre_zd_code, ilot_numero, agent_login, structures, menages, derniere_maj
 *    [, structures_sans_gps, structures_hors_pre_zd, doublons]) et, facultativement, vue v_avancement_jour(pre_zd_code, jour, structures, menages)
 *  - base de métadonnées CSWeb (MySQL)  : cspro_sync_history, pour la dernière synchronisation de chaque compte.
 * Volontairement hors du contexte des DataSource Spring pour ne pas perturber la base principale.
 */
@Slf4j
@Component
public class SourcesReporting {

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

    /** Une ligne par (pré-ZD, îlot, agent). Les trois derniers compteurs sont facultatifs dans la vue (0 s'ils sont absents). */
    public record LigneBreakout(String preZd, String ilot, String agent, long structures, long menages, Instant derniereMaj,
                                long sansGps, long horsPreZd, long doublons) {}

    /** Ménages et structures enregistrés un jour donné dans une pré-ZD (vue facultative v_avancement_jour). */
    public record LigneJour(String preZd, LocalDate jour, long structures, long menages) {}

    /** Lignes de la vue d'avancement, ou vide si la vue n'existe pas encore ou si la base est injoignable. */
    public Optional<List<LigneBreakout>> avancementIlots() {
        if (breakout == null) return Optional.empty();
        try {
            situationBreakout = SituationSource.DISPONIBLE;
            return Optional.of(breakout.query("SELECT * FROM v_avancement_ilot", (rs, i) -> new LigneBreakout(
                    rs.getString("pre_zd_code"), rs.getString("ilot_numero"), rs.getString("agent_login"),
                    rs.getLong("structures"), rs.getLong("menages"),
                    rs.getTimestamp("derniere_maj") == null ? null : rs.getTimestamp("derniere_maj").toInstant(),
                    optionnel(rs, "structures_sans_gps"), optionnel(rs, "structures_hors_pre_zd"), optionnel(rs, "doublons"))));
        } catch (Exception e) {
            situationBreakout = SituationSource.depuis(e);
            log.warn("Vue v_avancement_ilot indisponible ({}) : {}", situationBreakout.etat(), e.getMessage());
            return Optional.empty();
        }
    }

    /** Volumes par jour et par pré-ZD (pour le rythme et la date de fin projetée), ou vide si la vue n'existe pas. */
    public Optional<List<LigneJour>> avancementParJour() {
        if (breakout == null) return Optional.empty();
        try {
            return Optional.of(breakout.query("SELECT pre_zd_code, jour, structures, menages FROM v_avancement_jour",
                    (rs, i) -> new LigneJour(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getLong(3), rs.getLong(4))));
        } catch (Exception e) {
            log.debug("Vue v_avancement_jour indisponible : {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Une concession (unité de dénombrement) de la vue v_concessions (contrat documenté dans docs/DEPLOIEMENT.md) :
     * pre_zd_code, ilot_numero, numero, type (1 bâtiment, 2 infrastructure hors structure, 3 site sans-abri, 4 point à supprimer),
     * latitude, longitude, precision_gps, forme, etages, occupation, usage_local, nb_locaux, nb_menages, nb_personnes,
     * agent_login, chef_login, date_releve, cle.
     */
    public record LigneConcession(String cle, String preZd, String ilot, Integer numero, int type, double latitude, double longitude,
                                  Integer precisionGps, Integer forme, Integer etages, Integer occupation, String usageLocal,
                                  Integer nbLocaux, Integer nbMenages, Integer nbPersonnes, String agentLogin, String chefLogin,
                                  Instant dateReleve) {}

    public boolean breakoutConfigure() { return breakout != null; }

    /** État de la base de breakout tel que constaté à la dernière lecture. */
    public SituationSource situationBreakout() { return breakout == null ? SituationSource.NON_CONFIGUREE : situationBreakout; }

    /** État de l'historique de synchronisation CSWeb (base de métadonnées) tel que constaté à la dernière lecture. */
    public SituationSource situationSynchros() { return metadonnees == null ? SituationSource.NON_CONFIGUREE : situationSynchros; }

    /** Concessions d'une pré-ZD, ou vide si la base de breakout n'est pas branchée ou si la vue v_concessions manque. */
    public Optional<List<LigneConcession>> concessions(String preZdCode) {
        if (breakout == null) return Optional.empty();
        try {
            return Optional.of(breakout.query("SELECT * FROM v_concessions WHERE pre_zd_code = ? ORDER BY ilot_numero, numero",
                    (rs, i) -> new LigneConcession(rs.getString("cle"), rs.getString("pre_zd_code"), rs.getString("ilot_numero"),
                            entier(rs, "numero"), rs.getInt("type"), rs.getDouble("latitude"), rs.getDouble("longitude"),
                            entier(rs, "precision_gps"), entier(rs, "forme"), entier(rs, "etages"), entier(rs, "occupation"),
                            rs.getString("usage_local"), entier(rs, "nb_locaux"), entier(rs, "nb_menages"), entier(rs, "nb_personnes"),
                            rs.getString("agent_login"), rs.getString("chef_login"),
                            rs.getTimestamp("date_releve") == null ? null : rs.getTimestamp("date_releve").toInstant()), preZdCode));
        } catch (Exception e) {
            situationBreakout = SituationSource.depuis(e);
            log.warn("Vue v_concessions indisponible ({}) : {}", situationBreakout.etat(), e.getMessage());
            return Optional.empty();
        }
    }

    private static Integer entier(ResultSet rs, String colonne) {
        try { int v = rs.getInt(colonne); return rs.wasNull() ? null : v; } catch (SQLException e) { return null; }
    }

    private static long optionnel(ResultSet rs, String colonne) {
        try { return rs.getLong(colonne); } catch (SQLException e) { return 0; }
    }

    /** Dernière synchronisation CSWeb par login (en minuscules). */
    public Map<String, Instant> dernieresSynchros() {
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
