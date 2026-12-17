package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.Matricule;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.LectureCasTablette;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Évaluation QCM (16/12/2026) : note relue dans CSWeb, rattachée par le matricule ; sinon à retrouver et rattachée à la main. */
class ServiceEvaluationsQcmTest {

    private PasserelleCsweb csweb;
    private EvaluationQcmRepository evaluations;
    private AgentTerrainRepository agents;
    private UtilisateurRepository utilisateurs;
    private EquipeRepository equipes;
    private UtilisateurCourant courant;
    private QuestionQcmRepository banque;
    private ServiceEvaluationsQcm service;
    private final List<EvaluationQcm> base = new ArrayList<>();
    private final AgentTerrain rabe = AgentTerrain.builder().id(5L).nom("RABE").prenom("Marie").matricule("RG0002").regionCode("11").build();
    private final AgentTerrain rasoa = AgentTerrain.builder().id(6L).nom("RASOA").prenom("Lala").regionCode("11").build();

    private static String epreuve(String equipe, String matricule, String login, int note) {
        return "{\"id\":{\"EV_EQUIPE\":\"" + equipe + "\",\"EV_MATRICULE\":\"" + matricule + "\"},\"EVAL_REC\":{\"EV_NOM\":\"Marie R\",\"EV_LOGIN\":\""
                + login + "\",\"EV_NOTE\":" + note + ",\"EV_NB_Q\":30,\"EV_STATUT\":2,\"EV_DEBUT_TXT\":\"16/12/2026 09:10\",\"EV_DUREE\":845,\"EV_FORMATEUR\":\"000100\"},"
                + "\"EV_QUESTION\":[{\"EV_Q_ID\":12,\"EV_REPONSE\":2,\"EV_ATTENDU\":2,\"EV_NOTE_Q\":1},{\"EV_Q_ID\":40,\"EV_REPONSE\":2,\"EV_ATTENDU\":1,\"EV_NOTE_Q\":0},{\"EV_Q_ID\":77,\"EV_ATTENDU\":3,\"EV_NOTE_Q\":0}]}";
    }

