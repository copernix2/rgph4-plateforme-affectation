package mg.instat.rgph4.domain.service.cspro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

/**
 * Lecture des cas que les tablettes CARTO2027 écrivent dans CSWeb (JSON compact de CSPro 8 : {"id":{…},"REC":{…}} ou un tableau
 * d'occurrences ; items à blanc absents). Décision d'Oumar du 07/12/2026 : ZD_DICT porte le découpage de la commune (clé équipe +
 * commune + n° de ZD) et REF_PREZD la clôture de la pré-ZD (items RP_CLOT*), tous deux remontant à la synchro du chef.
 */
public final class LectureCasTablette {
    private LectureCasTablette() {}

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Une ZD proposée par le chef. statut : 1 brouillon, 2 soumise, 3 validée, 4 rejetée ; supprimee = ZD_SUPPR 1 ou cas supprimé. */
    public record ZdLue(String equipe, String commune, String numero, int statut, int version, String par, Integer menages, Integer population,
                        List<String> ilots, boolean supprimee) {}

    /** Clôture saisie par le chef ; date au format AAMMJJHHMM. */
    public record ClotureLue(String equipe, String preZd, boolean cloturee, String date, String par, Integer ilots, Integer unites, Integer menages) {}

    public static Optional<ZdLue> zd(String texte, boolean casSupprime) {
        JsonNode r = lire(texte);
        if (r == null) return Optional.empty();
        JsonNode id = r.path("id"), rec = premier(r.path("ZD_REC"));
        String equipe = texte(id, "ZD_EQUIPE"), commune = texte(id, "ZD_COMMUNE"), num = texte(id, "ZD_NUM");
        if (equipe == null || commune == null || num == null || rec == null) return Optional.empty();
        List<String> ilots = new ArrayList<>();
        JsonNode il = r.path("ZD_ILOTS");
        for (JsonNode o : il.isArray() ? il : List.of(il)) {
            String c = texte(o, "ZDI_ILOT");
            if (c != null) ilots.add(c);
        }
        Integer suppr = entier(rec, "ZD_SUPPR");
        return Optional.of(new ZdLue(equipe, commune, num, Objects.requireNonNullElse(entier(rec, "ZD_STATUT"), 0), Objects.requireNonNullElse(entier(rec, "ZD_VERSION"), 0),
                texte(rec, "ZD_PAR"), entier(rec, "ZD_NB_MEN"), entier(rec, "ZD_NB_POP"), ilots, casSupprime || (suppr != null && suppr == 1)));
    }

    public static Optional<ClotureLue> cloture(String texte) {
        JsonNode r = lire(texte);
        if (r == null) return Optional.empty();
        JsonNode id = r.path("id"), rec = premier(r.path("RP_REC"));
        String equipe = texte(id, "RP_EQUIPE"), preZd = texte(id, "RP_PREZD");
        if (equipe == null || preZd == null || rec == null) return Optional.empty();
        Integer c = entier(rec, "RP_CLOTURE");
        JsonNode dn = rec.get("RP_CLOT_DATE"); // AAMMJJHHMM dépasse un int : lu en entier long
        Long d = dn == null || dn.isNull() ? null : dn.isNumber() ? Long.valueOf(dn.asLong()) : texte(rec, "RP_CLOT_DATE") == null ? null : Long.valueOf(texte(rec, "RP_CLOT_DATE").replaceAll("\\D", "").isEmpty() ? "0" : texte(rec, "RP_CLOT_DATE").replaceAll("\\D", ""));
        return Optional.of(new ClotureLue(equipe, preZd, c != null && c == 1, d == null || d == 0 ? null : String.format("%010d", d), texte(rec, "RP_CLOT_PAR"),
                entier(rec, "RP_CLOT_ILOTS"), entier(rec, "RP_CLOT_UD"), entier(rec, "RP_CLOT_MEN")));
    }

