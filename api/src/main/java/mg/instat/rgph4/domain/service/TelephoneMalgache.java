package mg.instat.rgph4.domain.service;

import java.util.regex.Pattern;

/**
 * Numéro de téléphone malgache saisi sans indicatif pays (+261 refusé) : 10 chiffres, mobile 032 à 039 (ex. 034 12 345 67)
 * ou fixe 020. Les espaces, points et tirets de présentation sont retirés ; le numéro est conservé sur 10 chiffres.
 */
public final class TelephoneMalgache {
    private TelephoneMalgache() {}

    private static final Pattern FORMAT = Pattern.compile("^0(3[2-9]|20)[0-9]{7}$");
    public static final String MESSAGE = "numéro malgache attendu sans indicatif : 10 chiffres commençant par 032 à 039 (ou 020), ex. 0341234567";

    /** Numéro normalisé, null si vide ; IllegalArgumentException si le format n'est pas malgache. */
    public static String normaliser(String saisi) {
        if (saisi == null || saisi.isBlank()) return null;
        String n = saisi.replaceAll("[\\s.\\-/()]", "");
        if (n.startsWith("+") || n.startsWith("00") || n.startsWith("261")) {
            throw new IllegalArgumentException("Téléphone « " + saisi + " » : retirez l'indicatif +261, " + MESSAGE);
        }
        if (!FORMAT.matcher(n).matches()) throw new IllegalArgumentException("Téléphone « " + saisi + " » invalide : " + MESSAGE);
        return n;
    }
}
