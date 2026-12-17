package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceEvaluationsQcm;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Notes de l'évaluation QCM des agents (EVAL_DICT relu dans CSWeb) et rattachement des notes non retrouvées. */
@Tag(name = "Évaluation QCM")
@RestController
@RequestMapping("/api/evaluations")
@RequiredArgsConstructor
public class ControleurEvaluations {

    private final ServiceEvaluationsQcm service;

    @GetMapping
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public Vues.EvaluationsQcm lister() { return service.lister(); }

    /** Relit tout de suite les épreuves dans CSWeb (sinon toutes les 10 minutes). */
    @PostMapping("/lire")
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public Vues.LectureEvaluations lire() { return service.lire(); }

    @PutMapping("/{id}/agent")
    @PreAuthorize("hasAuthority('evaluations.rattacher')")
    public Vues.EvaluationQcmVue rattacher(@PathVariable Long id, @Valid @RequestBody Requetes.RattacherEvaluation r) { return service.rattacher(id, r); }

    @DeleteMapping("/{id}/agent")
    @PreAuthorize("hasAuthority('evaluations.rattacher')")
    public void detacher(@PathVariable Long id) { service.detacher(id); }
}
