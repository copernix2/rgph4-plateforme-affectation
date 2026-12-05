package mg.instat.rgph4.domain.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Freine la devinette de mots de passe : après « max » échecs sur une même clé (login ou adresse) dans la fenêtre,
 * les tentatives sont refusées jusqu'à la fin de la fenêtre. Compteur en mémoire : une instance d'API (le cas de la
 * plateforme) ; avec plusieurs instances, le compteur irait dans Redis.
 */
public class CompteurEchecsConnexion {

    private record Echecs(int nombre, Instant premier) {}

    private final int max;
    /** Seuil plus large pour une adresse (« @ip ») : plusieurs agents partagent souvent la même adresse publique (bureau, 4G). */
    private final int maxAdresse;
    private final Duration fenetre;
    private final Clock horloge;
    private final Map<String, Echecs> echecs = new ConcurrentHashMap<>();
    /** Clés liées (adresses ayant échoué sur un login) : levées avec le login lors d'un déblocage manuel. */
    private final Map<String, java.util.Set<String>> liees = new ConcurrentHashMap<>();

    public CompteurEchecsConnexion(int max, Duration fenetre, Clock horloge) { this(max, max * 5, fenetre, horloge); }

    public CompteurEchecsConnexion(int max, int maxAdresse, Duration fenetre, Clock horloge) {
        this.max = max; this.maxAdresse = maxAdresse; this.fenetre = fenetre; this.horloge = horloge;
    }

    private int maxPour(String cle) { return cle.startsWith("@") ? maxAdresse : max; }

    /** Temps restant du blocage si la clé a épuisé ses tentatives, sinon vide. */
    public Optional<Duration> blocage(String cle) {
        Echecs e = echecs.get(cle);
        if (e == null) return Optional.empty();
        Instant fin = e.premier().plus(fenetre);
        if (!horloge.instant().isBefore(fin)) { echecs.remove(cle); return Optional.empty(); }
        return e.nombre() >= maxPour(cle) ? Optional.of(Duration.between(horloge.instant(), fin)) : Optional.empty();
    }

    /** Enregistre un échec ; renvoie le nombre d'essais restants avant blocage. */
    public int echec(String cle) {
        Instant maintenant = horloge.instant();
        Echecs e = echecs.compute(cle, (k, v) -> v == null || !maintenant.isBefore(v.premier().plus(fenetre))
                ? new Echecs(1, maintenant) : new Echecs(v.nombre() + 1, v.premier()));
        return Math.max(0, maxPour(cle) - e.nombre());
    }

    /** Échec sur un login depuis une adresse : les deux clés sont comptées et l'adresse est liée au login. */
    public int echec(String cle, String cleLiee) {
        int restants = echec(cle);
        if (cleLiee != null) { echec(cleLiee); liees.computeIfAbsent(cle, k -> ConcurrentHashMap.newKeySet()).add(cleLiee); }
        return restants;
    }

    public void succes(String cle) { echecs.remove(cle); liees.remove(cle); }

    /** Lève le verrou d'une clé et des clés liées (déblocage manuel par un superviseur). */
    public boolean debloquer(String cle) {
        boolean leve = echecs.remove(cle) != null;
        java.util.Set<String> l = liees.remove(cle);
        if (l != null) l.forEach(echecs::remove);
        return leve;
    }

    /** Clés actuellement bloquées (login ou « @adresse ») avec la fin de leur blocage. */
    public Map<String, Instant> verrous() {
        Map<String, Instant> v = new java.util.TreeMap<>();
        echecs.forEach((cle, e) -> { if (e.nombre() >= maxPour(cle) && horloge.instant().isBefore(e.premier().plus(fenetre))) v.put(cle, e.premier().plus(fenetre)); });
        return v;
    }
}
