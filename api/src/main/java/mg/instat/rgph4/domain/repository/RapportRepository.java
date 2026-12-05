package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Rapport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RapportRepository extends JpaRepository<Rapport, Long> {
    List<Rapport> findAllByOrderByGenereLeDesc();
}
