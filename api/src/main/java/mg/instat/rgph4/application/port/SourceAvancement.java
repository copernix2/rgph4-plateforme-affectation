package mg.instat.rgph4.application.port;

import mg.instat.rgph4.application.dto.LigneBreakout;
import mg.instat.rgph4.application.dto.LigneAppareil;
import mg.instat.rgph4.application.dto.LigneJour;
import mg.instat.rgph4.application.dto.SituationSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Données terrain lues dans CSWeb (breakout et historique de synchronisation) ; toutes facultatives, l'implémentation JDBC est dans l'infrastructure. */
public interface SourceAvancement {
    /** Lignes de la vue d'avancement, ou vide si la base n'est pas branchée, si la vue manque ou si la base est injoignable. */
    Optional<List<LigneBreakout>> avancementIlots();
    /** Volumes par jour et par pré-ZD (rythme et date de fin projetée), ou vide si la vue n'existe pas. */
    Optional<List<LigneJour>> avancementParJour();
    /** Dernière synchronisation CSWeb par login (en minuscules) ; vide si l'historique n'est pas branché. */
    Map<String, Instant> dernieresSynchros();
    /** Appareils vus par login dans l'historique de synchronisation CSWeb (sprint G7) ; vide si l'historique n'est pas branché. */
    default List<LigneAppareil> appareils() { return List.of(); }
    boolean breakoutConfigure();
    SituationSource situationBreakout();
    SituationSource situationSynchros();
}
