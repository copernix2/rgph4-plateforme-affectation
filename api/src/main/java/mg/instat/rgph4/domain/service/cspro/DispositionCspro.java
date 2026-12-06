package mg.instat.rgph4.domain.service.cspro;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Disposition d'un dictionnaire CSPro (positions relatives) : sert à écrire un cas au format texte, tel que CSWeb le stocke et
 * que l'application des tablettes le relit. Une ligne par enregistrement : type d'enregistrement (1 caractère), identifiants
 * du niveau, puis les items de l'enregistrement à largeur fixe (alpha cadré à gauche, numérique cadré à droite ou complété
 * de zéros, décimales avec le point). Mêmes règles que le script importer_referentiels.py de CARTO2027.
 */
public record DispositionCspro(String nom, List<Item> ids, List<Enregistrement> enregistrements) {

    public record Item(String nom, int longueur, boolean alpha, int decimales, boolean zeroFill) {}
    public record Enregistrement(String nom, String type, int maximum, List<Item> items) {}

    public Enregistrement enregistrement(String nom) {
        return enregistrements.stream().filter(e -> e.nom().equals(nom)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Enregistrement " + nom + " absent du dictionnaire " + this.nom));
    }

    public boolean aItem(String nomItem) {
        return enregistrements.stream().anyMatch(e -> e.items().stream().anyMatch(i -> i.nom().equals(nomItem)));
    }

    /** Clé du cas (caseids CSWeb) : les identifiants concaténés, à largeur fixe. Un identifiant trop long est une erreur, jamais tronqué. */
    public String cle(Map<String, ?> valeursIds) {
        StringBuilder sb = new StringBuilder();
        for (Item i : ids) sb.append(champ(i, valeursIds.get(i.nom()), true));
        return sb.toString();
    }

    /** Texte complet d'un cas : une ligne par enregistrement fourni, dans l'ordre fourni. */
    public String cas(Map<String, ?> valeursIds, List<Ligne> lignes) {
        String cle = cle(valeursIds);
        Map<String, Integer> occurrences = new HashMap<>();
        StringJoiner sj = new StringJoiner("\n");
        for (Ligne l : lignes) {
            Enregistrement e = enregistrement(l.enregistrement());
            int n = occurrences.merge(e.nom(), 1, Integer::sum);
            if (n > e.maximum()) throw new IllegalArgumentException(e.nom() + " : plus de " + e.maximum() + " occurrence(s) dans le dictionnaire " + nom);
            StringBuilder sb = new StringBuilder(e.type()).append(cle);
            for (Item i : e.items()) sb.append(champ(i, l.valeurs().get(i.nom()), false));
            sj.add(sb.toString());
        }
        return sj.toString();
    }

    /**
     * Fusionne le texte d'un cas détenu par CSWeb avec la part de la plateforme : les lignes des enregistrements que la plateforme
     * rédige sont remplacées par les siennes (à la place de la première d'entre elles, sinon en tête), toutes les autres lignes
     * (questionnaire rempli par le chef sur la tablette) sont gardées telles quelles. Un texte distant vide donne la part de la plateforme.
     */
    public String fusionner(String texteDistant, String textePlateforme, Set<String> enregistrementsPlateforme) {
        Set<String> types = new HashSet<>();
        for (Enregistrement e : enregistrements) if (enregistrementsPlateforme.contains(e.nom())) types.add(e.type());
        if (types.isEmpty()) throw new IllegalArgumentException("Aucun enregistrement " + enregistrementsPlateforme + " dans le dictionnaire " + nom);
        if (texteDistant == null || texteDistant.isBlank()) return textePlateforme;
        List<String> lignes = new ArrayList<>();
        boolean inseree = false;
        for (String l : texteDistant.split("\n", -1)) {
            if (!l.isEmpty() && types.contains(l.substring(0, 1))) {
                if (!inseree) { lignes.add(textePlateforme); inseree = true; }
                continue;
            }
            if (!l.isEmpty()) lignes.add(l);
        }
        if (!inseree) lignes.add(0, textePlateforme);
        return String.join("\n", lignes);
    }

    /** Une ligne d'un cas : enregistrement et valeurs par nom d'item (les items absents restent à blanc). */
    public record Ligne(String enregistrement, Map<String, ?> valeurs) {}

    /** Remplace la valeur d'un item dans le texte d'un cas déjà écrit (toutes les lignes de son enregistrement). */
    public String remplacer(String texte, String nomItem, Object valeur) {
        for (Enregistrement e : enregistrements) {
            int debut = 1 + ids.stream().mapToInt(Item::longueur).sum();
            for (Item i : e.items()) {
                if (i.nom().equals(nomItem)) {
                    String v = champ(i, valeur, false);
                    StringJoiner sj = new StringJoiner("\n");
                    for (String ligne : texte.split("\n", -1)) {
                        if (ligne.startsWith(e.type()) && ligne.length() >= debut + i.longueur()) {
                            ligne = ligne.substring(0, debut) + v + ligne.substring(debut + i.longueur());
                        }
                        sj.add(ligne);
                    }
                    return sj.toString();
                }
                debut += i.longueur();
            }
        }
        throw new IllegalArgumentException("Item " + nomItem + " absent du dictionnaire " + nom);
    }

    /** Valeur d'un item à largeur fixe ; strict = jamais tronqué (identifiants). */
    static String champ(Item i, Object valeur, boolean strict) {
        String v = valeur == null ? "" : String.valueOf(valeur).strip();
        int lg = i.longueur();
        if (i.alpha()) {
            if (v.length() > lg) {
                if (strict) throw new IllegalArgumentException(i.nom() + " : « " + v + " » dépasse " + lg + " caractère(s)");
                v = v.substring(0, lg);
            }
            return String.format("%-" + lg + "s", v);
        }
        if (v.isEmpty()) return " ".repeat(lg);
        String txt;
        if (i.decimales() > 0) {
            txt = new BigDecimal(v.replace(',', '.')).setScale(i.decimales(), RoundingMode.HALF_UP).toPlainString();
        } else {
            txt = new BigDecimal(v.replace(',', '.')).setScale(0, RoundingMode.HALF_UP).toPlainString();
        }
        if (txt.length() > lg) throw new IllegalArgumentException(i.nom() + " : " + v + " dépasse " + lg + " position(s)");
        if (i.zeroFill() && i.decimales() == 0 && !txt.startsWith("-")) return "0".repeat(lg - txt.length()) + txt;
        return String.format("%" + lg + "s", txt);
    }
}
