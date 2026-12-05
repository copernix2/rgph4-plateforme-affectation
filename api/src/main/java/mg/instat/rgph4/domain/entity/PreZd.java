package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** Pré-ZD, code CCCC_PPP. Affectée à une équipe, jamais directement à un agent. */
@Entity @Table(name = "pre_zd")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PreZd {
    @Id private String code;
    @Column(name = "commune_code", nullable = false) private String communeCode;
    @Column(nullable = false) private String numero;
    @Column(name = "population_estimee") private Integer populationEstimee;
    @Column(name = "menages_estimes") private Integer menagesEstimes;
    @Column(name = "equipe_id") private Long equipeId;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private StatutPreZd statut = StatutPreZd.A_AFFECTER;
    @Column(name = "affecte_par") private String affectePar;
    @Column(name = "affecte_le") private Instant affecteLe;
}
