package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.VisiteControle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VisiteControleRepository extends JpaRepository<VisiteControle, Long> {
    List<VisiteControle> findByEquipeIdOrderByDateVisiteDescIdDesc(Long equipeId);
    List<VisiteControle> findAllByOrderByDateVisiteDescIdDesc();
}
