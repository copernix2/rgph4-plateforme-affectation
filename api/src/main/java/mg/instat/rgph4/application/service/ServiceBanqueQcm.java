package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.LecteurTableaux;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.QuestionQcm;
import mg.instat.rgph4.domain.repository.QuestionQcmRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.Clock;
import java.util.*;

/**
 * Banque de questions de l'évaluation QCM (17/12/2026) : la même que celle des tablettes (qcm\banque_qcm.xlsx de CARTO2027), importée
 * telle quelle (.xlsx, feuille « questions ») ou en CSV. La plateforme s'en sert pour afficher, sous chaque note, le texte des
 * questions réussies et ratées : la tablette n'envoie que le n° de la question et les codes de réponse. Un n° ne doit jamais changer
 * de question. L'import met à jour les questions du fichier et garde les autres (une épreuve passée peut encore s'y référer).
 */
@Service
public class ServiceBanqueQcm {

    public static final String FEUILLE = "questions";
    /** Modèle CSV (GET /api/referentiel/modeles/qcm) ; le classeur banque_qcm.xlsx du mobile est accepté tel quel. */
    public static final String MODELE = "numero;theme;question;reponse_a;reponse_b;reponse_c;reponse_d;bonne;active\n"
            + "1;Identifiants;\"Dans l'identifiant ZXXXYY, que représente le premier chiffre (Z) ?\";Le numéro de l'agent;Le district;La région;\"La phase : 0 = formation, 1 = terrain\";D;1\n"
            + "2;Carte;Que montre le contour bleu sur la carte de la pré-ZD ?;Une route;Un îlot de collecte;La limite de la commune;Un cours d'eau;B;1\n";

    private final QuestionQcmRepository questions;
    private final LecteurTableaux lecteur;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final Clock horloge;

