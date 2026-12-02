package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.service.ServiceEtatSysteme;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Système")
@RestController
@RequestMapping("/api/systeme")
@RequiredArgsConstructor
public class ControleurSysteme {

    private final ServiceEtatSysteme etat;

    /** Branchements actifs (CSWeb, breakout) : tout utilisateur connecté, pour le bandeau d'avertissement de l'interface. */
    @GetMapping("/etat")
    public ServiceEtatSysteme.Etat etat() { return etat.etat(); }
}
