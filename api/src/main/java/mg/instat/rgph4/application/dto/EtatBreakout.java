package mg.instat.rgph4.application.dto;

/**
 * État du breakout d'un dictionnaire dans CSWeb, tel que le renvoie breakout-status-webhook.php de CSWeb Community.
 * Les champs « cas traités » et suivants sont nuls quand la base cible n'est pas configurée ou injoignable.
 *
 * @param dernierCode code de sortie du dernier passage planifié (0 = succès, -1 = en cours), nul s'il n'y en a jamais eu
 */
public record EtatBreakout(String dictionnaire, boolean configure, String baseCible, boolean planifie, String planning,
                           String dernierPassage, String prochainPassage, Integer dernierCode,
                           long casTotal, Long casTraites, Long casEnAttente, String dernierTraitement) {}
