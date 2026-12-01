package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.StatutPreZd;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PreZdRepository extends JpaRepository<PreZd, String> {
    List<PreZd> findByCommuneCodeOrderByCode(String communeCode);
    List<PreZd> findByEquipeIdOrderByCode(Long equipeId);
    List<PreZd> findByStatutOrderByCode(StatutPreZd statut);
    List<PreZd> findAllByOrderByCode();
    long countByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
}
