package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.AgentTerrain;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.EvaluationQcm;
import mg.instat.rgph4.domain.entity.QuestionQcm;
import mg.instat.rgph4.domain.entity.Utilisateur;
import mg.instat.rgph4.domain.repository.AgentTerrainRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.EvaluationQcmRepository;
import mg.instat.rgph4.domain.repository.QuestionQcmRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.domain.service.Matricule;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.LectureCasTablette;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Notes de l'évaluation QCM de la formation (demande d'Oumar du 16/12/2026, modèle de l'appli superviseur du Niger).
 * L'agent passe l'épreuve sur la tablette (appli CARTO_EVAL) en saisissant son matricule et son nom ; le cas EVAL_DICT
 * (clé équipe + matricule) remonte dans CSWeb à la synchronisation. La plateforme le relit toutes les 10 minutes (et à la demande),
 * puis rattache la note à la personne du vivier qui porte ce matricule. Une note qui ne trouve personne (matricule mal saisi,
 * agent pas encore au vivier, épreuve passée sur un compte démo) reste « à retrouver » : un coordonnateur la rattache à la main
 * (find_mark / assign_mark du Niger) ; ce choix n'est jamais remplacé par la relecture.
 */
@Service
public class ServiceEvaluationsQcm {

    private static final Logger log = LoggerFactory.getLogger(ServiceEvaluationsQcm.class);
    public static final String DICTIONNAIRE = "EVAL_DICT";
    /** Seuil de réussite en % (seuil_reussite de global_set.apc, comme le rapport RESULTATS_QCM de la tablette). */
    public static final int SEUIL_REUSSITE = 50;

    private final PasserelleCsweb csweb;
    private final EvaluationQcmRepository evaluations;
    private final AgentTerrainRepository agents;
    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final ServicePerimetre perimetre;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final TransactionTemplate tx;
    private final Clock horloge;
    private final QuestionQcmRepository banque;
    private volatile Vues.LectureEvaluations derniere;

    public ServiceEvaluationsQcm(PasserelleCsweb csweb, EvaluationQcmRepository evaluations, AgentTerrainRepository agents, UtilisateurRepository utilisateurs,
                                 EquipeRepository equipes, ServicePerimetre perimetre, UtilisateurCourant courant, ServiceJournal journal,
                                 TransactionTemplate tx, Clock horloge, QuestionQcmRepository banque) {
        this.csweb = csweb; this.evaluations = evaluations; this.agents = agents; this.utilisateurs = utilisateurs; this.equipes = equipes;
        this.perimetre = perimetre; this.courant = courant; this.journal = journal; this.tx = tx; this.horloge = horloge; this.banque = banque;
    }

    @Scheduled(fixedDelayString = "${app.remontee-tablettes.intervalle-ms:600000}", initialDelayString = "${app.evaluations-qcm.initiale-ms:150000}")
    public void periodique() {
        try { lire(); } catch (RuntimeException e) { log.warn("Lecture des évaluations QCM impossible : {}", e.getMessage()); }
    }

    /** Relit les épreuves dans CSWeb, univers par univers (toutes les équipes, formation comprise, et le compte démo 0999). */
    public synchronized Vues.LectureEvaluations lire() {
        Instant debut = horloge.instant();
        if (!csweb.actif()) return derniere = new Vues.LectureEvaluations(debut, false, 0, 0, 0, 0, List.of());
        Set<String> univers = new TreeSet<>();
        univers.add(EvaluationQcm.EQUIPE_DEMO);
        equipes.findAllByOrderByCode().forEach(e -> univers.add(e.univers()));
        Map<String, CasCspro.Distant> cas = new LinkedHashMap<>();
        List<String> erreurs = new ArrayList<>();
        for (String u : univers) {
            try { cas.putAll(csweb.casDistants(DICTIONNAIRE, u)); } catch (RuntimeException ex) { erreurs.add(u + " : " + ex.getMessage()); }
        }
        int[] bilan = tx.execute(s -> enregistrer(cas));
        int rattachees = Objects.requireNonNullElse(tx.execute(s -> rattacherAutomatiquement()), 0);
        if (bilan == null) bilan = new int[]{0, 0};
        if (bilan[0] + bilan[1] + rattachees > 0)
            log.info("Évaluations QCM : {} nouvelle(s), {} mise(s) à jour, {} rattachée(s) par matricule", bilan[0], bilan[1], rattachees);
        return derniere = new Vues.LectureEvaluations(debut, true, cas.size(), bilan[0], bilan[1], rattachees, erreurs);
    }

