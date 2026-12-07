package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceDecoupage;
import mg.instat.rgph4.domain.entity.StatutDecoupage;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Découpage en ZD")
@RestController
@RequestMapping("/api/decoupages")
@RequiredArgsConstructor
public class ControleurDecoupages {

    private final ServiceDecoupage service;

    @GetMapping
    public List<Vues.DecoupageVue> lister(@RequestParam(required = false) StatutDecoupage statut,
                                          @RequestParam(required = false) String commune) {
        return service.lister(statut, commune);
    }

    @PostMapping
    @PreAuthorize("hasRole('CHEF_EQUIPE')")
    public Vues.DecoupageVue soumettre(@Valid @RequestBody Requetes.SoumettreDecoupage r) { return service.soumettre(r); }

    @PostMapping("/{id}/valider")
    @PreAuthorize("hasAnyRole('SUPERVISEUR_NATIONAL','CONTROLEUR')")
    public Vues.DecoupageVue valider(@PathVariable Long id) { return service.valider(id); }

    @PostMapping("/{id}/rejeter")
    @PreAuthorize("hasAnyRole('SUPERVISEUR_NATIONAL','CONTROLEUR')")
    public Vues.DecoupageVue rejeter(@PathVariable Long id, @Valid @RequestBody Requetes.Rejet r) { return service.rejeter(id, r.motif()); }
}
