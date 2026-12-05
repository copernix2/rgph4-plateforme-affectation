package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceJournal;
import mg.instat.rgph4.application.service.ServiceZd;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** ZD validées (sprint G11) : synthèse et exports GeoJSON, shapefile, table de correspondance, pour le labo SIG. */
@Tag(name = "ZD validées")
@RestController
@RequestMapping("/api/zd")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','GEOMATICIEN')")
public class ControleurZd {

    private final ServiceZd service;
    private final ServiceJournal journal;

    @GetMapping
    public Vues.SyntheseZd synthese(@RequestParam(required = false) String commune, @RequestParam(required = false) String district) {
        return service.synthese(commune, district);
    }

    @GetMapping(value = "/export.geojson", produces = "application/geo+json")
    public ResponseEntity<byte[]> geojson(@RequestParam(required = false) String commune, @RequestParam(required = false) String district) {
        byte[] b = service.geojson(commune, district).getBytes(StandardCharsets.UTF_8);
        journal.tracer("ZD_EXPORTEES", "ZD", suffixe(commune, district), Map.of("format", "geojson", "octets", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zd_validees" + suffixe(commune, district) + ".geojson\"")
                .contentType(MediaType.parseMediaType("application/geo+json")).body(b);
    }

    @GetMapping(value = "/export.zip", produces = "application/zip")
    public ResponseEntity<byte[]> shapefile(@RequestParam(required = false) String commune, @RequestParam(required = false) String district) throws IOException {
        byte[] b = service.shapefile(commune, district);
        journal.tracer("ZD_EXPORTEES", "ZD", suffixe(commune, district), Map.of("format", "shapefile", "octets", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zd_validees" + suffixe(commune, district) + "_shp.zip\"")
                .contentType(MediaType.parseMediaType("application/zip")).body(b);
    }

    @GetMapping(value = "/correspondance.csv")
    public ResponseEntity<byte[]> correspondance(@RequestParam(required = false) String commune, @RequestParam(required = false) String district) {
        String csv = service.correspondanceCsv(commune, district);
        journal.tracer("ZD_EXPORTEES", "ZD", suffixe(commune, district), Map.of("format", "csv", "lignes", Math.max(0, csv.split("\n").length - 1)));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"correspondance_zd" + suffixe(commune, district) + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(("﻿" + csv).getBytes(StandardCharsets.UTF_8));
    }

    private static String suffixe(String commune, String district) {
        return commune != null && !commune.isBlank() ? "_" + commune : district != null && !district.isBlank() ? "_" + district : "";
    }
}