    /** Recopie les cas lus ; retourne {nouvelles, mises à jour}. */
    int[] enregistrer(Map<String, CasCspro.Distant> cas) {
        Map<String, EvaluationQcm> existantes = evaluations.findAll().stream().collect(Collectors.toMap(EvaluationQcm::getCleCas, Function.identity()));
        int nouvelles = 0, maj = 0;
        Instant maintenant = horloge.instant();
        for (Map.Entry<String, CasCspro.Distant> c : cas.entrySet()) {
            String cle = c.getKey().stripTrailing();
            CasCspro.Distant d = c.getValue();
            EvaluationQcm ev = existantes.get(cle);
            if (d.supprime()) {
                if (ev != null && !ev.isSupprimee()) { ev.setSupprimee(true); ev.setModifieeLe(maintenant); evaluations.save(ev); maj++; }
                continue;
            }
            Optional<LectureCasTablette.EvaluationLue> lue = LectureCasTablette.evaluation(d.texte());
            if (lue.isEmpty()) continue;
            LectureCasTablette.EvaluationLue l = lue.get();
            if (ev == null) {
                ev = EvaluationQcm.builder().cleCas(cle).recueLe(maintenant).build();
                nouvelles++;
            } else if (memes(ev, l, d)) {
                continue;
            } else maj++;
            ev.setGuidCas(d.id()); ev.setEquipe(l.equipe()); ev.setMatricule(l.matricule()); ev.setLogin(l.login()); ev.setNom(l.nom());
            ev.setNote(l.note()); ev.setNbQuestions(l.nbQuestions()); ev.setStatut(l.statut()); ev.setDebut(l.debut()); ev.setDureeS(l.duree());
            ev.setFormateur(l.formateur()); ev.setReponses(reponses(l)); ev.setSupprimee(false); ev.setModifieeLe(maintenant);
            // une épreuve dont le matricule a changé repasse par la recherche automatique (sauf rattachement manuel)
            if (ev.getRattachement() == EvaluationQcm.Rattachement.MATRICULE && !Objects.equals(Matricule.lire(l.matricule()), matriculeAgent(ev.getAgentId()))) {
                ev.setAgentId(null); ev.setRattachement(null);
            }
            evaluations.save(ev);
        }
        return new int[]{nouvelles, maj};
    }

    private static boolean memes(EvaluationQcm ev, LectureCasTablette.EvaluationLue l, CasCspro.Distant d) {
        return !ev.isSupprimee() && Objects.equals(ev.getGuidCas(), d.id()) && Objects.equals(ev.getEquipe(), l.equipe()) && Objects.equals(ev.getMatricule(), l.matricule())
                && Objects.equals(ev.getLogin(), l.login()) && Objects.equals(ev.getNom(), l.nom()) && Objects.equals(ev.getNote(), l.note())
                && Objects.equals(ev.getNbQuestions(), l.nbQuestions()) && ev.getStatut() == l.statut() && Objects.equals(ev.getDebut(), l.debut())
                && Objects.equals(ev.getDureeS(), l.duree()) && Objects.equals(ev.getFormateur(), l.formateur())
                && Objects.equals(ev.getReponses() == null ? List.of() : ev.getReponses(), reponses(l));
    }

    private static List<EvaluationQcm.Reponse> reponses(LectureCasTablette.EvaluationLue l) {
        return l.questions() == null ? List.of() : l.questions().stream()
                .map(q -> new EvaluationQcm.Reponse(q.numero(), q.reponse(), q.attendu(), q.point())).toList();
    }

    private String matriculeAgent(Long agentId) {
        return agentId == null ? null : agents.findById(agentId).map(AgentTerrain::getMatricule).orElse(null);
    }

