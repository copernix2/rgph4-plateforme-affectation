package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.StatutPreZd;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;

public interface PreZdRepository extends JpaRepository<PreZd, String> {
    List<PreZd> findByCommuneCodeOrderByCode(String communeCode);
    List<PreZd> findByCommuneCodeInOrderByCode(Collection<String> communeCodes);
    List<PreZd> findByEquipeIdOrderByCode(Long equipeId);
    List<PreZd> findByStatutOrderByCode(StatutPreZd statut);
    List<PreZd> findAllByOrderByCode();
    long countByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
    long countByEquipeIdIsNotNull();
    long countByStatut(StatutPreZd statut);
}
