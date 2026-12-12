package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.Phase;
import mg.instat.rgph4.application.service.ServiceUtilisateur;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Comptes")
@RestController
@RequestMapping("/api/utilisateurs")
@RequiredArgsConstructor
public class ControleurUtilisateurs {

    private final ServiceUtilisateur service;

    /** Phases disponibles pour le chiffre Z des logins. */
    @GetMapping("/import/phases")
    public List<Map<String, Object>> phases() {
        return java.util.Arrays.stream(Phase.values()).map(p -> Map.<String, Object>of("code", p.name(), "chiffre", p.chiffre, "libelle", p.libelle)).toList();
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','CHEF_EQUIPE')")
    public List<Vues.UtilisateurVue> lister(@RequestParam(required = false) Long equipeId) { return service.lister(equipeId); }

    /** Fichier des comptes web (à la manière du team.xlsx de Kairos) : login;nom;prenom;telephone;email;profil;zone;mot_de_passe.
     *  Modèle : GET /api/referentiel/modeles/comptes. Les chefs et agents passent par le vivier et les équipes. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public Vues.ResultatImportComptes importer(@RequestParam("fichier") MultipartFile f) throws IOException {
        return service.importer(f.getInputStream());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Vues.UtilisateurVue creer(@Valid @RequestBody Requetes.CreerUtilisateur r) { return service.creer(r); }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Vues.UtilisateurVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.ModifierUtilisateur r) { return service.modifier(id, r); }

    @PostMapping("/{id}/mot-de-passe")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public Vues.UtilisateurVue reinitialiser(@PathVariable Long id, @Valid @RequestBody Requetes.ReinitialiserMotDePasse r) {
        return service.reinitialiserMotDePasse(id, r.motDePasse());
    }

    /** Lève le blocage après trop d'échecs de connexion (G17). */
    @PostMapping("/{id}/deverrouiller")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public Vues.UtilisateurVue deverrouiller(@PathVariable Long id) { return service.deverrouiller(id); }

    /** Recrée le compte de tablette dans CSWeb avec un nouveau code à 4 chiffres, renvoyé une seule fois. */
    @PostMapping("/{id}/compte-tablette")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public Vues.CompteTablette recreerCompteTablette(@PathVariable Long id) { return service.recreerCompteTablette(id); }
}
