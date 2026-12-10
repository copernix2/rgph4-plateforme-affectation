package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Probleme;

import java.time.Instant;
import java.util.List;

/** Service qui apporte ses propres problèmes à la surveillance technique (ex. le breakout CSWeb). */
public interface ContributeurSurveillance {
    List<Probleme> problemes(Instant maintenant);
}
