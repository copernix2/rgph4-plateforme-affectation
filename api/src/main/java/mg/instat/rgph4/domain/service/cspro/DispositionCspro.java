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
     * Fusionne le texte d'un cas détenu par CSWeb avec la part de la plateforme : dans chaque ligne distante d'un enregistrement où la
     * plateforme a des items, seules les positions de ces items sont recopiées depuis la ligne de la plateforme ; tout le reste (réponses
     * du chef dans le même enregistrement, autres enregistrements) est gardé tel quel. Une ligne de la plateforme dont l'enregistrement
     * n'existe pas encore à distance est insérée (en tête). Un texte distant vide donne la part de la plateforme.
     */
    public String fusionner(String texteDistant, String textePlateforme, Set<String> itemsPlateforme) {
        int debutItems = 1 + ids.stream().mapToInt(Item::longueur).sum();
        Map<String, List<int[]>> plages = new HashMap<>(); // type d'enregistrement → [début, fin) de chaque item de la plateforme
        for (Enregistrement e : enregistrements) {
            int debut = debutItems;
            for (Item i : e.items()) {
                if (itemsPlateforme.contains(i.nom())) plages.computeIfAbsent(e.type(), k -> new ArrayList<>()).add(new int[]{debut, debut + i.longueur()});
                debut += i.longueur();
            }
        }
        if (plages.isEmpty()) throw new IllegalArgumentException("Aucun item " + itemsPlateforme + " dans le dictionnaire " + nom);
        if (texteDistant == null || texteDistant.isBlank()) return textePlateforme;
        Map<String, String> notres = new LinkedHashMap<>();
        for (String l : textePlateforme.split("\n", -1)) if (!l.isEmpty()) notres.putIfAbsent(l.substring(0, 1), l);
        List<String> lignes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (String l : texteDistant.split("\n", -1)) {
            if (l.isEmpty()) continue;
            String type = l.substring(0, 1);
            String notre = notres.get(type);
            if (notre != null && plages.containsKey(type)) {
                StringBuilder sb = new StringBuilder(l);
                for (int[] p : plages.get(type)) {
                    while (sb.length() < p[1]) sb.append(' ');
                    String v = notre.length() >= p[1] ? notre.substring(p[0], p[1]) : String.format("%-" + (p[1] - p[0]) + "s", notre.length() > p[0] ? notre.substring(p[0]) : "");
                    sb.replace(p[0], p[1], v);
                }
                l = sb.toString();
                vus.add(type);
            }
            lignes.add(l);
        }
        List<String> manquantes = new ArrayList<>();
        for (Map.Entry<String, String> n : notres.entrySet()) if (plages.containsKey(n.getKey()) && !vus.contains(n.getKey())) manquantes.add(n.getValue());
        lignes.addAll(0, manquantes);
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
