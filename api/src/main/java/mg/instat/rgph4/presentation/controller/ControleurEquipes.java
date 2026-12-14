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
    private final mg.instat.rgph4.application.service.ServiceCasCsweb serviceCas;
    private final mg.instat.rgph4.application.service.ServiceDepotCsweb depot;
    private final ServicePerimetre perimetre;

    @GetMapping
    public List<Vues.EquipeVue> lister() { return service.lister(); }

    @GetMapping("/{id}")
    public Vues.EquipeVue lire(@PathVariable Long id) { return service.lire(id); }

    /**
     * Compose une équipe : chef puis agents choisis dans le vivier ; renvoie les comptes de tablette (mots de passe montrés une fois).
     * L'administrateur partout ; un coordonnateur (equipes.composer) dans son territoire seulement.
     */
    @PostMapping
    @PreAuthorize("hasAnyAuthority('equipes.gerer', 'equipes.composer')")
    public Vues.EquipeComposee creer(@Valid @RequestBody Requetes.CreerEquipe r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('equipes.gerer')")
    public Vues.EquipeVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.ModifierEquipe r) { return service.modifier(id, r); }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('equipes.gerer')")
    public void supprimer(@PathVariable Long id) { service.supprimer(id); }

    @GetMapping("/{id}/membres")
    public List<Vues.MembreVue> membres(@PathVariable Long id) { return service.membres(id); }

    @PostMapping("/{id}/membres")
    @PreAuthorize("hasAuthority('membres.gerer')")
    public Vues.EquipeComposee ajouterMembres(@PathVariable Long id, @Valid @RequestBody Requetes.AjouterMembres r) { return service.ajouterMembres(id, r); }

    @DeleteMapping("/{id}/membres/{utilisateurId}")
    @PreAuthorize("hasAuthority('membres.gerer')")
    public void retirerMembre(@PathVariable Long id, @PathVariable Long utilisateurId) { service.retirerMembre(id, utilisateurId); }

    /** Manifeste tel que l'application CSPro du chef le lit dans CSWeb. */
    @GetMapping("/{id}/manifeste")
    public Map<String, Object> manifeste(@PathVariable Long id) {
        perimetre.equipeVisible(id);
        return manifeste.construire(id);
    }

    /** Cas CSPro de l'équipe dans CSWeb (REF_PREZD, BATI, AFFECT, EQUIPE_TERRAIN) : ce que la tablette reçoit par syncdata. */
    @GetMapping("/{id}/cas-csweb")
    @PreAuthorize("hasAuthority('cartes.telecharger')")
    public List<Vues.CasCswebVue> casCsweb(@PathVariable Long id) {
        perimetre.equipeVisible(id);
        return serviceCas.deLEquipe(id).stream().map(Vues.CasCswebVue::de).toList();
    }

    @PostMapping("/{id}/manifeste/publier")
    @PreAuthorize("hasAuthority('csweb.relancer')")
    public Map<String, Object> republier(@PathVariable Long id) {
        depot.demanderManifestes(List.of(id));
        depot.traiter();
        return manifeste.construire(id);
    }
}
