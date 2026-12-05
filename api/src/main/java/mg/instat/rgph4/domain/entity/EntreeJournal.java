package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.Map;

/** Journal en ajout seul (un trigger refuse UPDATE et DELETE). */
@Entity @Immutable @Table(name = "journal")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EntreeJournal {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Builder.Default @Column(nullable = false) private Instant horodatage = Instant.now();
    private String utilisateur;
    private String role;
    @Column(nullable = false) private String action;
    @Column(name = "objet_type") private String objetType;
    @Column(name = "objet_id") private String objetId;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") private Map<String, Object> details;
    private String ip;
    @Column(name = "agent_utilisateur") private String agentUtilisateur;
}
