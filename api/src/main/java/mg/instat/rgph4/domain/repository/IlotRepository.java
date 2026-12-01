package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Ilot;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IlotRepository extends JpaRepository<Ilot, Long> {
    List<Ilot> findByPreZdCodeOrderByNumero(String preZdCode);
    List<Ilot> findByPreZdCodeIn(Collection<String> codes);
    List<Ilot> findByAgentId(Long agentId);
    Optional<Ilot> findByPreZdCodeAndNumero(String preZdCode, String numero);
}
