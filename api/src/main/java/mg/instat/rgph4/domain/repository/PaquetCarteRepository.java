package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.PaquetCarte;
import mg.instat.rgph4.domain.entity.StatutPaquet;
import mg.instat.rgph4.domain.entity.TypePaquet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;

public interface PaquetCarteRepository extends JpaRepository<PaquetCarte, Long> {
    boolean existsByNomFichier(String nomFichier);
    List<PaquetCarte> findAllByOrderByCreeLeDesc();
    List<PaquetCarte> findByCommuneCodeOrderByCreeLeDesc(String communeCode);
    List<PaquetCarte> findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet type, String commune, String preZd, StatutPaquet statut);
    List<PaquetCarte> findByTypeAndCommuneCodeAndStatut(TypePaquet type, String commune, StatutPaquet statut);
    List<PaquetCarte> findByStatutAndCommuneCodeIn(StatutPaquet statut, Collection<String> communes);

    @Query("select coalesce(max(p.version), 0) from PaquetCarte p where p.type = :type and p.communeCode = :commune "
            + "and ((:preZd is null and p.preZdCode is null) or p.preZdCode = :preZd)")
    int derniereVersion(TypePaquet type, String commune, String preZd);
}
