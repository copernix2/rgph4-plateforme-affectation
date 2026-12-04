package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Signalement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface SignalementRepository extends JpaRepository<Signalement, Long> {
    List<Signalement> findAllByOrderByCreeLeDesc();
    List<Signalement> findByEquipeIdOrderByCreeLeDesc(Long equipeId);
    List<Signalement> findByCommuneCodeInOrderByCreeLeDesc(Collection<String> communes);
    long countByStatut(Signalement.Statut statut);

    /** Signalements ouverts (à traiter, en cours) par commune : [communeCode, nb]. */
    @Query("select s.communeCode, count(s) from Signalement s where s.statut in ('A_TRAITER','EN_COURS') and s.communeCode is not null group by s.communeCode")
    List<Object[]> compterOuvertsParCommune();
}
