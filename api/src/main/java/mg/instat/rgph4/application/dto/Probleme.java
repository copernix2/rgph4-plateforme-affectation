package mg.instat.rgph4.application.dto;

import java.time.Instant;

/** Problème technique constaté par la surveillance (sprint G16) : code stable, gravité, message lisible et date de première détection. */
public record Probleme(String code, Gravite gravite, String message, Instant depuis) {
    public enum Gravite { AVERTISSEMENT, CRITIQUE }
    public Probleme avecDepuis(Instant d) { return new Probleme(code, gravite, message, d); }
}
