package mg.instat.rgph4.domain.service;

import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Identifiants des comptes de tablette (chefs d'équipe et agents), convention du 01/12/2026 :
 * login numérique à 6 positions ZXXXYY, Z = phase, XXX = numéro d'équipe, YY = numéro de l'agent (00 = chef d'équipe).
 * Le mot de passe initial est numérique, tiré au hasard, et n'est communiqué qu'une fois (compte rendu d'import).
 */
public final class IdentifiantsTablette {
    private IdentifiantsTablette() {}

    public static final String CHEF = "00";
    public static final int LONGUEUR_MOT_DE_PASSE = 6;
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

    public static String motDePasse() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LONGUEUR_MOT_DE_PASSE; i++) sb.append(ALEA.nextInt(10));
        return sb.toString();
    }
}
