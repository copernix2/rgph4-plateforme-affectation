package mg.instat.rgph4.domain.service;

/**
 * Réponse au code de réinitialisation de la tablette. « Effacer la configuration » dans CARTO2027 affiche un code à
 * 4 chiffres tiré au hasard ; la réponse attendue = code + masque, chiffre par chiffre, sans retenue (4826 → 5147).
 * Le masque n'est écrit qu'ici côté plateforme (et sur une seule ligne dans l'appli mobile) : le changer ici et là-bas.
 */
public final class CodeTablette {

    /** Masque ajouté chiffre par chiffre, modulo 10. */
    public static final String MASQUE = "1321";

    private CodeTablette() {}

    /** Code à 4 chiffres ; espaces tolérés. */
    public static boolean valide(String code) {
        return code != null && code.replace(" ", "").matches("\\d{4}");
    }

    /** Réponse au code affiché par la tablette. */
    public static String reponse(String code) {
        if (!valide(code)) throw new IllegalArgumentException("Le code de la tablette compte 4 chiffres");
        String c = code.replace(" ", "");
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < 4; i++) r.append((c.charAt(i) - '0' + MASQUE.charAt(i) - '0') % 10);
        return r.toString();
    }
}
