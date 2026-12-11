package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.AlerteEnvoyee;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AlerteEnvoyeeRepository extends JpaRepository<AlerteEnvoyee, Long> {
    List<AlerteEnvoyee> findAllByOrderByEnvoyeLeDesc(Pageable page);
    boolean existsByCleAndEnvoyeLeAfter(String cle, Instant depuis);
}
