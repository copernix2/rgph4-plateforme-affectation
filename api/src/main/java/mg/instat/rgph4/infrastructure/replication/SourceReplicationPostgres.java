package mg.instat.rgph4.infrastructure.replication;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.EtatReplication;
import mg.instat.rgph4.application.port.SourceReplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** pg_is_in_recovery() et pg_stat_replication sur la base principale de la plateforme (droits : rôle applicatif, vue publique). */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceReplicationPostgres implements SourceReplication {

    private final JdbcTemplate jdbc;

    @Override
    public Optional<EtatReplication> etat() {
        try {
            Boolean secours = jdbc.queryForObject("select pg_is_in_recovery()", Boolean.class);
            if (Boolean.TRUE.equals(secours)) return Optional.of(new EtatReplication(false, List.of()));
            List<EtatReplication.Secondaire> s = jdbc.query(
                    "select coalesce(host(client_addr), application_name) as adresse, state, "
                    + "pg_wal_lsn_diff(pg_current_wal_lsn(), replay_lsn) as retard, extract(epoch from replay_lag) as secondes "
                    + "from pg_stat_replication order by 1",
                    (rs, i) -> new EtatReplication.Secondaire(rs.getString("adresse"), rs.getString("state"),
                            rs.getObject("retard") == null ? null : rs.getLong("retard"), rs.getObject("secondes") == null ? null : rs.getDouble("secondes")));
            return Optional.of(new EtatReplication(true, s));
        } catch (Exception e) {
            log.warn("État de la réplication illisible : {}", e.getMessage());
            return Optional.empty();
        }
    }
}
