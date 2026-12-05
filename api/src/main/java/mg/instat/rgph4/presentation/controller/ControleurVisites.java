package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceVisites;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Sprint G10 : fiches de visite de contrôle. Lecture pour tout le périmètre (chef compris), saisie par le contrôleur et les superviseurs. */
@Tag(name = "Visites de contrôle")
@RestController
@RequestMapping("/api/visites")
@RequiredArgsConstructor
public class ControleurVisites {

    private static final String SAISIE = "hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR')";

    private final ServiceVisites service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','GEOMATICIEN','CHEF_EQUIPE')")
    public List<Vues.VisiteVue> lister(@RequestParam(required = false) Long equipe) { return service.lister(equipe); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(SAISIE)
    public Vues.VisiteVue creer(@Valid @RequestBody Requetes.Visite r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize(SAISIE)
    public Vues.VisiteVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.Visite r) { return service.modifier(id, r); }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(SAISIE)
    public void supprimer(@PathVariable Long id) { service.supprimer(id); }
}
