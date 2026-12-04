package mg.instat.rgph4.application.dto;

/**
 * État d'une source de reporting (base de breakout CSWeb, historique de synchronisation) : une panne ou une vue absente
 * doivent se voir dans l'interface au lieu de passer pour « aucune donnée ».
 */
public record SituationSource(Etat etat, String message) {
    public enum Etat { NON_CONFIGUREE, DISPONIBLE, VUE_ABSENTE, PANNE }

    public static final SituationSource NON_CONFIGUREE = new SituationSource(Etat.NON_CONFIGUREE, null);
    public static final SituationSource DISPONIBLE = new SituationSource(Etat.DISPONIBLE, null);

    /** Classe une erreur SQL : table ou vue manquante (contrat non posé) ou panne (connexion, droits). */
    public static SituationSource depuis(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        String min = m.toLowerCase();
        boolean absente = min.contains("doesn't exist") || min.contains("does not exist") || min.contains("unknown table") || min.contains("relation ") || min.contains("not found");
        return new SituationSource(absente ? Etat.VUE_ABSENTE : Etat.PANNE, m.length() > 200 ? m.substring(0, 200) : m);
    }
}
