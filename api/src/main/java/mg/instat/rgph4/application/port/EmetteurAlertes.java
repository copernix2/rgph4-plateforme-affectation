package mg.instat.rgph4.application.port;

/** Canal d'envoi d'une alerte vers l'extérieur (courriel, webhook de messagerie) ; chaque implémentation est facultative. */
public interface EmetteurAlertes {
    /** Nom du canal, pour le journal. */
    String canal();
    /** Le canal est configuré et peut envoyer. */
    boolean actif();
    /** Envoie ; lève une exception en cas d'échec (le service appelant journalise et continue). */
    void envoyer(String sujet, String texte, java.util.List<String> destinataires);
}
