package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceEquipe;
import mg.instat.rgph4.application.service.ServiceManifeste;
import mg.instat.rgph4.application.service.ServicePerimetre;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "Équipes")
@RestController
@RequestMapping("/api/equipes")
@RequiredArgsConstructor
public class ControleurEquipes {

    private final ServiceEquipe service;
    private final ServiceManifeste manifeste;
    private final mg.instat.rgph4.application.service.ServiceDepotCsweb depot;
    private final ServicePerimetre perimetre;

    @GetMapping
    public List<Vues.EquipeVue> lister() { return service.lister(); }

    @GetMapping("/{id}")
    public Vues.EquipeVue lire(@PathVariable Long id) { return service.lire(id); }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Vues.EquipeVue creer(@Valid @RequestBody Requetes.Equipe r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Vues.EquipeVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.Equipe r) { return service.modifier(id, r); }

    /** Manifeste tel que l'application CSPro du chef le lit dans CSWeb. */
    @GetMapping("/{id}/manifeste")
    public Map<String, Object> manifeste(@PathVariable Long id) {
        perimetre.equipeVisible(id);
        return manifeste.construire(id);
    }

    @PostMapping("/{id}/manifeste/publier")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Map<String, Object> republier(@PathVariable Long id) {
        depot.demanderManifestes(List.of(id));
        depot.traiter();
        return manifeste.construire(id);
    }
}
