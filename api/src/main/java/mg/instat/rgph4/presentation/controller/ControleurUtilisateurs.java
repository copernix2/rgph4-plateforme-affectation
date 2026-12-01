package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceUtilisateur;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Comptes")
@RestController
@RequestMapping("/api/utilisateurs")
@RequiredArgsConstructor
public class ControleurUtilisateurs {

    private final ServiceUtilisateur service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','CHEF_EQUIPE')")
    public List<Vues.UtilisateurVue> lister(@RequestParam(required = false) Long equipeId) { return service.lister(equipeId); }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Vues.UtilisateurVue creer(@Valid @RequestBody Requetes.CreerUtilisateur r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Vues.UtilisateurVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.ModifierUtilisateur r) { return service.modifier(id, r); }

    @PostMapping("/{id}/mot-de-passe")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Vues.UtilisateurVue reinitialiser(@PathVariable Long id, @Valid @RequestBody Requetes.ReinitialiserMotDePasse r) {
        return service.reinitialiserMotDePasse(id, r.motDePasse());
    }
}
