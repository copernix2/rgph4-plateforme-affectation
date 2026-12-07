package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Decoupage;
import mg.instat.rgph4.domain.entity.StatutDecoupage;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface DecoupageRepository extends JpaRepository<Decoupage, Long> {
    /* Les ZD sont chargées paresseusement ; ces lecteurs les joignent en une requête. */
    @EntityGraph(attributePaths = "zds") List<Decoupage> findByStatutOrderBySoumisLe(StatutDecoupage statut);
    @EntityGraph(attributePaths = "zds") List<Decoupage> findAllByOrderBySoumisLeDesc();
    @EntityGraph(attributePaths = "zds") @Override Optional<Decoupage> findById(Long id);
    long countByStatut(StatutDecoupage statut);

    @EntityGraph(attributePaths = "zds") List<Decoupage> findByEquipeIdAndCommuneCodeOrderByVersionDesc(Long equipeId, String communeCode);
    @EntityGraph(attributePaths = "zds") List<Decoupage> findByCommuneCodeOrderByVersionDesc(String communeCode);
    @EntityGraph(attributePaths = "zds") List<Decoupage> findByEquipeIdOrderByCommuneCodeAscVersionDesc(Long equipeId);

    @Query("select coalesce(max(d.version), 0) from Decoupage d where d.equipeId = :equipeId and d.communeCode = :commune")
    int derniereVersion(Long equipeId, String commune);
}