    public ServiceBanqueQcm(QuestionQcmRepository questions, LecteurTableaux lecteur, UtilisateurCourant courant, ServiceJournal journal, Clock horloge) {
        this.questions = questions; this.lecteur = lecteur; this.courant = courant; this.journal = journal; this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public List<Vues.QuestionQcmVue> lister() {
        return questions.findAllByOrderByNumero().stream().map(ServiceBanqueQcm::vue).toList();
    }

    static Vues.QuestionQcmVue vue(QuestionQcm q) {
        return new Vues.QuestionQcmVue(q.getNumero(), q.getTheme(), q.getLibelle(), q.getReponseA(), q.getReponseB(), q.getReponseC(), q.getReponseD(),
                q.getBonne(), q.isActive());
    }

    /** Importe la banque ; tout ou rien : une ligne en erreur annule l'import et toutes les erreurs sont rendues. */
    @Transactional
    public Vues.ResultatImportQcm importer(String nomFichier, InputStream contenu) throws IOException {
        List<List<String>> lignes;
        try { lignes = lecteur.lire(nomFichier, contenu, FEUILLE); }
        catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
        catch (IOException | RuntimeException e) { throw ErreurMetier.invalide("Fichier illisible : enregistrez la banque au format .xlsx ou CSV"); }
        int iEntete = -1;
        for (int i = 0; i < Math.min(lignes.size(), 10) && iEntete < 0; i++) if (colonnes(lignes.get(i)).containsKey("numero")) iEntete = i;
        if (iEntete < 0) throw ErreurMetier.invalide("En-tête introuvable : la première ligne doit porter les colonnes N°, Thème, Question, Réponse A à D, Bonne réponse, Active (voir le modèle)");
        Map<String, Integer> col = colonnes(lignes.get(iEntete));
        for (String c : List.of("question", "reponse_a", "reponse_b", "bonne"))
            if (!col.containsKey(c)) throw ErreurMetier.invalide("Colonne « " + c + " » absente de l'en-tête (voir le modèle)");
        List<String> erreurs = new ArrayList<>();
        Map<Integer, QuestionQcm> lues = new LinkedHashMap<>();
        for (int i = iEntete + 1; i < lignes.size(); i++) {
            List<String> l = lignes.get(i);
            if (l.stream().allMatch(String::isBlank)) continue;
            int n = i + 1;
            String num = cel(l, col, "numero"), lib = cel(l, col, "question");
            Integer numero;
            try { numero = Integer.valueOf(num); } catch (NumberFormatException e) { erreurs.add("ligne " + n + " : N° « " + num + " » n'est pas un nombre"); continue; }
            if (numero < 1 || numero > 999) { erreurs.add("ligne " + n + " : N° " + numero + " hors de 1 à 999"); continue; }
            if (lues.containsKey(numero)) { erreurs.add("ligne " + n + " : N° " + numero + " en double"); continue; }
            if (lib.isEmpty()) { erreurs.add("ligne " + n + " : question vide"); continue; }
            String[] rep = {cel(l, col, "reponse_a"), cel(l, col, "reponse_b"), cel(l, col, "reponse_c"), cel(l, col, "reponse_d")};
            int bonne = bonne(cel(l, col, "bonne"));
            if (bonne == 0 || rep[bonne - 1].isEmpty()) { erreurs.add("ligne " + n + " : bonne réponse « " + cel(l, col, "bonne") + " » absente (A, B, C ou D d'une réponse remplie)"); continue; }
            if (rep[0].isEmpty() || rep[1].isEmpty()) { erreurs.add("ligne " + n + " : il faut au moins les réponses A et B"); continue; }
            String act = cel(l, col, "active").toLowerCase(Locale.ROOT);
            boolean active = act.isEmpty() || act.equals("1") || act.startsWith("o") || act.startsWith("y") || act.equals("vrai") || act.equals("true");
            lues.put(numero, QuestionQcm.builder().numero(numero).theme(vide(cel(l, col, "theme"))).libelle(lib)
                    .reponseA(rep[0]).reponseB(rep[1]).reponseC(vide(rep[2])).reponseD(vide(rep[3])).bonne(bonne).active(active)
                    .importeeLe(horloge.instant()).importeePar(courant.loginOuNull()).build());
        }
        if (!erreurs.isEmpty()) throw ErreurMetier.invalide("Banque non importée, " + erreurs.size() + " erreur(s) : " + String.join(" ; ", erreurs.subList(0, Math.min(erreurs.size(), 15))));
        if (lues.isEmpty()) throw ErreurMetier.invalide("Aucune question dans le fichier");
        Set<Integer> existantes = new HashSet<>(questions.findAll().stream().map(QuestionQcm::getNumero).toList());
        int nouvelles = (int) lues.keySet().stream().filter(k -> !existantes.contains(k)).count();
        questions.saveAll(lues.values());
        int actives = (int) lues.values().stream().filter(QuestionQcm::isActive).count();
        journal.tracer("BANQUE_QCM_IMPORTEE", "EVALUATION_QCM", null, Map.of("questions", lues.size(), "nouvelles", nouvelles, "actives", actives));
        return new Vues.ResultatImportQcm(lues.size(), nouvelles, lues.size() - nouvelles, actives);
    }

    private static Map<String, Integer> colonnes(List<String> entete) {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < entete.size(); i++) {
            String c = cle(entete.get(i));
            String nom = switch (c) {
                case "n", "no", "num", "numero", "id", "qqid" -> "numero";
                case "theme" -> "theme";
                case "question", "libelle" -> "question";
                case "reponsea", "a" -> "reponse_a";
                case "reponseb", "b" -> "reponse_b";
                case "reponsec", "c" -> "reponse_c";
                case "reponsed", "d" -> "reponse_d";
                case "bonne", "bonnereponse" -> "bonne";
                case "active", "actif" -> "active";
                default -> null;
            };
            if (nom != null) m.putIfAbsent(nom, i);
        }
        return m;
    }

    private static String cle(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static int bonne(String s) {
        String b = s.strip().toUpperCase(Locale.ROOT);
        return switch (b) { case "A", "1" -> 1; case "B", "2" -> 2; case "C", "3" -> 3; case "D", "4" -> 4; default -> 0; };
    }

    private static String cel(List<String> l, Map<String, Integer> col, String nom) {
        Integer i = col.get(nom);
        return i == null || i >= l.size() || l.get(i) == null ? "" : l.get(i).strip();
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s; }
}
