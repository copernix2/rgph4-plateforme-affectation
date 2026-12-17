package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.EvaluationQcm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EvaluationQcmRepository extends JpaRepository<EvaluationQcm, Long> {
    List<EvaluationQcm> findBySupprimeeFalseOrderByEquipeAscNomAsc();
    List<EvaluationQcm> findByAgentIdInAndSupprimeeFalse(java.util.Collection<Long> agentIds);
}
