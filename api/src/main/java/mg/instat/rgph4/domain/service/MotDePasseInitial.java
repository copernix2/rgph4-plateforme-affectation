package mg.instat.rgph4.domain.service;

import java.security.SecureRandom;

/**
 * Mot de passe initial d'un compte web créé par import (fichier des comptes, à la manière du team.xlsx de Kairos) :
 * tiré au hasard, sans caractères ambigus (0/O, 1/l/I), communiqué une seule fois dans le compte rendu de l'import,
 * puis à changer à la première connexion.
 */
public final class MotDePasseInitial {
    private MotDePasseInitial() {}

    public static final int LONGUEUR = 10;
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom ALEA = new SecureRandom();

    public static String generer() {
        StringBuilder sb = new StringBuilder(LONGUEUR);
        for (int i = 0; i < LONGUEUR; i++) sb.append(ALPHABET.charAt(ALEA.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
