package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceLocalites;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Sprint G3 : localités attendues par pré-ZD. Lecture pour tous les profils du périmètre, modification pour le central et le labo. */
@Tag(name = "Localités")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ControleurLocalites {

    private static final String GESTION = "hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','GEOMATICIEN')";

    private final ServiceLocalites service;

    @GetMapping("/pre-zd/{code}/localites")
    public List<Vues.LocaliteVue> lister(@PathVariable String code) { return service.lister(code); }

    @PutMapping("/pre-zd/{code}/localites")
    @PreAuthorize(GESTION)
    public List<Vues.LocaliteVue> remplacer(@PathVariable String code, @RequestBody List<Requetes.LocaliteSaisie> saisies) { return service.remplacer(code, saisies); }

    @GetMapping("/pre-zd/{code}/localites/proposition")
    @PreAuthorize(GESTION)
    public List<Requetes.LocaliteSaisie> proposition(@PathVariable String code) { return service.proposerDepuisSig(code); }

    /** CSV pre_zd_code;nom;type;menages_estimes;longitude;latitude — modèle : GET /api/referentiel/modeles/localites. */
    @PostMapping(value = "/localites/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(GESTION)
    public Vues.ResultatImportLocalites importer(@RequestParam("fichier") MultipartFile f) throws IOException { return service.importer(f.getInputStream()); }
}
