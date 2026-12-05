package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceCommune;
import mg.instat.rgph4.application.service.ServiceJournal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@Tag(name = "Détail des communes")
@RestController
@RequestMapping("/api/communes")
@RequiredArgsConstructor
public class ControleurCommunes {

    private final ServiceCommune service;
    private final ServiceJournal journal;
    private final mg.instat.rgph4.application.service.ServicePreparation preparation;

    /** Contrôle « prêt pour le terrain » de toutes les communes du périmètre (sprint G1). */
    @GetMapping("/preparation")
    public java.util.List<Vues.PreparationCommune> preparation() { return preparation.communes(); }

    /** Contrôle « prêt pour le terrain » d'une commune : feu et liste des prérequis. */
    @GetMapping("/{code}/preparation")
    public Vues.PreparationCommune preparation(@PathVariable String code) { return preparation.commune(code); }

    @GetMapping("/{code}/detail")
    public Vues.DetailCommune detail(@PathVariable String code) { return service.detail(code); }

    /** « Récupérer les données CSWeb » : export CSV des données de listing de la commune. */
    @GetMapping(value = "/{code}/donnees.csv")
    @PreAuthorize("hasAnyRole('SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public ResponseEntity<byte[]> donnees(@PathVariable String code) {
        String csv = service.exporterDonneesCsv(code);
        journal.tracer("DONNEES_RECUPEREES", "COMMUNE", code, Map.of("lignes", Math.max(0, csv.split("\n").length - 1)));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"donnees_" + code + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(("﻿" + csv).getBytes(StandardCharsets.UTF_8));
    }
}