    @BeforeEach
    void preparer() {
        csweb = mock(PasserelleCsweb.class);
        evaluations = mock(EvaluationQcmRepository.class);
        agents = mock(AgentTerrainRepository.class);
        utilisateurs = mock(UtilisateurRepository.class);
        equipes = mock(EquipeRepository.class);
        courant = mock(UtilisateurCourant.class);
        banque = mock(QuestionQcmRepository.class);
        when(banque.findAllById(any())).thenReturn(List.of(
                QuestionQcm.builder().numero(12).theme("Carte").libelle("Que montre le contour bleu ?").reponseA("Une route").reponseB("Un îlot").bonne(2).build(),
                QuestionQcm.builder().numero(40).theme("Synchro").libelle("Quand synchroniser ?").reponseA("Le soir").reponseB("Jamais").bonne(1).build()));
        Equipe e = Equipe.builder().id(7L).code("001").phase(0).actif(true).regionCode("11").build();
        when(csweb.actif()).thenReturn(true);
        when(equipes.findAllByOrderByCode()).thenReturn(List.of(e));
        when(equipes.findAll()).thenReturn(List.of(e));
        when(evaluations.findAll()).thenAnswer(i -> new ArrayList<>(base));
        when(evaluations.findBySupprimeeFalseOrderByEquipeAscNomAsc()).thenAnswer(i -> base.stream().filter(x -> !x.isSupprimee()).toList());
        when(evaluations.save(any())).thenAnswer(i -> {
            EvaluationQcm x = i.getArgument(0);
            if (x.getId() == null) { x.setId((long) base.size() + 1); base.add(x); }
            return x;
        });
        when(evaluations.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(evaluations.findById(anyLong())).thenAnswer(i -> base.stream().filter(x -> x.getId().equals(i.getArgument(0))).findFirst());
        when(agents.findByMatriculeIsNotNull()).thenAnswer(i -> List.of(rabe, rasoa).stream().filter(a -> a.getMatricule() != null).toList());
        when(agents.findById(5L)).thenReturn(Optional.of(rabe));
        when(agents.findById(6L)).thenReturn(Optional.of(rasoa));
        when(agents.findAllById(any())).thenReturn(List.of(rabe, rasoa));
        when(agents.findByMatriculeIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(courant.utilisateur()).thenReturn(new UtilisateurSession(1L, "national.demo", Role.SUPERVISEUR_NATIONAL, null, null, null));
        when(courant.loginOuNull()).thenReturn("national.demo");
        when(csweb.casDistants(ServiceEvaluationsQcm.DICTIONNAIRE, "0001")).thenReturn(Map.of("0001RG0002", cas(epreuve("0001", "rg-0002", "000101", 24))));
        when(csweb.casDistants(ServiceEvaluationsQcm.DICTIONNAIRE, "0999")).thenReturn(Map.of("0999RG9999", cas(epreuve("0999", "RG9999", "099901", 12))));
        service = new ServiceEvaluationsQcm(csweb, evaluations, agents, utilisateurs, equipes, mock(ServicePerimetre.class), courant, mock(ServiceJournal.class),
                new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"), ZoneOffset.UTC), banque);
    }

    private static CasCspro.Distant cas(String texte) { return new CasCspro.Distant(UUID.randomUUID(), texte, List.of()); }

    @Test
    void lit_les_epreuves_et_rattache_par_matricule() {
        var r = service.lire();
        assertThat(r.casLus()).isEqualTo(2);
        assertThat(r.nouvelles()).isEqualTo(2);
        assertThat(r.rattachees()).isEqualTo(1);
        var notes = service.lister().notes();
        var marie = notes.stream().filter(n -> "0001".equals(n.equipe())).findFirst().orElseThrow();
        assertThat(marie.agentId()).isEqualTo(5L);
        assertThat(marie.rattachement()).isEqualTo("MATRICULE");
        assertThat(marie.pourcentage()).isEqualTo(80);
        assertThat(marie.reussie()).isTrue();
        var demo = notes.stream().filter(n -> "0999".equals(n.equipe())).findFirst().orElseThrow();
        assertThat(demo.agentId()).isNull(); // matricule inconnu : à retrouver
        assertThat(demo.demo()).isTrue();
        assertThat(demo.reussie()).isFalse(); // 12/30 = 40 % < 50 %

        // relecture sans changement : rien de neuf
        var r2 = service.lire();
        assertThat(r2.nouvelles() + r2.misesAJour() + r2.rattachees()).isZero();
    }

    @Test
    void rattachement_manuel_avec_report_du_matricule_puis_gardé_à_la_relecture() {
        service.lire();
        EvaluationQcm demo = base.stream().filter(x -> x.getEquipe().equals("0999")).findFirst().orElseThrow();
        var v = service.rattacher(demo.getId(), new Requetes.RattacherEvaluation(6L, true));
        assertThat(v.agentId()).isEqualTo(6L);
        assertThat(v.rattachement()).isEqualTo("MANUEL");
        assertThat(rasoa.getMatricule()).isEqualTo("RG9999");
        service.lire();
        assertThat(demo.getAgentId()).isEqualTo(6L);
        assertThat(demo.getRattachement()).isEqualTo(EvaluationQcm.Rattachement.MANUEL);
    }

    @Test
    void detail_des_questions_reussies_et_ratees() {
        service.lire();
        EvaluationQcm marie = base.stream().filter(x -> x.getEquipe().equals("0001")).findFirst().orElseThrow();
        assertThat(marie.getReponses()).hasSize(3);
        var d = service.detail(marie.getId());
        assertThat(d.note().nbJustes()).isEqualTo(1);
        assertThat(d.note().nbFausses()).isEqualTo(1);
        assertThat(d.note().nbSansReponse()).isEqualTo(1);
        assertThat(d.reponses().get(1).reponseTexte()).isEqualTo("Jamais");
        assertThat(d.reponses().get(1).attenduTexte()).isEqualTo("Le soir");
        assertThat(d.reponses().get(1).juste()).isFalse();
        assertThat(d.banqueComplete()).isFalse(); // question 77 absente de la banque importée
        when(evaluations.findAllById(any())).thenAnswer(i -> base);
        var bilan = service.bilanQuestions();
        assertThat(bilan.get(0).pourcentage()).isZero();
        assertThat(bilan).filteredOn(b -> b.numero() == 40).first().extracting(Vues.BilanQuestionQcm::reponseFrequente).isEqualTo("B : Jamais");
    }

    @Test
    void detacher_rend_la_note_a_la_recherche_par_matricule() {
        service.lire();
        EvaluationQcm demo = base.stream().filter(x -> x.getEquipe().equals("0999")).findFirst().orElseThrow();
        service.rattacher(demo.getId(), new Requetes.RattacherEvaluation(5L, false));
        service.detacher(demo.getId());
        assertThat(demo.getAgentId()).isNull();
        assertThat(demo.getRattachement()).isNull();
    }

    @Test
    void lecture_du_cas_et_matricule() {
        var l = LectureCasTablette.evaluation(epreuve("1001", "A12", "100101", 30)).orElseThrow();
        assertThat(l.equipe()).isEqualTo("1001");
        assertThat(l.login()).isEqualTo("100101");
        assertThat(l.note()).isEqualTo(30);
        assertThat(l.statut()).isEqualTo(2);
        // première version du dictionnaire : EV_CANDIDAT
        assertThat(LectureCasTablette.evaluation("{\"id\":{\"EV_EQUIPE\":\"1001\",\"EV_CANDIDAT\":\"00000012\"},\"EVAL_REC\":{\"EV_NOTE\":3}}").orElseThrow().matricule())
                .isEqualTo("00000012");
        assertThat(Matricule.normaliser(" rg-0002 ")).isEqualTo("RG0002");
        assertThat(Matricule.normaliser("  ")).isNull();
        assertThatThrownBy(() -> Matricule.normaliser("ABCDEFG")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Matricule.normaliser("AB#1")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Permission.parDefaut(Role.SUPERVISEUR_REGIONAL)).contains(Permission.EVALUATIONS_LIRE, Permission.EVALUATIONS_RATTACHER);
        assertThat(Permission.parDefaut(Role.CONTROLEUR)).contains(Permission.EVALUATIONS_LIRE).doesNotContain(Permission.EVALUATIONS_RATTACHER);
    }
}