    /**
     * Rattache par matricule les notes qui n'ont pas d'agent (et détache celles dont l'agent ne porte plus ce matricule) ;
     * les rattachements manuels ne bougent pas. Appelé après chaque relecture et après chaque changement de matricule au vivier.
     */
    @Transactional
    public int rattacherAutomatiquement() {
        Map<String, Long> parMatricule = new HashMap<>();
        for (AgentTerrain a : agents.findByMatriculeIsNotNull()) parMatricule.put(a.getMatricule().toUpperCase(Locale.ROOT), a.getId());
        int rattachees = 0;
        for (EvaluationQcm ev : evaluations.findBySupprimeeFalseOrderByEquipeAscNomAsc()) {
            if (ev.getRattachement() == EvaluationQcm.Rattachement.MANUEL) continue;
            String m = Matricule.lire(ev.getMatricule());
            Long agent = m == null ? null : parMatricule.get(m);
            if (Objects.equals(agent, ev.getAgentId())) continue;
            ev.setAgentId(agent);
            ev.setRattachement(agent == null ? null : EvaluationQcm.Rattachement.MATRICULE);
            ev.setRattachePar(null); ev.setRattacheLe(agent == null ? null : horloge.instant());
            evaluations.save(ev);
            if (agent != null) rattachees++;
        }
        return rattachees;
    }

