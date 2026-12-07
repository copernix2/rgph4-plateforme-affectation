package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.service.ServiceDepotCsweb;
import mg.instat.rgph4.application.service.ServiceEtatSysteme;
import mg.instat.rgph4.application.service.ServiceJournal;
import mg.instat.rgph4.application.dto.Vues;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "Système")
@RestController
@RequestMapping("/api/systeme")
@RequiredArgsConstructor
public class ControleurSysteme {

    private final ServiceEtatSysteme etat;
    private final ServiceDepotCsweb depot;
    private final mg.instat.rgph4.application.service.ServiceCasCsweb serviceCas;
    private final ServiceJournal journal;
    private final mg.instat.rgph4.application.service.ServiceRemonteeTablettes remontee;
    private final mg.instat.rgph4.application.service.ServiceSurveillance surveillance;

    /** Sonde publique pour une supervision externe (uptime) : 200 si tout va bien, 503 avec les codes des problèmes critiques sinon. */
    @GetMapping("/sonde")
    public org.springframework.http.ResponseEntity<mg.instat.rgph4.application.service.ServiceSurveillance.Sonde> sonde() {
        var s = surveillance.sonde();
        return org.springframework.http.ResponseEntity.status("OK".equals(s.etat()) ? 200 : 503).cacheControl(org.springframework.http.CacheControl.noStore()).body(s);
    }

    /** Branchements actifs (CSWeb, breakout) et dépôts en attente : tout utilisateur connecté, pour le bandeau de l'interface. */
    @GetMapping("/etat")
    public ServiceEtatSysteme.Etat etat() { return etat.etat(); }

    /** Déclare ou met à jour dans CSWeb les dictionnaires CARTO2027 que la plateforme alimente (REF_PREZD, BATI, AFFECT, EQUIPE_TERRAIN). */
    @PostMapping("/csweb/dictionnaires")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<mg.instat.rgph4.application.service.ServiceCasCsweb.Declaration> declarerDictionnaires() {
        var r = serviceCas.declarerDictionnaires();
        journal.tracer("DICTIONNAIRES_CSWEB_DECLARES", "SYSTEME", null, Map.of("ok", r.stream().filter(x -> x.ok()).map(x -> x.dictionnaire()).toList(),
                "echecs", r.stream().filter(x -> !x.ok()).map(x -> x.dictionnaire() + " : " + x.erreur()).toList()));
        return r;
    }

    /** Relit tout de suite dans CSWeb les ZD soumises par les chefs (ZD_DICT) et les clôtures de pré-ZD (REF_PREZD) ; sinon toutes les 10 minutes. */
    @PostMapping("/csweb/remontee")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR')")
    public Vues.Remontee remontee() { return remontee.lire(); }

    /** Rejoue tout de suite les dépôts CSWeb en attente ou en échec (paquets publiés, manifestes d'équipe). */
    @PostMapping("/depots/relancer")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public ServiceDepotCsweb.Bilan relancer() {
        ServiceDepotCsweb.Bilan b = depot.traiter();
        journal.tracer("DEPOTS_CSWEB_RELANCES", "SYSTEME", null, Map.of("paquets", b.paquetsDeposes(), "manifestes", b.manifestesDeposes(), "echecs", b.echecs(), "enAttente", b.enAttente()));
        return b;
    }
}
