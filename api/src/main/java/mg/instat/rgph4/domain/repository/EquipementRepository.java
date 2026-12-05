package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Equipement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EquipementRepository extends JpaRepository<Equipement, Long> {
    Optional<Equipement> findByNumeroSerieIgnoreCase(String numeroSerie);
    List<Equipement> findAllByOrderByTypeAscNumeroSerieAsc();
    List<Equipement> findByIdentifiantAppareilIgnoreCase(String identifiantAppareil);
    List<Equipement> findByAgentTerrainId(Long agentTerrainId);
}
