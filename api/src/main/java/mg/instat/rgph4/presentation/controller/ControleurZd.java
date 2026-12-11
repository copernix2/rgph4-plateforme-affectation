package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceJournal;
import mg.instat.rgph4.application.service.ServiceZd;
import mg.instat.rgph4.application.service.ServiceZd.FiltreZd;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * ZD validées (sprint G11) : synthèse et exports GeoJSON, shapefile, table de correspondance, pour le labo SIG. Les exports se font
 * par commune, district ou région (10/12/2026), et une commune au découpage validé se télécharge en un dossier complet.
 */
@Tag(name = "ZD validées")
@RestController
@RequestMapping("/api/zd")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','GEOMATICIEN')")
public class ControleurZd {

    private static final String BOM = "﻿";

    private final ServiceZd service;
    private final ServiceJournal journal;

    @GetMapping
    public Vues.SyntheseZd synthese(@RequestParam(required = false) String commune, @RequestParam(required = false) String district,
                                   @RequestParam(required = false) String region) {
        return service.synthese(FiltreZd.de(commune, district, region));
    }

    /** Communes dont le découpage est validé, chacune téléchargeable en un dossier (menu ZD validées, labo SIG). */
    @GetMapping("/communes")
    public List<Vues.CommuneValideeVue> communes(@RequestParam(required = false) String district, @RequestParam(required = false) String region) {
        return service.communesValidees(FiltreZd.de(null, district, region));
    }

    /** Dossier complet d'une commune validée : GeoJSON et shapefile des ZD, correspondance, îlots avec leur ZD. 404 si la commune n'est pas validée. */
    @GetMapping(value = "/communes/{commune}/dossier.zip", produces = "application/zip")
    public ResponseEntity<byte[]> dossierCommune(@PathVariable String commune) throws IOException {
        byte[] b = service.dossierCommune(commune).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Aucun découpage validé pour la commune " + commune));
        journal.tracer("ZD_EXPORTEES", "ZD", "_" + commune, Map.of("format", "dossier", "octets", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"decoupage_" + commune + ".zip\"")
                .contentType(MediaType.parseMediaType("application/zip")).body(b);
    }

    @GetMapping(value = "/export.geojson", produces = "application/geo+json")
    public ResponseEntity<byte[]> geojson(@RequestParam(required = false) String commune, @RequestParam(required = false) String district,
                                          @RequestParam(required = false) String region) {
        FiltreZd f = FiltreZd.de(commune, district, region);
        byte[] b = service.geojson(f).getBytes(StandardCharsets.UTF_8);
        journal.tracer("ZD_EXPORTEES", "ZD", f.suffixe(), Map.of("format", "geojson", "octets", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zd_validees" + f.suffixe() + ".geojson\"")
                .contentType(MediaType.parseMediaType("application/geo+json")).body(b);
    }

    @GetMapping(value = "/export.zip", produces = "application/zip")
    public ResponseEntity<byte[]> shapefile(@RequestParam(required = false) String commune, @RequestParam(required = false) String district,
                                            @RequestParam(required = false) String region) throws IOException {
        FiltreZd f = FiltreZd.de(commune, district, region);
        byte[] b = service.shapefile(f);
        journal.tracer("ZD_EXPORTEES", "ZD", f.suffixe(), Map.of("format", "shapefile", "octets", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zd_validees" + f.suffixe() + "_shp.zip\"")
                .contentType(MediaType.parseMediaType("application/zip")).body(b);
    }

    @GetMapping(value = "/correspondance.csv")
    public ResponseEntity<byte[]> correspondance(@RequestParam(required = false) String commune, @RequestParam(required = false) String district,
                                                 @RequestParam(required = false) String region) {
        FiltreZd f = FiltreZd.de(commune, district, region);
        String csv = service.correspondanceCsv(f);
        journal.tracer("ZD_EXPORTEES", "ZD", f.suffixe(), Map.of("format", "csv", "lignes", Math.max(0, csv.split("\n").length - 1)));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"correspondance_zd" + f.suffixe() + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body((BOM + csv).getBytes(StandardCharsets.UTF_8));
    }
}
