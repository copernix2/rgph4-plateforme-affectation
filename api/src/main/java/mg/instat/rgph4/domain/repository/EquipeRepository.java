package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Equipe;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface EquipeRepository extends JpaRepository<Equipe, Long> {
    Optional<Equipe> findByCode(String code);
    Optional<Equipe> findByPhaseAndCode(int phase, String code);
    List<Equipe> findByPhaseOrderByCode(int phase);
    List<Equipe> findByRegionCodeOrderByCode(String regionCode);
    List<Equipe> findAllByOrderByCode();
    List<Equipe> findByDistrictCodeOrderByCode(String districtCode);
}
