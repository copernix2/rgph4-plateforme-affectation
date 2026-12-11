package mg.instat.rgph4.application.dto;

import java.time.Instant;

/** Résultat d'un passage du breakout lancé par la plateforme (breakout-webhook.php de CSWeb Community). */
public record RelanceBreakout(String dictionnaire, Instant le, String motif, boolean ok, Integer codeSortie, Long dureeMs,
                              String journal, String message) {}
