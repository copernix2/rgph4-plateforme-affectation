package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServicePerimetre;
import mg.instat.rgph4.application.service.ServiceReporting;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.EntreeJournal;
import mg.instat.rgph4.domain.repository.EntreeJournalRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Tag(name = "Reporting et journal")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ControleurReporting {

    private final ServiceReporting reporting;
    private final ServicePerimetre perimetre;
    private final EntreeJournalRepository journal;

    @GetMapping("/reporting/synthese")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public Vues.Synthese synthese() { return reporting.synthese(); }

    /** Avancement par région et district, limité au périmètre du profil. */
    @GetMapping("/reporting/territoires")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL')")
    public List<Vues.AvancementTerritoire> territoires() {
        var u = mg.instat.rgph4.infrastructure.security.Courant.utilisateur();
        return reporting.avancementTerritoires().stream().filter(t -> switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> t.regionCode().equals(u.regionCode());
            case SUPERVISEUR_DEPARTEMENTAL -> t.districtCode() != null && t.districtCode().equals(u.districtCode());
            default -> true;
        }).toList();
    }

    /** Calendrier du test et seuils des contrôles. */
    @GetMapping("/reporting/calendrier")
    public Vues.Calendrier calendrier() { return reporting.calendrier(); }

    /** Anomalies détectées par les contrôles automatiques, limitées au périmètre du profil. */
    @GetMapping("/reporting/anomalies")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR')")
    public List<Vues.Anomalie> anomalies() {
        var u = mg.instat.rgph4.infrastructure.security.Courant.utilisateur();
        return reporting.anomalies().stream().filter(a -> switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> u.regionCode() != null && u.regionCode().equals(a.regionCode());
            case SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR -> u.districtCode() != null && u.districtCode().equals(a.districtCode());
            default -> true;
        }).toList();
    }

    /** Performance de tous les agents des équipes visibles. */
    @GetMapping("/reporting/agents")
    public List<Vues.AvancementAgent> agents() {
        Set<Long> visibles = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        return reporting.avancementAgents().stream().filter(a -> visibles.contains(a.equipeId())).filter(this::concerne).toList();
    }

    @GetMapping("/reporting/equipes")
    public List<Vues.AvancementEquipe> equipes() {
        Set<Long> visibles = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        return reporting.avancementEquipes().stream().filter(a -> visibles.contains(a.equipeId())).toList();
    }

    @GetMapping("/reporting/equipes/{id}/agents")
    public List<Vues.AvancementAgent> agents(@PathVariable Long id) {
        perimetre.equipeVisible(id);
        return reporting.avancementAgents(id).stream().filter(this::concerne).toList();
    }

    /** Un agent ne voit que sa propre ligne. */
    private boolean concerne(Vues.AvancementAgent a) {
        var u = mg.instat.rgph4.infrastructure.security.Courant.utilisateur();
        return u.role() != mg.instat.rgph4.domain.entity.Role.AGENT || u.id().equals(a.agentId());
    }

    @GetMapping("/journal")
    @PreAuthorize("hasAnyRole('ADMIN','SUPERVISEUR_NATIONAL')")
    public Page<EntreeJournal> journal(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int taille,
                                       @RequestParam(required = false) String utilisateur) {
        PageRequest p = PageRequest.of(page, Math.min(taille, 200));
        return utilisateur == null || utilisateur.isBlank() ? journal.findAllByOrderByHorodatageDesc(p)
                : journal.findByUtilisateurOrderByHorodatageDesc(utilisateur.toLowerCase(), p);
    }
}