    /** Notes visibles : tout le pays pour un compte national ; sinon celles des agents et des équipes de son territoire, et celles des comptes démo. */
    @Transactional(readOnly = true)
    public Vues.EvaluationsQcm lister() {
        List<EvaluationQcm> toutes = evaluations.findBySupprimeeFalseOrderByEquipeAscNomAsc();
        Map<Long, AgentTerrain> parId = agents.findAllById(toutes.stream().map(EvaluationQcm::getAgentId).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(AgentTerrain::getId, Function.identity()));
        Map<Long, Utilisateur> comptes = utilisateurs.findAllById(parId.values().stream().map(AgentTerrain::getUtilisateurId).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        Map<Long, Equipe> equipesParId = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Function.identity()));
        Visibilite vis = visibilite();
        List<Vues.EvaluationQcmVue> res = new ArrayList<>();
        for (EvaluationQcm ev : toutes) {
            AgentTerrain a = ev.getAgentId() == null ? null : parId.get(ev.getAgentId());
            Utilisateur u = a == null || a.getUtilisateurId() == null ? null : comptes.get(a.getUtilisateurId());
            Equipe eq = u == null || u.getEquipeId() == null ? null : equipesParId.get(u.getEquipeId());
            if (!vis.voit(ev, a, eq)) continue;
            res.add(vue(ev, a, u, eq));
        }
        Vues.LectureEvaluations d = derniere;
        return new Vues.EvaluationsQcm(SEUIL_REUSSITE, d == null ? null : d.le(), res);
    }

    /** Rattachement manuel d'une note à une personne du vivier (assign_mark du Niger). */
    @Transactional
    public Vues.EvaluationQcmVue rattacher(Long id, Requetes.RattacherEvaluation r) {
        EvaluationQcm ev = evaluationVisible(id);
        AgentTerrain a = agents.findById(r.agentId()).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
        Visibilite vis = visibilite();
        if (!vis.gere(a, equipeDe(a))) throw ErreurMetier.interdit(a.nomComplet() + " n'est pas dans votre territoire");
        String m = Matricule.lire(ev.getMatricule());
        boolean matriculeReporte = false;
        if (r.reporterMatricule() && a.getMatricule() == null && m != null) {
            agents.findByMatriculeIgnoreCase(m).filter(x -> !x.getId().equals(a.getId())).ifPresent(x -> {
                throw ErreurMetier.conflit("Le matricule " + m + " est déjà porté par " + x.nomComplet()); });
            a.setMatricule(m);
            agents.save(a);
            matriculeReporte = true;
        }
        ev.setAgentId(a.getId());
        ev.setRattachement(EvaluationQcm.Rattachement.MANUEL);
        ev.setRattachePar(courant.loginOuNull());
        ev.setRattacheLe(horloge.instant());
        evaluations.save(ev);
        journal.tracer("EVALUATION_QCM_RATTACHEE", "EVALUATION_QCM", ev.getId(), Map.of("cas", ev.getCleCas(), "agent", a.nomComplet(),
                "note", ev.getNote() == null ? "" : ev.getNote() + "/" + ev.getNbQuestions(), "matriculeReporte", matriculeReporte));
        Utilisateur u = a.getUtilisateurId() == null ? null : utilisateurs.findById(a.getUtilisateurId()).orElse(null);
        return vue(ev, a, u, u == null || u.getEquipeId() == null ? null : equipes.findById(u.getEquipeId()).orElse(null));
    }

    /** Annule un rattachement : la note repasse par la recherche par matricule (et redevient « à retrouver » si elle ne trouve personne). */
    @Transactional
    public void detacher(Long id) {
        EvaluationQcm ev = evaluationVisible(id);
        if (ev.getAgentId() == null) return;
        Long ancien = ev.getAgentId();
        ev.setAgentId(null); ev.setRattachement(null); ev.setRattachePar(null); ev.setRattacheLe(null);
        evaluations.saveAndFlush(ev);
        journal.tracer("EVALUATION_QCM_DETACHEE", "EVALUATION_QCM", ev.getId(), Map.of("cas", ev.getCleCas(), "agentId", ancien));
        rattacherAutomatiquement();
    }

    private EvaluationQcm evaluationVisible(Long id) {
        EvaluationQcm ev = evaluations.findById(id).filter(x -> !x.isSupprimee()).orElseThrow(() -> ErreurMetier.introuvable("Note introuvable"));
        AgentTerrain a = ev.getAgentId() == null ? null : agents.findById(ev.getAgentId()).orElse(null);
        if (!visibilite().voit(ev, a, a == null ? null : equipeDe(a))) throw ErreurMetier.interdit("Cette note n'est pas dans votre périmètre");
        return ev;
    }

    private Equipe equipeDe(AgentTerrain a) {
        if (a.getUtilisateurId() == null) return null;
        return utilisateurs.findById(a.getUtilisateurId()).map(Utilisateur::getEquipeId).flatMap(equipes::findById).orElse(null);
    }

    private Vues.EvaluationQcmVue vue(EvaluationQcm ev, AgentTerrain a, Utilisateur u, Equipe eq) {
        Integer pc = ev.pourcentage();
        boolean compteDifferent = a != null && u != null && ev.getLogin() != null && !ev.demo() && !ev.getLogin().equalsIgnoreCase(u.getLogin());
        return new Vues.EvaluationQcmVue(ev.getId(), ev.getEquipe(), ev.getMatricule(), ev.getLogin(), ev.getNom(), ev.getNote(), ev.getNbQuestions(), pc,
                pc != null && ev.terminee() && pc >= SEUIL_REUSSITE, ev.getStatut(), ev.getDebut(), ev.getDureeS(), ev.getFormateur(), ev.demo(),
                a == null ? null : a.getId(), a == null ? null : a.nomComplet(), a == null ? null : a.getMatricule(), u == null ? null : u.getLogin(),
                eq == null ? null : eq.getId(), eq == null ? null : eq.getCode(),
                ev.getRattachement() == null ? null : ev.getRattachement().name(), ev.getRattachePar(), ev.getRattacheLe(), compteDifferent, ev.getRecueLe(),
                (int) rep(ev).stream().filter(EvaluationQcm.Reponse::juste).count(),
                (int) rep(ev).stream().filter(x -> !x.juste() && x.r() != null).count(),
                (int) rep(ev).stream().filter(x -> !x.juste() && x.r() == null).count());
    }

    private static List<EvaluationQcm.Reponse> rep(EvaluationQcm ev) { return ev.getReponses() == null ? List.of() : ev.getReponses(); }

    /** Détail d'une note (décision d'Oumar du 17/12/2026 : visible seulement sur la plateforme) : questions réussies et ratées. */
    @Transactional(readOnly = true)
    public Vues.DetailEvaluationQcm detail(Long id) {
        EvaluationQcm ev = evaluationVisible(id);
        AgentTerrain a = ev.getAgentId() == null ? null : agents.findById(ev.getAgentId()).orElse(null);
        Utilisateur u = a == null || a.getUtilisateurId() == null ? null : utilisateurs.findById(a.getUtilisateurId()).orElse(null);
        Equipe eq = u == null || u.getEquipeId() == null ? null : equipes.findById(u.getEquipeId()).orElse(null);
        Map<Integer, QuestionQcm> qs = new HashMap<>();
        banque.findAllById(rep(ev).stream().map(EvaluationQcm.Reponse::q).filter(Objects::nonNull).collect(Collectors.toSet())).forEach(q -> qs.put(q.getNumero(), q));
        List<Vues.ReponseQcmVue> lignes = new ArrayList<>();
        int rang = 0;
        boolean complete = true;
        for (EvaluationQcm.Reponse r : rep(ev)) {
            rang++;
            QuestionQcm q = qs.get(r.q());
            if (q == null) complete = false;
            Integer attendu = r.a() != null ? r.a() : q == null ? null : q.getBonne();
            lignes.add(new Vues.ReponseQcmVue(rang, r.q(), q == null ? null : q.getTheme(), q == null ? null : q.getLibelle(), r.r(), q == null ? null : q.reponse(r.r()),
                    attendu, q == null ? null : q.reponse(attendu), r.juste(), q != null));
        }
        return new Vues.DetailEvaluationQcm(vue(ev, a, u, eq), lignes, complete);
    }

    /** Taux de réussite de chaque question sur les épreuves terminées visibles, des moins réussies aux mieux réussies. */
    @Transactional(readOnly = true)
    public List<Vues.BilanQuestionQcm> bilanQuestions() {
        Set<Long> visibles = lister().notes().stream().filter(n -> n.statut() >= 2).map(Vues.EvaluationQcmVue::id).collect(Collectors.toSet());
        Map<Integer, int[]> parQuestion = new TreeMap<>();           // posées, justes, sans réponse
        Map<Integer, Map<Integer, Integer>> choix = new HashMap<>(); // réponses fausses données
        for (EvaluationQcm ev : evaluations.findAllById(visibles)) for (EvaluationQcm.Reponse r : rep(ev)) {
            if (r.q() == null) continue;
            int[] c = parQuestion.computeIfAbsent(r.q(), k -> new int[3]);
            c[0]++;
            if (r.juste()) c[1]++;
            else if (r.r() == null) c[2]++;
            else choix.computeIfAbsent(r.q(), k -> new HashMap<>()).merge(r.r(), 1, Integer::sum);
        }
        Map<Integer, QuestionQcm> qs = new HashMap<>();
        banque.findAllById(parQuestion.keySet()).forEach(q -> qs.put(q.getNumero(), q));
        List<Vues.BilanQuestionQcm> res = new ArrayList<>();
        parQuestion.forEach((num, c) -> {
            QuestionQcm q = qs.get(num);
            Integer frequente = choix.getOrDefault(num, Map.of()).entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            String txt = frequente == null ? null : (frequente <= 4 ? String.valueOf("ABCD".charAt(frequente - 1)) : String.valueOf(frequente)) + (q == null || q.reponse(frequente) == null ? "" : " : " + q.reponse(frequente));
            res.add(new Vues.BilanQuestionQcm(num, q == null ? null : q.getTheme(), q == null ? null : q.getLibelle(), c[0], c[1], c[2],
                    c[0] == 0 ? null : (int) Math.round(100.0 * c[1] / c[0]), txt));
        });
        res.sort(Comparator.comparing((Vues.BilanQuestionQcm b) -> b.pourcentage() == null ? 101 : b.pourcentage()).thenComparing(Vues.BilanQuestionQcm::numero));
        return res;
    }

    // ---------- territoire ----------

    private Visibilite visibilite() {
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return new Visibilite(true, Set.of());
        return new Visibilite(false, perimetre.equipesVisibles().stream().map(Equipe::univers).collect(Collectors.toSet()));
    }

    /** Ce qu'un coordonnateur voit : agents de son territoire, épreuves passées dans ses équipes, et celles des comptes démo (à retrouver). */
    private final class Visibilite {
        private final boolean toutLePays;
        private final Set<String> univers;

        Visibilite(boolean toutLePays, Set<String> univers) { this.toutLePays = toutLePays; this.univers = univers; }

        boolean gere(AgentTerrain a, Equipe eq) {
            return toutLePays || perimetre.zoneGeree(a.getRegionCode(), a.getDistrictCode()) || (eq != null && univers.contains(eq.univers()));
        }

        boolean voit(EvaluationQcm ev, AgentTerrain a, Equipe eq) {
            if (toutLePays) return true;
            if (a != null) return gere(a, eq);
            return univers.contains(ev.getEquipe()) || ev.demo();
        }
    }
}
