package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceBanqueQcm;
import mg.instat.rgph4.application.service.ServiceEvaluationsQcm;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Notes de l'évaluation QCM des agents (EVAL_DICT relu dans CSWeb) et rattachement des notes non retrouvées. */
@Tag(name = "Évaluation QCM")
@RestController
@RequestMapping("/api/evaluations")
@RequiredArgsConstructor
public class ControleurEvaluations {

    private final ServiceEvaluationsQcm service;
    private final ServiceBanqueQcm banque;

    @GetMapping
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public Vues.EvaluationsQcm lister() { return service.lister(); }

    /** Relit tout de suite les épreuves dans CSWeb (sinon toutes les 10 minutes). */
    @PostMapping("/lire")
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public Vues.LectureEvaluations lire() { return service.lire(); }

    /** Questions réussies et ratées d'une note (texte des questions tiré de la banque importée). */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public Vues.DetailEvaluationQcm detail(@PathVariable Long id) { return service.detail(id); }

    /** Taux de réussite de chaque question, des moins réussies aux mieux réussies. */
    @GetMapping("/questions")
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public List<Vues.BilanQuestionQcm> bilanQuestions() { return service.bilanQuestions(); }

    @GetMapping("/banque")
    @PreAuthorize("hasAuthority('evaluations.lire')")
    public List<Vues.QuestionQcmVue> banque() { return banque.lister(); }

    /** Banque de questions : banque_qcm.xlsx du mobile (feuille « questions ») ou CSV — modèle : GET /api/referentiel/modeles/qcm. */
    @PostMapping(value = "/banque", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('evaluations.banque')")
    public Vues.ResultatImportQcm importerBanque(@RequestParam("fichier") MultipartFile f) throws IOException {
        return banque.importer(f.getOriginalFilename(), f.getInputStream());
    }

    @PutMapping("/{id}/agent")
    @PreAuthorize("hasAuthority('evaluations.rattacher')")
    public Vues.EvaluationQcmVue rattacher(@PathVariable Long id, @Valid @RequestBody Requetes.RattacherEvaluation r) { return service.rattacher(id, r); }

    @DeleteMapping("/{id}/agent")
    @PreAuthorize("hasAuthority('evaluations.rattacher')")
    public void detacher(@PathVariable Long id) { service.detacher(id); }
}
