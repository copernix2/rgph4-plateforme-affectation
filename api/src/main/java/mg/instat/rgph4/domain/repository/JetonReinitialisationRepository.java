package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.JetonReinitialisation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

public interface JetonReinitialisationRepository extends JpaRepository<JetonReinitialisation, Long> {
    Optional<JetonReinitialisation> findByJetonHash(String jetonHash);
    @Modifying(flushAutomatically = true)
    @Query("update JetonReinitialisation j set j.utiliseLe = :maintenant where j.utilisateurId = :id and j.utiliseLe is null")
    int invaliderTous(Long id, Instant maintenant);
}