    /**
     * Épreuve de l'évaluation QCM (EVAL_DICT, 16/12/2026) : clé EV_EQUIPE (univers ZXXX, 0999 = compte démo) + EV_MATRICULE saisi par
     * l'agent (EV_CANDIDAT dans la première version) ; EV_LOGIN = compte de la tablette ; note = nombre de bonnes réponses sur nbQuestions ;
     * statut 1 en cours, 2 terminée, 3 temps écoulé.
     */
    public record EvaluationLue(String equipe, String matricule, String login, String nom, Integer note, Integer nbQuestions, int statut,
                                String debut, Integer duree, String formateur, List<QuestionLue> questions) {}

    /** Question de l'épreuve : n° de la banque, réponse donnée 1-4 (null = sans réponse), bonne réponse, point. */
    public record QuestionLue(int numero, Integer reponse, Integer attendu, Integer point) {}

    public static Optional<EvaluationLue> evaluation(String texte) {
        JsonNode r = lire(texte);
        if (r == null) return Optional.empty();
        JsonNode id = r.path("id");
        String equipe = texte(id, "EV_EQUIPE");
        String matricule = texte(id, "EV_MATRICULE");
        if (matricule == null) matricule = texte(id, "EV_CANDIDAT");
        if (equipe == null) return Optional.empty();
        // les items de l'épreuve sont dans le premier enregistrement qui porte EV_NOTE ou EV_NOM (nom variable selon le .dcf)
        JsonNode rec = null;
        for (Iterator<Map.Entry<String, JsonNode>> it = r.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> f = it.next();
            if (f.getKey().equals("id")) continue;
            JsonNode p = premier(f.getValue());
            if (p != null && p.isObject() && (p.has("EV_NOTE") || p.has("EV_NOM") || p.has("EV_STATUT") || p.has("EV_LOGIN"))) { rec = p; break; }
        }
        if (rec == null) rec = id;
        Integer statut = entier(rec, "EV_STATUT");
        List<QuestionLue> questions = new ArrayList<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = r.fields(); it.hasNext(); ) {
            JsonNode v = it.next().getValue();
            for (JsonNode o : v.isArray() ? v : List.of(v)) {
                Integer q = o.isObject() ? entier(o, "EV_Q_ID") : null;
                if (q != null && q > 0) questions.add(new QuestionLue(q, positif(entier(o, "EV_REPONSE")), positif(entier(o, "EV_ATTENDU")), entier(o, "EV_NOTE_Q")));
            }
        }
        return Optional.of(new EvaluationLue(equipe, matricule, texte(rec, "EV_LOGIN"), texte(rec, "EV_NOM"), entier(rec, "EV_NOTE"), entier(rec, "EV_NB_Q"),
                statut == null ? 0 : statut, texte(rec, "EV_DEBUT_TXT"), entier(rec, "EV_DUREE"), texte(rec, "EV_FORMATEUR"), questions));
    }

    private static Integer positif(Integer v) { return v == null || v <= 0 ? null : v; }

    private static JsonNode lire(String texte) {
        if (!DispositionCspro.estJson(texte)) return null;
        try { JsonNode n = JSON.readTree(texte); return n != null && n.isObject() ? n : null; } catch (Exception e) { return null; }
    }

    private static JsonNode premier(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return null;
        return n.isArray() ? (n.isEmpty() ? null : n.get(0)) : n;
    }

    private static String texte(JsonNode n, String item) {
        JsonNode v = n == null ? null : n.get(item);
        if (v == null || v.isNull()) return null;
        String s = v.asText().strip();
        return s.isEmpty() ? null : s;
    }

    private static Integer entier(JsonNode n, String item) {
        JsonNode v = n == null ? null : n.get(item);
        if (v == null || v.isNull()) return null;
        if (v.isNumber()) return v.asInt();
        try { return Integer.parseInt(v.asText().strip()); } catch (NumberFormatException e) { return null; }
    }
}
