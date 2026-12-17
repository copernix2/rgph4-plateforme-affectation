package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.AgentTerrain;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AgentTerrainRepository extends JpaRepository<AgentTerrain, Long> {
    List<AgentTerrain> findAllByOrderByNomAscPrenomAsc();
    Optional<AgentTerrain> findByUtilisateurId(Long utilisateurId);
    Optional<AgentTerrain> findByMatriculeIgnoreCase(String matricule);
    List<AgentTerrain> findByMatriculeIsNotNull();
    List<AgentTerrain> findByUtilisateurIdIn(Collection<Long> utilisateurIds);
}
