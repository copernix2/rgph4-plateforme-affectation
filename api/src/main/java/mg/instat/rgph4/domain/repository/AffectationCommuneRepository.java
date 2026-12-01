package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.AffectationCommune;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AffectationCommuneRepository extends JpaRepository<AffectationCommune, Long> {
    List<AffectationCommune> findByEquipeId(Long equipeId);
    List<AffectationCommune> findByCommuneCode(String communeCode);
    Optional<AffectationCommune> findByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
    boolean existsByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
}
