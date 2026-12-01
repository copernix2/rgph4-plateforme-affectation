package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "ilots")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Ilot {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "pre_zd_code", nullable = false) private String preZdCode;
    @Column(nullable = false) private String numero;
    @Column(name = "agent_id") private Long agentId;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private StatutIlot statut = StatutIlot.A_FAIRE;
    @Column(name = "structures_attendues") private Integer structuresAttendues;
    @Column(name = "affecte_par") private String affectePar;
    @Column(name = "affecte_le") private Instant affecteLe;
}
