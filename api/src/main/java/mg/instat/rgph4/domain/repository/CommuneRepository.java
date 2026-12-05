package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Commune;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface CommuneRepository extends JpaRepository<Commune, String> {
    List<Commune> findByDistrictCodeOrderByNom(String districtCode);

    @Query("select c from Commune c, District d where c.districtCode = d.code and d.regionCode = :region order by c.nom")
    List<Commune> findByRegion(String region);
}
