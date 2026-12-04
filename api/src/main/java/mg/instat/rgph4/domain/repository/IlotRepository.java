package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Ilot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IlotRepository extends JpaRepository<Ilot, Long> {
    List<Ilot> findByPreZdCodeOrderByNumero(String preZdCode);
    List<Ilot> findByPreZdCodeIn(Collection<String> codes);
    List<Ilot> findByAgentId(Long agentId);
    Optional<Ilot> findByPreZdCodeAndNumero(String preZdCode, String numero);
    long countByStatut(mg.instat.rgph4.domain.entity.StatutIlot statut);

    /** Par pré-ZD : [code, nombre d'îlots, îlots avec limite GeoJSON]. */
    @Query("select i.preZdCode, count(i), sum(case when i.avecGeometrie = true then 1 else 0 end) from Ilot i group by i.preZdCode")
    List<Object[]> compterParPreZd();

    /** Par pré-ZD : [code, nombre d'îlots, îlots affectés à un agent, îlots terminés] (agrégat SQL, sans charger les îlots). */
    @Query("select i.preZdCode, count(i), sum(case when i.agentId is not null then 1 else 0 end), "
            + "sum(case when i.statut = mg.instat.rgph4.domain.entity.StatutIlot.TERMINE then 1 else 0 end) from Ilot i group by i.preZdCode")
    List<Object[]> compterStatutsParPreZd();

    /** Par agent : [agentId, nombre d'îlots, îlots terminés, première affectation]. */
    @Query("select i.agentId, count(i), sum(case when i.statut = mg.instat.rgph4.domain.entity.StatutIlot.TERMINE then 1 else 0 end), min(i.affecteLe) "
            + "from Ilot i where i.agentId is not null group by i.agentId")
    List<Object[]> compterParAgent();

    /** Îlots terminés des pré-ZD données (seuls îlots dont le détail sert aux contrôles). */
    @Query("select i from Ilot i where i.statut = mg.instat.rgph4.domain.entity.StatutIlot.TERMINE")
    List<Ilot> termines();

    /** Retire les lots d'îlots des pré-ZD données (changement d'équipe) en une requête. */
    @Modifying(flushAutomatically = true)
    @Query("update Ilot i set i.agentId = null, i.affecteLe = null, i.affectePar = null where i.preZdCode in :codes and i.agentId is not null")
    int desaffecterParPreZd(Collection<String> codes);
}
