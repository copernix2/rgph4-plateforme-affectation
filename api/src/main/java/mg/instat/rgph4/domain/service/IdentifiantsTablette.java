package mg.instat.rgph4.domain.service;

import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Identifiants des comptes de tablette (chefs d'équipe et agents), convention du 01/12/2026 :
 * login numérique à 6 positions ZXXXYY, Z = phase, XXX = numéro d'équipe, YY = numéro de l'agent (00 = chef d'équipe).
 * Le login est généré à l'entrée dans une équipe ; le mot de passe est un code numérique à 4 chiffres tiré au hasard,
 * communiqué une seule fois.
 */
public final class IdentifiantsTablette {
    private IdentifiantsTablette() {}

    public static final String CHEF = "00";
    /** Mot de passe de tablette : code numérique à 4 chiffres (décision d'Oumar du 03/12/2026). */
    public static final int LONGUEUR_MOT_DE_PASSE = 4;
    private static final Pattern LOGIN = Pattern.compile("^([0-9])([0-9]{3})([0-9]{2})$");
    private static final SecureRandom ALEA = new SecureRandom();

    /** Numéro d'équipe XXX à partir du code d'équipe : ses chiffres, complétés à gauche (EQ-7 → 007, 012 → 012). */
    public static String numeroEquipe(String codeEquipe) {
        String chiffres = codeEquipe.replaceAll("[^0-9]", "");
        if (chiffres.isEmpty() || chiffres.length() > 3) {
            throw new IllegalArgumentException("Le code d'équipe « " + codeEquipe + " » doit contenir de 1 à 3 chiffres (numéro d'équipe XXX du login)");
        }
        return String.format("%03d", Integer.parseInt(chiffres));
    }

    /**
     * Univers de synchronisation d'une équipe (règle d'Oumar du 04/12/2026) : ZXXX = phase + numéro d'équipe, préfixe commun
     * à tous les logins de l'équipe. C'est la clé de synchronisation CSPro (syncdata) pour l'ensemble des dictionnaires, et le
     * nom du dossier CSWeb qui porte tout ce que la plateforme envoie à l'équipe (RGPH4/equipes/ZXXX/).
     */
    public static String univers(int phase, String codeEquipe) {
        if (phase < 0 || phase > 9) throw new IllegalArgumentException("La phase doit être un chiffre de 0 à 9");
        return phase + numeroEquipe(codeEquipe);
    }

    public static String login(int phase, String codeEquipe, String numeroAgent) {
        if (phase < 0 || phase > 9) throw new IllegalArgumentException("La phase doit être un chiffre de 0 à 9");
        if (!numeroAgent.matches("[0-9]{2}")) throw new IllegalArgumentException("Le numéro d'agent doit avoir deux chiffres (00 pour le chef)");
        return phase + numeroEquipe(codeEquipe) + numeroAgent;
    }

    /** Numéro YY d'un login conforme, ou null. */
    public static String numeroAgent(String login) {
        Matcher m = LOGIN.matcher(login);
        return m.matches() ? m.group(3) : null;
    }

    public static boolean estLoginTablette(String login, int phase, String codeEquipe) {
        Matcher m = LOGIN.matcher(login);
        return m.matches() && m.group(1).equals(String.valueOf(phase)) && m.group(2).equals(numeroEquipe(codeEquipe));
    }

    /** Code d'équipe XXX suivant : 1 + le plus grand numéro déjà attribué dans la phase. */
    public static String codeEquipeSuivant(java.util.Collection<String> codesExistants) {
        int max = 0;
        for (String c : codesExistants) {
            String chiffres = c.replaceAll("[^0-9]", "");
            if (!chiffres.isEmpty() && chiffres.length() <= 3) max = Math.max(max, Integer.parseInt(chiffres));
        }
        if (max >= 999) throw new IllegalArgumentException("Plus de numéro d'équipe disponible (999 au plus)");
        return String.format("%03d", max + 1);
    }

    /** Numéro d'agent YY suivant (01…99) d'après les logins déjà attribués dans l'équipe, retirés compris. */
    public static String numeroAgentSuivant(java.util.Collection<String> logins, int phase, String codeEquipe) {
        int max = 0;
        for (String l : logins) {
            if (l == null || !estLoginTablette(l, phase, codeEquipe)) continue;
            max = Math.max(max, Integer.parseInt(numeroAgent(l)));
        }
        if (max >= 99) throw new IllegalArgumentException("Plus de numéro d'agent disponible dans l'équipe " + codeEquipe);
        return String.format("%02d", max + 1);
    }

    public static String motDePasse() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LONGUEUR_MOT_DE_PASSE; i++) sb.append(ALEA.nextInt(10));
        return sb.toString();
    }
}
