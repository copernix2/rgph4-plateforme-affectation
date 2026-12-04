package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceMateriel;
import mg.instat.rgph4.domain.entity.Equipement;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Sprint G2 : registre du matériel. Lecture pour les superviseurs et le contrôleur, gestion pour les superviseurs. */
@Tag(name = "Matériel")
@RestController
@RequestMapping("/api/materiel")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR')")
public class ControleurMateriel {

    private static final String GESTION = "hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')";

    private final ServiceMateriel service;

    @GetMapping
    public Vues.SyntheseMateriel synthese(@RequestParam(required = false) Equipement.Type type, @RequestParam(required = false) Equipement.Etat etat,
                                         @RequestParam(required = false) Long equipe, @RequestParam(required = false) String appareil) {
        return service.synthese(type, etat, equipe, appareil);
    }

    @GetMapping("/{id}")
    public Vues.EquipementVue lire(@PathVariable Long id) { return service.lire(id); }

    @GetMapping("/{id}/mouvements")
    public List<Vues.MouvementVue> historique(@PathVariable Long id) { return service.historique(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(GESTION)
    public Vues.EquipementVue creer(@Valid @RequestBody Requetes.Equipement r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize(GESTION)
    public Vues.EquipementVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.Equipement r) { return service.modifier(id, r); }

    @PostMapping("/{id}/mouvements")
    @PreAuthorize(GESTION)
    public Vues.EquipementVue mouvement(@PathVariable Long id, @Valid @RequestBody Requetes.MouvementEquipement r) { return service.mouvement(id, r); }

    /** CSV type;numero_serie;modele;identifiant_appareil;zone — modèle : GET /api/referentiel/modeles/materiel. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(GESTION)
    public Vues.ResultatImportMateriel importer(@RequestParam("fichier") MultipartFile f) throws IOException { return service.importer(f.getInputStream()); }
}
