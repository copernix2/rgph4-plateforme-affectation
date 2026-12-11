package mg.instat.rgph4.application.port;

import mg.instat.rgph4.application.dto.EtatBreakout;
import mg.instat.rgph4.application.dto.RelanceBreakout;

import java.util.Collection;
import java.util.List;

/**
 * Pilotage du breakout de CSWeb (copie des cas dans la base relationnelle lue par le reporting). L'implémentation passe par les
 * webhooks à jeton de CSWeb Community (breakout-webhook.php, breakout-status-webhook.php).
 */
public interface PasserelleBreakout {
    /** Les webhooks sont branchés (URL et jeton renseignés). */
    boolean actif();
    /** Lance un passage et attend sa fin (5 minutes au plus côté CSWeb) ; ne lève pas d'exception, l'échec est dans le résultat. */
    RelanceBreakout relancer(String dictionnaire, String motif);
    /** État des dictionnaires demandés ; lève une exception si CSWeb ne répond pas ou refuse le jeton. */
    List<EtatBreakout> etats(Collection<String> dictionnaires);
}
