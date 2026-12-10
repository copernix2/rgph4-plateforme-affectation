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
    private final mg.instat.rgph4.domain.repository.EquipeRepository equipes;
    private final mg.instat.rgph4.application.service.ServiceRemonteeTablettes remontee;
    private final mg.instat.rgph4.application.service.ServiceSurveillance surveillance;
    private final mg.instat.rgph4.application.service.ServiceBreakout breakout;

    /** Breakout CSWeb par dictionnaire : dernier passage, cas traités et en attente, dernière relance de la plateforme. */
    @GetMapping("/csweb/breakout")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public mg.instat.rgph4.application.service.ServiceBreakout.Vue breakout() { return breakout.vue(); }

    /** Relance le breakout d'un dictionnaire, ou de tous les dictionnaires suivis ; les passages se font un par un en arrière-plan. */
    @PostMapping("/csweb/breakout/relancer")
    @PreAuthorize("hasRole('ADMIN')")
    public mg.instat.rgph4.application.service.ServiceBreakout.Vue relancerBreakout(@org.springframework.web.bind.annotation.RequestParam(required = false) String dictionnaire) {
        if (!breakout.vue().pilote()) throw mg.instat.rgph4.application.service.ErreurMetier.invalide("Webhooks CSWeb non branchés : renseigner CSWEB_WEBHOOK_JETON (jeton BREAKOUT_WEBHOOK_TOKEN de CSWeb)");
        var liste = dictionnaire == null || dictionnaire.isBlank() ? breakout.suivis() : java.util.List.of(dictionnaire.trim().toUpperCase());
        var ajoutes = breakout.demander(liste, "relance demandée depuis la plateforme");
        journal.tracer("BREAKOUT_RELANCE_DEMANDEE", "SYSTEME", null, Map.of("dictionnaires", ajoutes));
        return breakout.vue();
    }

    /** Sonde publique pour une supervision externe (uptime) : 200 si tout va bien, 503 avec les codes des problèmes critiques sinon. */
    @GetMapping("/sonde")
    public org.springframework.http.ResponseEntity<mg.instat.rgph4.application.service.ServiceSurveillance.Sonde> sonde() {
        var s = surveillance.sonde();
        return org.springframework.http.ResponseEntity.status("OK".equals(s.etat()) ? 200 : 503).cacheControl(org.springframework.http.CacheControl.noStore()).body(s);
    }

    /** Branchements actifs (CSWeb, breakout) et dépôts en attente : tout utilisateur connecté, pour le bandeau de l'interface. */
    @GetMapping("/etat")
    public ServiceEtatSysteme.Etat etat() { return etat.etat(); }

    /** Déclare ou met à jour dans CSWeb tous les dictionnaires CARTO2027 embarqués, puis régénère les cas des équipes actives. */
    @PostMapping("/csweb/dictionnaires")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<mg.instat.rgph4.application.service.ServiceCasCsweb.Declaration> declarerDictionnaires() {
        var r = serviceCas.declarerDictionnaires();
        // Une structure de dictionnaire qui change rend faux les cas déjà écrits : on régénère ceux de toutes les équipes actives
        // (les cas inchangés ne sont pas renvoyés, seuls ceux dont le texte diffère reçoivent une nouvelle révision).
        depot.demanderManifestes(equipes.findAllByOrderByCode().stream().filter(mg.instat.rgph4.domain.entity.Equipe::isActif).map(mg.instat.rgph4.domain.entity.Equipe::getId).toList());
        depot.traiter();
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
