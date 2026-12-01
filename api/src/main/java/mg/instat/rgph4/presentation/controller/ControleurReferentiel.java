package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceReferentiel;
import mg.instat.rgph4.domain.entity.District;
import mg.instat.rgph4.domain.entity.Region;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Tag(name = "Référentiel géographique")
@RestController
@RequestMapping("/api/referentiel")
@RequiredArgsConstructor
public class ControleurReferentiel {

    private final ServiceReferentiel service;

    @GetMapping("/regions")
    public List<Region> regions() { return service.regions(); }

    @GetMapping("/districts")
    public List<District> districts(@RequestParam(required = false) String region) { return service.districts(region); }

    @GetMapping("/communes")
    public List<Vues.CommuneVue> communes(@RequestParam(required = false) String region, @RequestParam(required = false) String district) {
        return service.communes(region, district);
    }

    @PostMapping(value = "/import/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Map<String, Integer> importer(@PathVariable String type, @RequestParam("fichier") MultipartFile f) throws IOException {
        return switch (type) {
            case "communes" -> service.importerCommunes(f.getInputStream());
            case "pre-zd" -> service.importerPreZd(f.getInputStream());
            case "ilots" -> service.importerIlots(f.getInputStream());
            case "geometries-communes" -> service.importerGeometries("commune", f.getInputStream());
            case "geometries-prezd" -> service.importerGeometries("prezd", f.getInputStream());
            default -> throw mg.instat.rgph4.application.service.ErreurMetier.invalide("Type d'import inconnu : " + type);
        };
    }
}
