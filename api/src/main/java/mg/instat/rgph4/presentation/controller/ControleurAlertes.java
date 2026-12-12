package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.application.service.ServiceAlertesMetier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Alertes métier sortantes (sprint G6) : règles, historique des envois, vérification et test à la demande. */
@Tag(name = "Alertes")
@RestController
@RequestMapping("/api/alertes")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('alertes.lire')")
public class ControleurAlertes {

    private final ServiceAlertesMetier service;
    private final UtilisateurCourant courant;

    @GetMapping
    public List<Vues.AlerteVue> historique() { return service.historique(); }

    @GetMapping("/regles")
    public Vues.ReglesAlertes regles() { return service.regles(); }

    /** Applique les règles maintenant, sans attendre la période de rappel ni l'heure du résumé. */
    @PostMapping("/verifier")
    public Vues.BilanAlertes verifier() { return service.verifier(true); }

    @PostMapping("/tester")
    @PreAuthorize("hasAuthority('alertes.configurer')")
    public Vues.BilanAlertes tester() { return service.tester(courant.utilisateur().login()); }
}
