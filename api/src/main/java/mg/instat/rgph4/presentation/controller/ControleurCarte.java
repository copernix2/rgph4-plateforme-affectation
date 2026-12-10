package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.VuesCarte;
import mg.instat.rgph4.application.service.ServiceCarte;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

/** Carte en cascade : contours et indicateurs par niveau, tableau de bord et concessions d'une pré-ZD, tuiles du fond raster. */
@Tag(name = "Carte")
@RestController
@RequestMapping("/api/carte")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','GEOMATICIEN')")
public class ControleurCarte {

    private final ServiceCarte service;

    @GetMapping("/regions")
    public VuesCarte.Niveau regions() { return service.regions(); }

    @GetMapping("/districts")
    public VuesCarte.Niveau districts(@RequestParam String region) { return service.districts(region); }

    @GetMapping("/communes")
    public VuesCarte.Niveau communes(@RequestParam String district) { return service.communes(district); }

    @GetMapping("/pre-zd")
    public VuesCarte.Niveau preZd(@RequestParam String commune) { return service.preZd(commune); }

    @GetMapping("/pre-zd/{code}")
    public VuesCarte.TableauPreZd tableau(@PathVariable String code) { return service.tableauPreZd(code); }

    @GetMapping(value = "/pre-zd/{code}/concessions", produces = MediaType.APPLICATION_JSON_VALUE)
    public String concessions(@PathVariable String code) { return service.concessionsGeojson(code); }

    @GetMapping(value = "/pre-zd/{code}/batis", produces = MediaType.APPLICATION_JSON_VALUE)
    public String batisInitiaux(@PathVariable String code) { return service.batisInitiauxGeojson(code); }

    @GetMapping("/pre-zd/{code}/concessions/{cle}")
    public VuesCarte.Concession concession(@PathVariable String code, @PathVariable String cle) { return service.concession(code, cle); }

    /** Métadonnées du fond raster (format, emprise, zooms) ; 404 si aucune carte publiée. */
    @GetMapping("/pre-zd/{code}/fond")
    public ResponseEntity<Map<String, Object>> fond(@PathVariable String code) {
        return service.metadonneesRaster(code).map(m -> ResponseEntity.ok(Map.<String, Object>of("format", m.format(),
                        "emprise", m.emprise() == null ? new double[0] : m.emprise(), "zoomMin", m.zoomMin() == null ? 0 : m.zoomMin(),
                        "zoomMax", m.zoomMax() == null ? 19 : m.zoomMax(), "tuiles", "/api/carte/pre-zd/" + code + "/tuiles/{z}/{x}/{y}")))
                .orElse(ResponseEntity.notFound().build());
    }

        // Tuile absente : 204 (MapLibre la traite comme vide, sans erreur console), plutôt que 404.
    @GetMapping("/pre-zd/{code}/tuiles/{z}/{x}/{y}")
    public ResponseEntity<byte[]> tuile(@PathVariable String code, @PathVariable int z, @PathVariable int x, @PathVariable int y) {
        return service.tuile(code, z, x, y).map(octets -> ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(6)))
                        .contentType(typeImage(octets)).body(octets))
                .orElse(ResponseEntity.noContent().cacheControl(CacheControl.maxAge(Duration.ofHours(1))).build());
    }

    private static MediaType typeImage(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return MediaType.IMAGE_JPEG;
        if (b.length > 11 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return MediaType.parseMediaType("image/webp");
        return MediaType.IMAGE_PNG;
    }

}
