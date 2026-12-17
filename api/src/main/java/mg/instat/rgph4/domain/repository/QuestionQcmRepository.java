package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.QuestionQcm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionQcmRepository extends JpaRepository<QuestionQcm, Integer> {
    List<QuestionQcm> findAllByOrderByNumero();
}
