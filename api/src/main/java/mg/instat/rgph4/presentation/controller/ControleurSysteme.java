package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.service.ServiceDepotCsweb;
import mg.instat.rgph4.application.service.ServiceEtatSysteme;
import mg.instat.rgph4.application.service.ServiceJournal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "Système")
@RestController
@RequestMapping("/api/systeme")
@RequiredArgsConstructor
public class ControleurSysteme {

    private final ServiceEtatSysteme etat;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;

    /** Branchements actifs (CSWeb, breakout) et dépôts en attente : tout utilisateur connecté, pour le bandeau de l'interface. */
    @GetMapping("/etat")
    public ServiceEtatSysteme.Etat etat() { return etat.etat(); }

    /** Rejoue tout de suite les dépôts CSWeb en attente ou en échec (paquets publiés, manifestes d'équipe). */
    @PostMapping("/depots/relancer")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public ServiceDepotCsweb.Bilan relancer() {
        ServiceDepotCsweb.Bilan b = depot.traiter();
        journal.tracer("DEPOTS_CSWEB_RELANCES", "SYSTEME", null, Map.of("paquets", b.paquetsDeposes(), "manifestes", b.manifestesDeposes(), "echecs", b.echecs(), "enAttente", b.enAttente()));
        return b;
    }
}
