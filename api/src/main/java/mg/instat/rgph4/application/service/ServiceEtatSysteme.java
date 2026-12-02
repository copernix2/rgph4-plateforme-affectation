package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.infrastructure.csweb.ClientCsweb;
import org.springframework.stereotype.Service;

/** État des branchements de la plateforme, affiché dans l'interface pour qu'un déploiement incomplet ne passe pas inaperçu. */
@Service
@RequiredArgsConstructor
public class ServiceEtatSysteme {

    /** cswebActif : les dépôts (cartes, limites, comptes) sont bien poussés vers CSWeb ; sourceBreakout : données terrain réelles. */
    public record Etat(boolean cswebActif, boolean sourceBreakout, boolean demo) {}

    private final ClientCsweb csweb;
    private final FournisseurConcessions concessions;

    public Etat etat() { return new Etat(csweb.actif(), concessions.breakout(), concessions.demo()); }
}
