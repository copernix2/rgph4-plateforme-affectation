package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.EtatDepot;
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
    List<PaquetCarte> findByStatut(StatutPaquet statut);
    List<PaquetCarte> findByCommuneCodeOrderByCreeLeDesc(String communeCode);
    List<PaquetCarte> findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet type, String commune, String preZd, StatutPaquet statut);
    List<PaquetCarte> findByTypeAndCommuneCodeAndStatut(TypePaquet type, String commune, StatutPaquet statut);
    List<PaquetCarte> findByStatutAndCommuneCodeIn(StatutPaquet statut, Collection<String> communes);
    List<PaquetCarte> findByStatutAndPreZdCodeIn(StatutPaquet statut, Collection<String> preZds);
    List<PaquetCarte> findByPreZdCodeOrderByCreeLeDesc(String preZdCode);
    List<PaquetCarte> findByStatutAndDepotCswebInOrderByPublieLe(StatutPaquet statut, Collection<EtatDepot> depots);
    long countByStatutAndDepotCsweb(StatutPaquet statut, EtatDepot depot);
    long countByStatut(StatutPaquet statut);

    /** Pré-ZD ayant au moins un paquet publié (carte ou limite). */
    @Query("select distinct p.preZdCode from PaquetCarte p where p.statut = :statut and p.preZdCode is not null")
    List<String> preZdAvecPaquet(StatutPaquet statut);
    List<PaquetCarte> findByTypeAndPreZdCodeAndIlotNumeroAndStatut(TypePaquet type, String preZd, String ilot, StatutPaquet statut);

    @Query("select coalesce(max(p.version), 0) from PaquetCarte p where p.type = :type and p.preZdCode = :preZd "
            + "and ((:ilot is null and p.ilotNumero is null) or p.ilotNumero = :ilot)")
    int derniereVersionPreZd(TypePaquet type, String preZd, String ilot);

    @Query("select coalesce(max(p.version), 0) from PaquetCarte p where p.type = :type and p.communeCode = :commune "
            + "and ((:preZd is null and p.preZdCode is null) or p.preZdCode = :preZd)")
    int derniereVersion(TypePaquet type, String commune, String preZd);
}
