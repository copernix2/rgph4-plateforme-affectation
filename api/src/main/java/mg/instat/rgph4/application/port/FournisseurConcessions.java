package mg.instat.rgph4.application.port;

import mg.instat.rgph4.infrastructure.config.SourcesReporting.LigneConcession;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Port : d'où viennent les concessions relevées (base de breakout CSWeb, bâtis SIG importés, ou jeu de démonstration). */
public interface FournisseurConcessions {
    /** Concessions d'une pré-ZD, ou vide si aucune source n'est disponible. */
    Optional<List<LigneConcession>> concessions(String preZdCode);
    /** {structures, ménages} par pré-ZD pour les pré-ZD données, ou vide si aucune source. */
    Optional<Map<String, long[]>> volumes(java.util.Collection<String> preZdCodes);
    boolean demo();
    boolean breakout();
    /** Source retenue pour une pré-ZD : BREAKOUT (terrain), SIG (bâtis numérisés au bureau), DEMO ou AUCUNE. */
    String source(String preZdCode);
    /** État des sources de reporting : « breakout » (données terrain) et « synchroCsweb » (historique de synchronisation). */
    Map<String, mg.instat.rgph4.application.dto.SituationSource> situations();
}
