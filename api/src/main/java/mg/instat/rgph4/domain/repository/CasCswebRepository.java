package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.CasCsweb;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CasCswebRepository extends JpaRepository<CasCsweb, Long> {
    List<CasCsweb> findByEquipeIdOrderByDictionnaireAscCleAsc(Long equipeId);
    java.util.Optional<CasCsweb> findByDictionnaireAndCle(String dictionnaire, String cle);
    List<CasCsweb> findByDictionnaireIn(java.util.Collection<String> dictionnaires);
    @Query("select c from CasCsweb c where c.envoyeVersion < c.version order by c.dictionnaire, c.cle")
    List<CasCsweb> aEnvoyer();
    @Query("select count(c) from CasCsweb c where c.envoyeVersion < c.version")
    long compterAEnvoyer();
    @Query("select count(c) from CasCsweb c where c.envoyeVersion < c.version and c.erreur is not null")
    long compterEnEchec();
    @Query("select c from CasCsweb c where c.envoyeVersion < c.version and c.erreur is not null order by c.modifieLe desc")
    List<CasCsweb> enEchec();
}
