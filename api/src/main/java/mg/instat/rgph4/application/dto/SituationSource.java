package mg.instat.rgph4.application.dto;

/**
 * État d'une source de reporting (base de breakout CSWeb, historique de synchronisation) : une panne ou une vue absente
 * doivent se voir dans l'interface au lieu de passer pour « aucune donnée ».
 */
public record SituationSource(Etat etat, String message) {
    public enum Etat { NON_CONFIGUREE, DISPONIBLE, VUE_ABSENTE, PANNE }

    public static final SituationSource NON_CONFIGUREE = new SituationSource(Etat.NON_CONFIGUREE, null);
    public static final SituationSource DISPONIBLE = new SituationSource(Etat.DISPONIBLE, null);

    /**
     * Classe une erreur SQL : table ou vue manquante (contrat non posé) ou panne (connexion, droits). Le message utile
     * (« relation "v_x" does not exist ») est souvent dans la cause, derrière un « bad SQL grammar » générique :
     * on parcourt donc la chaîne des causes et on retient le message le plus profond.
     */
    public static SituationSource depuis(Exception e) {
        boolean absente = false;
        String m = null;
        for (Throwable t = e; t != null && t != t.getCause(); t = t.getCause()) {
            if (t.getMessage() != null && !t.getMessage().isBlank()) m = t.getMessage();
            if (t instanceof java.sql.SQLException sql && sql.getSQLState() != null && VUE_ABSENTE_SQLSTATES.contains(sql.getSQLState())) absente = true;
            String min = t.getMessage() == null ? "" : t.getMessage().toLowerCase();
            if (min.contains("doesn't exist") || min.contains("does not exist") || min.contains("unknown table") || min.contains("relation ") || min.contains("not found")) absente = true;
        }
        if (m == null) m = e.getClass().getSimpleName();
        return new SituationSource(absente ? Etat.VUE_ABSENTE : Etat.PANNE, m.length() > 200 ? m.substring(0, 200) : m);
    }

    /** 42P01 : relation inexistante (PostgreSQL) ; 42S02 : table de base ou vue introuvable (MySQL, standard). */
    private static final java.util.Set<String> VUE_ABSENTE_SQLSTATES = java.util.Set.of("42P01", "42S02");
}
