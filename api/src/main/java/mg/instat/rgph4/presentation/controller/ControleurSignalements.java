package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceSignalement;
import mg.instat.rgph4.domain.entity.Signalement;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Signalements du terrain et du central (sprint G5) : création, suivi, commentaires, photo, synthèse. */
@Tag(name = "Signalements")
@RestController
@RequestMapping("/api/signalements")
@RequiredArgsConstructor
public class ControleurSignalements {

    private final ServiceSignalement service;

    @GetMapping
    public List<Vues.SignalementVue> lister(@RequestParam(required = false) Signalement.Statut statut,
                                            @RequestParam(required = false) Signalement.Responsable responsable,
                                            @RequestParam(required = false) String commune) {
        return service.lister(statut, responsable, commune);
    }

    @GetMapping("/synthese")
    public Vues.SyntheseSignalements synthese() { return service.synthese(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.SignalementVue creer(@Valid @RequestBody Requetes.CreerSignalement r) { return service.creer(r); }

    @GetMapping("/{id}")
    public Vues.SignalementVue voir(@PathVariable Long id) { return service.voir(id); }

    @PatchMapping("/{id}")
    public Vues.SignalementVue traiter(@PathVariable Long id, @Valid @RequestBody Requetes.TraiterSignalement r) { return service.traiter(id, r); }

    @PostMapping("/{id}/commentaires")
    public Vues.SignalementVue commenter(@PathVariable Long id, @Valid @RequestBody Requetes.Commenter r) { return service.commenter(id, r); }

    @PostMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Vues.SignalementVue photo(@PathVariable Long id, @RequestParam("fichier") MultipartFile fichier) throws IOException {
        return service.deposerPhoto(id, fichier);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable Long id) throws IOException {
        ServiceSignalement.Photo p = service.photo(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(p.type())).body(p.octets());
    }
}
