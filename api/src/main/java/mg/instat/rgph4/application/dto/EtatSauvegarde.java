package mg.instat.rgph4.application.dto;

import java.time.Instant;

/** Dernière sauvegarde telle qu'écrite par deploy/scripts/sauvegarder.sh (sprint G14). */
public record EtatSauvegarde(Instant date, boolean ok, String taille, boolean horsSite, boolean chiffree, String message) {}
