package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "affectations_commune")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AffectationCommune {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "commune_code", nullable = false) private String communeCode;
    @Column(name = "equipe_id", nullable = false) private Long equipeId;
    @Column(name = "affecte_par", nullable = false) private String affectePar;
    @Builder.Default @Column(name = "affecte_le", nullable = false) private Instant affecteLe = Instant.now();
}
