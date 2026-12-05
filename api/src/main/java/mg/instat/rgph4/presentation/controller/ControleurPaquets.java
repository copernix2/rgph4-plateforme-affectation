package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceDepotCsweb;
import mg.instat.rgph4.application.service.ServiceFichiersPreZd;
import mg.instat.rgph4.application.service.ServiceJournal;
import mg.instat.rgph4.application.service.ServicePaquet;
import mg.instat.rgph4.domain.entity.PaquetCarte;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

@Tag(name = "Paquets de cartes")
@RestController
@RequestMapping("/api/paquets")
@RequiredArgsConstructor
public class ControleurPaquets {

    private final ServicePaquet service;
    private final ServiceFichiersPreZd fichiers;
    private final mg.instat.rgph4.application.service.ServiceCarteCommune carteCommune;
    private final ServiceJournal journal;
    private final ServiceDepotCsweb depot;
    private final mg.instat.rgph4.application.service.ServiceRapprochementCsweb rapprochement;

    /** Reconnaît les cartes et limites copiées directement dans map/ ou lim/ de CSWeb et met à jour les lignes concernées. */
    @PostMapping("/rapprochement")
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public Vues.Rapprochement rapprocher() { return rapprochement.rapprocher(); }

    /** Dernier rapprochement effectué (périodique ou à la demande). */
    @GetMapping("/rapprochement")
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN','SUPERVISEUR_NATIONAL')")
    public ResponseEntity<Vues.Rapprochement> dernierRapprochement() { return ResponseEntity.of(rapprochement.dernier()); }

    /** Dépose (ou remplace) la carte, la limite et les limites d'îlots d'une pré-ZD ; publication immédiate dans CSWeb. */
    @PostMapping(value = "/pre-zd/{code}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public List<Vues.FichierDepose> deposer(@PathVariable String code, @RequestParam("fichiers") List<MultipartFile> f,
                                            @RequestParam(value = "zoneTamponM", required = false) Integer zoneTamponM) throws IOException {
        List<Vues.FichierDepose> res = fichiers.deposer(code, f, zoneTamponM);
        depot.traiter(); // dépôt immédiat pour que la réponse dise si CSWeb a bien reçu les fichiers
        return fichiers.rafraichir(res);
    }

    /** Carte de la commune : fichier map_<code commune>.mbtiles, déposé dans map/ de CSWeb. */
    @PostMapping(value = "/commune/{code}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public Vues.FichierDepose deposerCarteCommune(@PathVariable String code, @RequestParam("fichier") MultipartFile fichier) throws java.io.IOException {
        Vues.FichierDepose res = carteCommune.deposer(code, fichier);
        depot.traiter();
        return fichiers.rafraichir(List.of(res)).get(0);
    }

    @GetMapping("/pre-zd/{code}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','CHEF_EQUIPE','GEOMATICIEN')")
    public List<Vues.PaquetVue> historique(@PathVariable String code) { return fichiers.historique(code); }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','CHEF_EQUIPE','GEOMATICIEN')")
    public List<Vues.PaquetVue> lister(@RequestParam(required = false) String commune) { return service.lister(commune); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public Vues.PaquetVue envoyer(@RequestParam("fichier") MultipartFile fichier,
                                  @RequestParam(value = "zoneTamponM", required = false) Integer zoneTamponM,
                                  @RequestParam(value = "commentaire", required = false) String commentaire) throws IOException {
        return service.envoyer(fichier, zoneTamponM, commentaire);
    }

    @PostMapping("/{id}/publier")
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public Vues.PaquetVue publier(@PathVariable Long id) {
        service.publier(id);
        depot.traiter();
        return service.vue(id);
    }

    @PostMapping("/{id}/retirer")
    @PreAuthorize("hasAnyRole('ADMIN','GEOMATICIEN')")
    public Vues.PaquetVue retirer(@PathVariable Long id) { return service.retirer(id); }

    @GetMapping("/{id}/fichier")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','GEOMATICIEN')")
    public ResponseEntity<FileSystemResource> telecharger(@PathVariable Long id) {
        PaquetCarte p = service.lire(id);
        journal.tracer("PAQUET_TELECHARGE", "PAQUET", id, Map.of("fichier", p.getNomFichier()));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(p.getNomFichier()).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new FileSystemResource(Paths.get(p.getCheminStockage())));
    }
}
