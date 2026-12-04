package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Localite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface LocaliteRepository extends JpaRepository<Localite, Long> {
    List<Localite> findByPreZdCodeOrderByOrdreAscNomAsc(String preZdCode);
    List<Localite> findByPreZdCodeInOrderByPreZdCodeAscOrdreAscNomAsc(Collection<String> preZdCodes);
    void deleteByPreZdCode(String preZdCode);
    @Query("select l.preZdCode, count(l) from Localite l group by l.preZdCode")
    List<Object[]> compterParPreZd();
}
