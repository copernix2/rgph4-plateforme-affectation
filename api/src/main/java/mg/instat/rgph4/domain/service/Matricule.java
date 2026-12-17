package mg.instat.rgph4.domain.service;

import java.util.Locale;

/**
 * Matricule d'un agent recruté (alpha, 6 caractères au plus, décision d'Oumar du 17/12/2026 : item EV_MATRICULE a6 de l'évaluation QCM de CARTO2027). Il sert de clé
 * pour retrouver la note d'un agent : comparé sans espaces ni tirets, en majuscules.
 */
public final class Matricule {
    public static final int LONGUEUR_MAX = 6;

    private Matricule() {}

    /** Matricule normalisé, ou null s'il est vide ; lève IllegalArgumentException s'il est trop long ou contient autre chose que lettres et chiffres. */
    public static String normaliser(String saisi) {
        if (saisi == null) return null;
        String m = saisi.replaceAll("[\\s\\-_./]", "").toUpperCase(Locale.ROOT);
        if (m.isEmpty()) return null;
        if (m.length() > LONGUEUR_MAX) throw new IllegalArgumentException("matricule « " + saisi.strip() + " » trop long (" + LONGUEUR_MAX + " caractères au plus)");
        if (!m.matches("[A-Z0-9]+")) throw new IllegalArgumentException("matricule « " + saisi.strip() + " » : lettres et chiffres seulement");
        return m;
    }

    /** Comme normaliser, mais rend null au lieu de lever une exception (lecture des tablettes : une saisie illisible n'est rattachée à personne). */
    public static String lire(String saisi) {
        try { return normaliser(saisi); } catch (IllegalArgumentException e) { return null; }
    }
}
