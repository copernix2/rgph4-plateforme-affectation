package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceDroits;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Rôles et permissions (matrice des droits, modèle KATS PRAPS-2). */
@Tag(name = "Rôles et droits")
@RestController
@RequestMapping("/api/droits")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('droits.gerer')")
public class ControleurDroits {

    private final ServiceDroits service;

    @GetMapping
    public Vues.MatriceDroitsVue matrice() { return service.matrice(); }

    @PostMapping("/roles")
    public Vues.RoleVue creer(@Valid @RequestBody Requetes.CreerRole r) { return service.creer(r); }

    @PutMapping("/roles/{id}")
    public Vues.RoleVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.ModifierRole r) { return service.modifier(id, r); }

    @DeleteMapping("/roles/{id}")
    public void supprimer(@PathVariable Long id) { service.supprimer(id); }
}
