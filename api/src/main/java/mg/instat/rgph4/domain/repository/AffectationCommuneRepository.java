package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.AffectationCommune;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AffectationCommuneRepository extends JpaRepository<AffectationCommune, Long> {
    List<AffectationCommune> findByEquipeId(Long equipeId);
    List<AffectationCommune> findByCommuneCode(String communeCode);
    List<AffectationCommune> findByCommuneCodeIn(Collection<String> communeCodes);
    Optional<AffectationCommune> findByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
    boolean existsByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
    long countByEquipeId(Long equipeId);

    /** Codes des communes ayant au moins une équipe. */
    @Query("select distinct a.communeCode from AffectationCommune a")
    List<String> communesAffectees();

    @Query("select count(distinct a.communeCode) from AffectationCommune a")
    long compterCommunesAffectees();
}
