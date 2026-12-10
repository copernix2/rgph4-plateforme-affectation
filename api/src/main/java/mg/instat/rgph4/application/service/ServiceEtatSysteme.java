package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import org.springframework.stereotype.Service;

/** État des branchements de la plateforme, affiché dans l'interface pour qu'un déploiement incomplet ne passe pas inaperçu. */
@Service
@RequiredArgsConstructor
public class ServiceEtatSysteme {

    /** cswebActif : les dépôts (cartes, limites, comptes) sont bien poussés vers CSWeb ; sourceBreakout : données terrain réelles. */
    public record Etat(boolean cswebActif, boolean sourceBreakout, boolean demo, long depotsEnAttente, long depotsEnEchec, String derniereErreurDepot,
                       mg.instat.rgph4.application.dto.SituationSource breakout, mg.instat.rgph4.application.dto.SituationSource synchroCsweb,
                       mg.instat.rgph4.application.dto.EtatSauvegarde sauvegarde, java.util.List<mg.instat.rgph4.application.dto.Probleme> problemes,
                       mg.instat.rgph4.application.dto.EtatReplication replication, ServiceBreakout.Vue breakoutCsweb) {}

    private final PasserelleCsweb csweb;
    private final FournisseurConcessions concessions;
    private final ServiceDepotCsweb depot;
    private final ServiceSurveillance surveillance;
    private final ServiceBreakout breakout;

    public Etat etat() {
        var sit = concessions.situations();
        return new Etat(csweb.actif(), concessions.breakout(), concessions.demo(), depot.enAttente(), depot.enEchec(), depot.derniereErreur().orElse(null),
                sit.get("breakout"), sit.get("synchroCsweb"), surveillance.sauvegarde().orElse(null), surveillance.problemes(),
                surveillance.replication().orElse(null), breakout.vue());
    }
}
