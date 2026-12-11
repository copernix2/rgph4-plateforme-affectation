package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.EtatDepot;
import mg.instat.rgph4.domain.entity.ManifesteEquipe;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;

public interface ManifesteEquipeRepository extends JpaRepository<ManifesteEquipe, Long> {
    List<ManifesteEquipe> findByEtatInOrderByDemandeLe(Collection<EtatDepot> etats);
    long countByEtat(EtatDepot etat);
}
