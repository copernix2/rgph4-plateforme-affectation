package mg.instat.rgph4.domain.service.cspro;

import java.util.UUID;

/**
 * Un cas CSPro à écrire dans CSWeb : identifiant stable (déduit du dictionnaire et de la clé, pour que chaque nouvelle version
 * remplace la précédente), clé, libellé, contenu du niveau (JSON compact CSPro 8, voir DispositionCspro), indicateur de suppression et révision de l'horloge vectorielle
 * de la plateforme (incrémentée à chaque envoi : CSWeb ne garde une mise à jour que si son horloge dépasse celle qu'il connaît).
 */
public record CasCspro(UUID id, String cle, String libelle, String texte, boolean supprime, int revision,
                       java.util.List<java.util.Map<String, Object>> horloge) {

    public CasCspro(UUID id, String cle, String libelle, String texte, boolean supprime, int revision) {
        this(id, cle, libelle, texte, supprime, revision, null);
    }

    /** Appareil déclaré à CSWeb pour les cas écrits par la plateforme (entrée de l'horloge vectorielle et historique de synchro). */
    public static final String APPAREIL = "plateforme";

    /** Un cas tel que CSWeb le détient : son guid, son texte et son horloge vectorielle (tous appareils). */
    /** Cas lu dans CSWeb ; supprime = cas marqué supprimé par son dernier rédacteur. */
    public record Distant(UUID id, String texte, java.util.List<java.util.Map<String, Object>> horloge, boolean supprime) {
        public Distant(UUID id, String texte, java.util.List<java.util.Map<String, Object>> horloge) { this(id, texte, horloge, false); }
    }

    public static UUID identifiant(String dictionnaire, String cle) {
        return UUID.nameUUIDFromBytes((dictionnaire + "|" + cle).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
