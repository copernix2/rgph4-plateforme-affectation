package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.StatutPreZd;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;

public interface PreZdRepository extends JpaRepository<PreZd, String> {
    List<PreZd> findByCommuneCodeOrderByCode(String communeCode);
    List<PreZd> findByCommuneCodeInOrderByCode(Collection<String> communeCodes);
    List<PreZd> findByEquipeIdOrderByCode(Long equipeId);
    List<PreZd> findByStatutOrderByCode(StatutPreZd statut);
    List<PreZd> findAllByOrderByCode();
    long countByCommuneCodeAndEquipeId(String communeCode, Long equipeId);
    long countByEquipeIdIsNotNull();
    long countByStatut(StatutPreZd statut);

    /** Pré-ZD qui ont une limite en base (envoyée dans REF_PREZD, enregistrement RP_LIM, depuis le 14/12/2026). */
    @org.springframework.data.jpa.repository.Query(value = "SELECT code FROM pre_zd WHERE geom IS NOT NULL", nativeQuery = true)
    java.util.List<String> codesAvecLimite();

    /** [code, limite de la pré-ZD mise à jour le, dernière mise à jour d'une limite d'îlot] (déclencheurs V30). */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT p.code, p.limite_maj_le, (SELECT max(i.limite_maj_le) FROM ilots i WHERE i.pre_zd_code = p.code)
            FROM pre_zd p WHERE p.code = ANY (CAST(:codes AS text[]))""", nativeQuery = true)
    java.util.List<Object[]> datesDesLimites(@org.springframework.data.repository.query.Param("codes") String[] codes);

    /**
     * Limites trop détaillées pour la tablette (plafond de 2 000 sommets après simplification à ~1 m, 14/12/2026) :
     * [code pré-ZD, numéro d'îlot ou null pour la limite de la pré-ZD, nombre de sommets].
     */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT code, CAST(NULL AS varchar), n FROM (SELECT code, ST_NPoints(ST_SimplifyPreserveTopology(geom, 0.00001)) AS n FROM pre_zd
              WHERE geom IS NOT NULL AND ST_NPoints(geom) > 2000) a WHERE n > 2000
            UNION ALL
            SELECT pre_zd_code, numero, n FROM (SELECT pre_zd_code, numero, ST_NPoints(ST_SimplifyPreserveTopology(geom, 0.00001)) AS n FROM ilots
              WHERE geom IS NOT NULL AND ST_NPoints(geom) > 2000) b WHERE n > 2000""", nativeQuery = true)
    java.util.List<Object[]> limitesTropDetaillees();
}
