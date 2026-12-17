package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Note de l'évaluation QCM d'un agent, relue dans CSWeb (cas EVAL_DICT écrit par la tablette, 16/12/2026). agentId = personne du
 * vivier à qui la note appartient : retrouvée par le matricule saisi (MATRICULE) ou rattachée à la main par un coordonnateur
 * (MANUEL, jamais remplacé par la relecture), comme find_mark / assign_mark de l'appli superviseur du Niger.
 */
@Entity @Table(name = "evaluations_qcm")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EvaluationQcm {
    public static final String EQUIPE_DEMO = "0999";
    public enum Rattachement { MATRICULE, MANUEL }

    /** Une question de l'épreuve : n° de la banque, réponse donnée (1-4, null = sans réponse), bonne réponse, point (1/0). */
    public record Reponse(Integer q, Integer r, Integer a, Integer p) {
        public boolean juste() { return p != null ? p == 1 : r != null && r.equals(a); }
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "cle_cas", nullable = false, unique = true) private String cleCas;
    @Column(name = "guid_cas") private UUID guidCas;
    @Column(nullable = false) private String equipe;
    private String matricule;
    private String login;
    private String nom;
    private Integer note;
    @Column(name = "nb_questions") private Integer nbQuestions;
    @Builder.Default @Column(nullable = false) private int statut = 0;
    private String debut;
    @Column(name = "duree_s") private Integer dureeS;
    private String formateur;
    /** Questions de l'épreuve dans l'ordre du tirage (EV_QUESTION de EVAL_DICT). */
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") private List<Reponse> reponses;
    @Column(name = "agent_id") private Long agentId;
    @Enumerated(EnumType.STRING) private Rattachement rattachement;
    @Column(name = "rattache_par") private String rattachePar;
    @Column(name = "rattache_le") private Instant rattacheLe;
    @Builder.Default @Column(nullable = false) private boolean supprimee = false;
    @Builder.Default @Column(name = "recue_le", nullable = false) private Instant recueLe = Instant.now();
    @Builder.Default @Column(name = "modifiee_le", nullable = false) private Instant modifieeLe = Instant.now();

    /** Épreuve passée avec un compte de démonstration (équipe 0999 ou login 0999YY). */
    public boolean demo() { return EQUIPE_DEMO.equals(equipe) || (login != null && login.startsWith(EQUIPE_DEMO)); }

    public boolean terminee() { return statut == 2 || statut == 3; }

    /** Pourcentage de bonnes réponses, ou null si l'épreuve n'est pas notée. */
    public Integer pourcentage() {
        if (note == null || nbQuestions == null || nbQuestions <= 0) return null;
        return (int) Math.round(100.0 * note / nbQuestions);
    }
}
