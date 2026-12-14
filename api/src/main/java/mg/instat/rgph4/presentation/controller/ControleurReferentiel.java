package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceDepotCsweb;
import mg.instat.rgph4.application.service.ServiceImportSig;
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
    private final ServiceImportSig importSig;
    private final ServiceDepotCsweb depot;

    @GetMapping("/regions")
    public List<Region> regions() { return service.regions(); }

    @GetMapping("/districts")
    public List<District> districts(@RequestParam(required = false) String region) { return service.districts(region); }

    @GetMapping("/communes")
    public List<Vues.CommuneVue> communes(@RequestParam(required = false) String region, @RequestParam(required = false) String district) {
        return service.communes(region, district);
    }

    /** Modèle CSV / GeoJSON à télécharger avant chaque import (en-tête et une ligne d'exemple). */
    @GetMapping("/modeles/{type}")
    public org.springframework.http.ResponseEntity<byte[]> modele(@PathVariable String type) {
        boolean geo = type.startsWith("geometries") || type.startsWith("limite");
        boolean texte = type.equals("sig-commune");
        String nom = "modele_" + type.replace('-', '_') + (geo ? ".geojson" : texte ? ".txt" : ".csv");
        byte[] corps = ((geo ? "" : "\ufeff") + ServiceReferentiel.modele(type)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, org.springframework.http.ContentDisposition.attachment().filename(nom).build().toString())
                .contentType(geo ? MediaType.APPLICATION_JSON : MediaType.parseMediaType((texte ? "text/plain" : "text/csv") + ";charset=UTF-8")).body(corps);
    }

    /** Dossier SIG d'une commune : zip des shapefiles du labo (lim_com, lim_fkt, lim_pzd, lim_ilot, bati_com). */
    @PostMapping(value = "/import/sig-commune", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('referentiel.importer')")
    public ServiceImportSig.Resultat importerSig(@RequestParam("fichier") MultipartFile f,
                                                 @RequestParam(value = "confirmer", defaultValue = "false") boolean confirmer) throws IOException {
        ServiceImportSig.Resultat r;
        try (java.io.InputStream in = f.getInputStream()) { r = importSig.importer(in, confirmer); }
        if (!r.applique()) return r; // îlots entamés : l'écran demande confirmation, rien n'a été écrit
        ServiceDepotCsweb.Bilan b = depot.traiter();
        return b.echecs() == 0 && b.cswebActif() ? r : r.avecAvertissements(b.messages());
    }

    @PostMapping(value = "/import/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('referentiel.importer')")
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
