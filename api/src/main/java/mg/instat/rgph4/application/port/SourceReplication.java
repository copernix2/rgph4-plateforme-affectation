package mg.instat.rgph4.application.port;

import mg.instat.rgph4.application.dto.EtatReplication;

import java.util.Optional;

/** Lecture de l'état de la réplication PostgreSQL (sprint G15) ; vide si la base est injoignable. */
public interface SourceReplication {
    Optional<EtatReplication> etat();
}
