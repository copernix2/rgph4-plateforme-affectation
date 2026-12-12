package mg.instat.rgph4.presentation.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.service.ServiceCloturePhase;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Sprint G4 : clôture de la phase de formation (phase 0), réservée à l'admin. */
@Tag(name = "Phases")
@RestController
@RequestMapping("/api/phases/formation")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('systeme.gerer')")
public class ControleurPhases {

    private final ServiceCloturePhase service;

    @GetMapping
    public Vues.ApercuPhaseFormation apercu() { return service.apercu(); }

    @PostMapping("/clore")
    public Vues.BilanPhaseFormation clore() { return service.clore(); }
}
