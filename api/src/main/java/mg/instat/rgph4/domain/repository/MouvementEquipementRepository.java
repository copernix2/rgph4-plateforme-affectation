package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.MouvementEquipement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MouvementEquipementRepository extends JpaRepository<MouvementEquipement, Long> {
    List<MouvementEquipement> findByEquipementIdOrderByFaitLeDescIdDesc(Long equipementId);
}
