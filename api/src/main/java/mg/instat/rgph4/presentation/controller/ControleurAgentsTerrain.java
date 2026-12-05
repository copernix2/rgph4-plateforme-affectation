package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceAgentsTerrain;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Vivier des agents de terrain, géré depuis la partie Équipes (import CSV ou saisie). */
@Tag(name = "Agents de terrain")
@RestController
@RequestMapping("/api/agents-terrain")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
public class ControleurAgentsTerrain {

    private final ServiceAgentsTerrain service;

    @GetMapping
    public List<Vues.AgentTerrainVue> lister(@RequestParam(required = false) Boolean disponibles) { return service.lister(disponibles); }

    @PostMapping
    public Vues.AgentTerrainVue creer(@Valid @RequestBody Requetes.AgentTerrain r) { return service.creer(r); }

    @PutMapping("/{id}")
    public Vues.AgentTerrainVue modifier(@PathVariable Long id, @Valid @RequestBody Requetes.AgentTerrain r) { return service.modifier(id, r); }

    @DeleteMapping("/{id}")
    public void supprimer(@PathVariable Long id) { service.supprimer(id); }

    /** CSV nom;prenom;telephone;email;zone — modèle : GET /api/referentiel/modeles/agents. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Vues.ResultatImportAgents importer(@RequestParam("fichier") MultipartFile f) throws IOException {
        return service.importer(f.getInputStream());
    }
}
