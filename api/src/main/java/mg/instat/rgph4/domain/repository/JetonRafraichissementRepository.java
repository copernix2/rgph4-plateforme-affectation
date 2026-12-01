package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.JetonRafraichissement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface JetonRafraichissementRepository extends JpaRepository<JetonRafraichissement, Long> {
    Optional<JetonRafraichissement> findByJetonHash(String hash);

    @Modifying
    @Query("update JetonRafraichissement j set j.revoque = true where j.utilisateurId = :id")
    void revoquerTous(Long id);
}
