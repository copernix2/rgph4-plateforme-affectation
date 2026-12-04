package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceExportStructures;
import mg.instat.rgph4.application.service.ServiceExportStructures.Filtre;
import mg.instat.rgph4.application.service.ServiceJournal;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Sprint G13 : export national, régional ou par district des structures et ménages relevés (CSV, GeoJSON) avec filtre de dates. */
@Tag(name = "Exports de structures")
@RestController
@RequestMapping("/api/exports/structures")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
public class ControleurExports {

    private final ServiceExportStructures service;
    private final ServiceJournal journal;

    @GetMapping
    public Vues.SyntheseExportStructures synthese(@RequestParam(required = false) String region, @RequestParam(required = false) String district,
                                                  @RequestParam(required = false) String commune,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return service.synthese(new Filtre(region, district, commune, du, au));
    }

    @GetMapping(value = "/export.csv")
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String region, @RequestParam(required = false) String district,
                                      @RequestParam(required = false) String commune,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        Filtre f = new Filtre(region, district, commune, du, au);
        String csv = service.csv(f);
        journal.tracer("STRUCTURES_EXPORTEES", "EXPORT", suffixe(f), details(f, "csv", Math.max(0, csv.split("\n").length - 1)));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"structures" + suffixe(f) + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(("﻿" + csv).getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping(value = "/export.geojson", produces = "application/geo+json")
    public ResponseEntity<byte[]> geojson(@RequestParam(required = false) String region, @RequestParam(required = false) String district,
                                          @RequestParam(required = false) String commune,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        Filtre f = new Filtre(region, district, commune, du, au);
        byte[] b = service.geojson(f).getBytes(StandardCharsets.UTF_8);
        journal.tracer("STRUCTURES_EXPORTEES", "EXPORT", suffixe(f), details(f, "geojson", b.length));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"structures" + suffixe(f) + ".geojson\"")
                .contentType(MediaType.parseMediaType("application/geo+json")).body(b);
    }

    private static String suffixe(Filtre f) {
        String t = f.commune() != null && !f.commune().isBlank() ? "_" + f.commune() : f.district() != null && !f.district().isBlank() ? "_" + f.district()
                : f.region() != null && !f.region().isBlank() ? "_" + f.region() : "_national";
        return t + (f.du() != null ? "_du_" + f.du() : "") + (f.au() != null ? "_au_" + f.au() : "");
    }

    private static Map<String, Object> details(Filtre f, String format, long volume) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", format); m.put("volume", volume);
        if (f.region() != null) m.put("region", f.region());
        if (f.district() != null) m.put("district", f.district());
        if (f.commune() != null) m.put("commune", f.commune());
        if (f.du() != null) m.put("du", f.du().toString());
        if (f.au() != null) m.put("au", f.au().toString());
        return m;
    }
}
