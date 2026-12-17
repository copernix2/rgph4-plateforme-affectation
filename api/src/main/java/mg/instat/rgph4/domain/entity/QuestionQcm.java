package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Question de la banque de l'évaluation QCM (même banque que les tablettes : banque_qcm.xlsx de CARTO2027) ; bonne = 1 (A) à 4 (D). */
@Entity @Table(name = "qcm_questions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class QuestionQcm {
    @Id private Integer numero;
    private String theme;
    @Column(nullable = false) private String libelle;
    @Column(name = "reponse_a") private String reponseA;
    @Column(name = "reponse_b") private String reponseB;
    @Column(name = "reponse_c") private String reponseC;
    @Column(name = "reponse_d") private String reponseD;
    @Column(nullable = false) private int bonne;
    @Builder.Default @Column(nullable = false) private boolean active = true;
    @Builder.Default @Column(name = "importee_le", nullable = false) private Instant importeeLe = Instant.now();
    @Column(name = "importee_par") private String importeePar;

    /** Texte d'une réponse par son code 1 (A) à 4 (D), ou null. */
    public String reponse(Integer code) {
        if (code == null) return null;
        return switch (code) { case 1 -> reponseA; case 2 -> reponseB; case 3 -> reponseC; case 4 -> reponseD; default -> null; };
    }
}
