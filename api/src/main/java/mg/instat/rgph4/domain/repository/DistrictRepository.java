package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.District;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface DistrictRepository extends JpaRepository<District, String> {
    List<District> findByRegionCodeOrderByNom(String regionCode);
}
