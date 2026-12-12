package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceAffectation;
import mg.instat.rgph4.application.service.ServiceReferentiel;
import mg.instat.rgph4.domain.entity.StatutPreZd;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Affectations")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ControleurAffectations {

    private final ServiceAffectation service;
    private final ServiceReferentiel referentiel;

    @PostMapping("/affectations/communes")
    @PreAuthorize("hasAuthority('affectation.communes')")
    public ResponseEntity<Void> affecterCommune(@Valid @RequestBody Requetes.AffecterCommune r) {
        service.affecterCommune(r);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/affectations/communes/{commune}/equipes/{equipeId}")
    @PreAuthorize("hasAuthority('affectation.communes')")
    public ResponseEntity<Void> retirerCommune(@PathVariable String commune, @PathVariable Long equipeId) {
        service.retirerCommune(commune, equipeId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/pre-zd")
    public List<Vues.PreZdVue> preZd(@RequestParam(required = false) String commune, @RequestParam(required = false) Long equipeId,
                                    @RequestParam(required = false) StatutPreZd statut) {
        return service.listerPreZd(commune, equipeId, statut);
    }

    @GetMapping(value = "/pre-zd/geojson", produces = MediaType.APPLICATION_JSON_VALUE)
    public String preZdGeoJson(@RequestParam(required = false) String commune, @RequestParam(required = false) Long equipeId) {
        return referentiel.preZdGeoJson(service.listerPreZd(commune, equipeId, null).stream().map(Vues.PreZdVue::code).toList());
    }

    @PostMapping("/affectations/pre-zd")
    @PreAuthorize("hasAuthority('affectation.communes')")
    public List<Vues.PreZdVue> affecterPreZd(@Valid @RequestBody Requetes.AffecterPreZd r) { return service.affecterPreZd(r); }

    @GetMapping("/pre-zd/{code}/ilots")
    public List<Vues.IlotVue> ilots(@PathVariable String code) { return service.listerIlots(code); }

    @PostMapping("/pre-zd/{code}/ilots")
    @PreAuthorize("hasAuthority('ilots.affecter')")
    public List<Vues.IlotVue> creerIlots(@PathVariable String code, @Valid @RequestBody Requetes.CreerIlots r) { return service.creerIlots(code, r); }

    @PostMapping("/affectations/ilots")
    @PreAuthorize("hasAuthority('ilots.affecter')")
    public List<Vues.IlotVue> affecterIlots(@Valid @RequestBody Requetes.AffecterIlots r) { return service.affecterIlots(r); }

    @PatchMapping("/ilots/{id}/statut")
    @PreAuthorize("hasAuthority('ilots.affecter')")
    public Vues.IlotVue statutIlot(@PathVariable Long id, @Valid @RequestBody Requetes.StatutIlotMaj r) { return service.changerStatutIlot(id, r.statut()); }

    @GetMapping("/mes-ilots")
    public List<Vues.IlotVue> mesIlots() { return service.mesIlots(); }
}
