package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Decoupage;
import mg.instat.rgph4.domain.entity.StatutDecoupage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface DecoupageRepository extends JpaRepository<Decoupage, Long> {
    List<Decoupage> findByPreZdCodeOrderByVersionDesc(String preZdCode);
    List<Decoupage> findByStatutOrderBySoumisLe(StatutDecoupage statut);
    List<Decoupage> findAllByOrderBySoumisLeDesc();

    @Query("select coalesce(max(d.version), 0) from Decoupage d where d.preZdCode = :preZd")
    int derniereVersion(String preZd);
}
