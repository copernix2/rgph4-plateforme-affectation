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

    /**
     * Suivi des limites par pré-ZD (14/12/2026) : [pré-ZD, version REF_PREZD, version envoyée, envoyé le, erreur,
     * cas ILOT, ILOT en attente, ILOT en erreur, ILOT repris par la tablette, dernier envoi ILOT].
     */
    @Query(value = """
            SELECT p.code,
                   r.version, r.envoye_version, r.envoye_le, r.erreur,
                   count(i.id), count(i.id) FILTER (WHERE i.envoye_version < i.version AND i.erreur IS NULL),
                   count(i.id) FILTER (WHERE i.envoye_version < i.version AND i.erreur IS NOT NULL),
                   count(i.id) FILTER (WHERE i.repris_par_tablette), max(i.envoye_le)
            FROM unnest(CAST(:codes AS text[])) AS p(code)
            LEFT JOIN cas_csweb r ON r.pre_zd_code = p.code AND r.dictionnaire = 'REF_PREZD_DICT' AND r.actif AND NOT r.supprime
            LEFT JOIN cas_csweb i ON i.pre_zd_code = p.code AND i.dictionnaire = 'ILOT_DICT' AND i.actif AND NOT i.supprime
            GROUP BY p.code, r.version, r.envoye_version, r.envoye_le, r.erreur""", nativeQuery = true)
    List<Object[]> suiviLimites(@org.springframework.data.repository.query.Param("codes") String[] codes);
}
