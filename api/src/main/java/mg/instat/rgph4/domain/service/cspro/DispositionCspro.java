package mg.instat.rgph4.domain.service.cspro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Disposition d'un dictionnaire CSPro : sert à écrire un cas tel que CSEntry 8 l'échange avec CSWeb (constat du 06/12/2026 : la
 * tablette refuse le format texte 7.x avec « JSON parsing error »). Le contenu du niveau (« level-1 » de l'API CSWeb) est un JSON
 * compact : {"id":{identifiants}, "ENREGISTREMENT":{items} ou [{items}…] si le dictionnaire en admet plusieurs}. Les items
 * numériques sont des nombres (décimales selon le dictionnaire), les alpha des chaînes sans espaces de fin, les items à blanc sont
 * absents ; voir SyncCaseV2JsonWriter dans les sources de CSPro. La clé du cas (caseids) reste la concaténation à largeur fixe des
 * identifiants. Les largeurs servent encore à refuser une valeur qui ne tiendrait pas dans l'item.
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

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Le JSON du niveau est un objet : un texte qui ne commence pas par « { » est un cas de l'ancien format texte, illisible pour CSEntry 8. */
    public static boolean estJson(String texte) {
        return texte != null && texte.stripLeading().startsWith("{");
    }

    /** Contenu complet d'un cas (JSON compact du niveau) : les identifiants puis, dans l'ordre du dictionnaire, les enregistrements fournis. */
    public String cas(Map<String, ?> valeursIds, List<Ligne> lignes) {
        cle(valeursIds); // contrôle de la largeur des identifiants
        ObjectNode racine = JSON.createObjectNode();
        ObjectNode id = racine.putObject("id");
        for (Item i : ids) { JsonNode v = valeur(i, valeursIds.get(i.nom()), true); if (v != null) id.set(i.nom(), v); }
        Map<String, List<Ligne>> parEnregistrement = new LinkedHashMap<>();
        for (Ligne l : lignes) { enregistrement(l.enregistrement()); parEnregistrement.computeIfAbsent(l.enregistrement(), k -> new ArrayList<>()).add(l); }
        for (Enregistrement e : enregistrements) {
            List<Ligne> ls = parEnregistrement.get(e.nom());
            if (ls == null) continue;
            if (ls.size() > e.maximum()) throw new IllegalArgumentException(e.nom() + " : plus de " + e.maximum() + " occurrence(s) dans le dictionnaire " + nom);
            if (e.maximum() > 1) { ArrayNode a = racine.putArray(e.nom()); for (Ligne l : ls) a.add(objet(e, l.valeurs())); }
            else racine.set(e.nom(), objet(e, ls.get(0).valeurs()));
        }
        return racine.toString();
    }

    private static ObjectNode objet(Enregistrement e, Map<String, ?> valeurs) {
        ObjectNode o = JSON.createObjectNode();
        for (Item i : e.items()) { JsonNode v = valeur(i, valeurs.get(i.nom()), false); if (v != null) o.set(i.nom(), v); }
        return o;
    }

    /** Valeur JSON d'un item (null à blanc) : chaîne sans espaces de fin pour un alpha (tronquée, sauf identifiant), nombre sinon. */
    static JsonNode valeur(Item i, Object valeur, boolean strict) {
        String v = valeur == null ? "" : String.valueOf(valeur).strip();
        if (v.isEmpty()) return null;
        if (i.alpha()) {
            if (v.length() > i.longueur()) {
                if (strict) throw new IllegalArgumentException(i.nom() + " : « " + v + " » dépasse " + i.longueur() + " caractère(s)");
                v = v.substring(0, i.longueur()).stripTrailing();
            }
            return JSON.getNodeFactory().textNode(v);
        }
        BigDecimal n = new BigDecimal(v.replace(',', '.')).setScale(i.decimales(), RoundingMode.HALF_UP);
        if (n.toPlainString().length() > i.longueur()) throw new IllegalArgumentException(i.nom() + " : " + v + " dépasse " + i.longueur() + " position(s)");
        return i.decimales() > 0 ? JSON.getNodeFactory().numberNode(n) : JSON.getNodeFactory().numberNode(n.longValueExact());
    }

    private static ObjectNode lire(String texte) {
        try {
            JsonNode n = JSON.readTree(texte);
            if (!(n instanceof ObjectNode o)) throw new IllegalArgumentException("cas CSPro attendu en JSON");
            return o;
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("cas CSPro illisible : " + ex.getMessage());
        }
    }

    /** Les occurrences d'un enregistrement dans un cas lu : tableau ou objet unique (CSEntry écrit un objet quand le maximum est 1). */
    private static List<ObjectNode> occurrences(JsonNode n) {
        List<ObjectNode> l = new ArrayList<>();
        if (n instanceof ArrayNode a) { for (JsonNode x : a) if (x instanceof ObjectNode o) l.add(o); }
        else if (n instanceof ObjectNode o) l.add(o);
        return l;
    }

    /**
     * Fusionne le cas détenu par CSWeb avec la part de la plateforme : dans chaque occurrence distante d'un enregistrement où la plateforme
     * a des items, seuls ces items sont recopiés (posés ou retirés) depuis l'occurrence de la plateforme ; tout le reste (réponses du chef
     * dans le même enregistrement, autres enregistrements, identifiants) est gardé tel quel. Un enregistrement de la plateforme absent à
     * distance est ajouté. Un cas distant vide, ou encore à l'ancien format texte, est remplacé par la part de la plateforme.
     */
    public String fusionner(String texteDistant, String textePlateforme, Set<String> itemsPlateforme) {
        return fusionner(texteDistant, textePlateforme, itemsPlateforme, Map.of());
    }

    /**
     * Comme {@link #fusionner(String, String, Set)}, avec des enregistrements « pré-remplis » (enregistrement → item clé de l'occurrence,
     * ex. COM2 → COM22A, décision du 07/12/2026) : la plateforme propose des lignes que le chef complète sur la tablette. Les occurrences
     * distantes sont toutes gardées, dans leur ordre ; une ligne de la plateforme dont la clé existe déjà ne fait que remplir les items de
     * la plateforme restés à blanc ; une ligne nouvelle est ajoutée en fin (dans la limite du maximum). Rien n'est jamais retiré.
     */
    public String fusionner(String texteDistant, String textePlateforme, Set<String> itemsPlateforme, Map<String, String> clesOccurrences) {
        List<Enregistrement> concernes = enregistrements.stream().filter(e -> e.items().stream().anyMatch(i -> itemsPlateforme.contains(i.nom()))).toList();
        if (concernes.isEmpty()) throw new IllegalArgumentException("Aucun item " + itemsPlateforme + " dans le dictionnaire " + nom);
        if (!estJson(texteDistant)) return textePlateforme;
        ObjectNode distant = lire(texteDistant), notre = lire(textePlateforme);
        if (!distant.has("id") && notre.has("id")) distant.set("id", notre.get("id"));
        for (Enregistrement e : concernes) {
            JsonNode n = notre.get(e.nom());
            String cleOcc = clesOccurrences.get(e.nom());
            if (cleOcc != null) { preRemplir(distant, e, n, cleOcc, itemsPlateforme); continue; }
            // enregistrement entièrement rédigé par la plateforme (fokontany, localités de REF_PREZD) : remplacé tel quel, occurrences comprises
            if (e.items().stream().allMatch(i -> itemsPlateforme.contains(i.nom()))) {
                if (n == null) distant.remove(e.nom()); else distant.set(e.nom(), n);
                continue;
            }
            if (n == null) continue;
            if (!distant.has(e.nom())) { distant.set(e.nom(), n); continue; }
            List<ObjectNode> leurs = occurrences(distant.get(e.nom())), notres = occurrences(n);
            for (int k = 0; k < notres.size(); k++) {
                if (k >= leurs.size()) {
                    if (distant.get(e.nom()) instanceof ArrayNode a) a.add(notres.get(k));
                    continue;
                }
                for (Item i : e.items()) {
                    if (!itemsPlateforme.contains(i.nom())) continue;
                    JsonNode v = notres.get(k).get(i.nom());
                    if (v == null) leurs.get(k).remove(i.nom()); else leurs.get(k).set(i.nom(), v);
                }
            }
        }
        return distant.toString();
    }

    private static void preRemplir(ObjectNode distant, Enregistrement e, JsonNode notre, String cle, Set<String> itemsPlateforme) {
        if (notre == null) return;
        if (!distant.has(e.nom()) || occurrences(distant.get(e.nom())).isEmpty()) { distant.set(e.nom(), notre); return; }
        ArrayNode leurs;
        if (distant.get(e.nom()) instanceof ArrayNode a) leurs = a;
        else { leurs = JSON.createArrayNode(); leurs.add(distant.get(e.nom())); distant.set(e.nom(), leurs); }
        for (ObjectNode o : occurrences(notre)) {
            JsonNode k = o.get(cle);
            ObjectNode meme = null;
            for (ObjectNode l : occurrences(leurs)) if (k != null && k.asText().equals(l.path(cle).asText(null))) { meme = l; break; }
            if (meme == null) { if (leurs.size() < e.maximum()) leurs.add(o); continue; }
            for (Item i : e.items()) {
                if (!itemsPlateforme.contains(i.nom()) || meme.has(i.nom()) || !o.has(i.nom())) continue;
                meme.set(i.nom(), o.get(i.nom()));
            }
        }
    }

    /** Une ligne d'un cas : enregistrement et valeurs par nom d'item (les items absents restent à blanc). */
    public record Ligne(String enregistrement, Map<String, ?> valeurs) {}

    /** Remplace la valeur d'un item dans un cas déjà écrit (toutes les occurrences de son enregistrement) ; une valeur à blanc retire l'item. */
    public String remplacer(String texte, String nomItem, Object valeur) {
        for (Enregistrement e : enregistrements) {
            for (Item i : e.items()) {
                if (!i.nom().equals(nomItem)) continue;
                ObjectNode racine = lire(texte);
                JsonNode v = valeur(i, valeur, false);
                for (ObjectNode o : occurrences(racine.get(e.nom()))) { if (v == null) o.remove(nomItem); else o.set(nomItem, v); }
                return racine.toString();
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
