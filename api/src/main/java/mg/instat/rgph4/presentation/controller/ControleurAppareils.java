package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceAppareils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Appareils et versions des tablettes (sprint G7), d'après l'historique de synchronisation CSWeb. */
@Tag(name = "Appareils")
@RestController
@RequestMapping("/api/appareils")
@RequiredArgsConstructor
public class ControleurAppareils {

    private final ServiceAppareils service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR')")
    public Vues.TableauAppareils tableau() { return service.tableau(); }
}
