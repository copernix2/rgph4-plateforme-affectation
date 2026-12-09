package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceParametres;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Réglages de la plateforme : lus par tout utilisateur connecté, modifiés par l'administrateur seul. */
@Tag(name = "Paramètres")
@RestController
@RequestMapping("/api/parametres")
@RequiredArgsConstructor
public class ControleurParametres {

    private final ServiceParametres service;

    @GetMapping
    public Vues.Parametres lire() { return service.lire(); }

    @PutMapping("/phase-par-defaut")
    @PreAuthorize("hasRole('ADMIN')")
    public Vues.Parametres changerPhaseParDefaut(@Valid @RequestBody Requetes.PhaseParDefaut r) { return service.changerPhaseParDefaut(r.phase()); }

    @PutMapping("/carte-commune-fusion")
    @PreAuthorize("hasRole('ADMIN')")
    public Vues.Parametres changerCarteCommuneFusion(@Valid @RequestBody Requetes.CarteCommuneFusion r) { return service.changerCarteCommuneFusion(r.mode()); }
}
