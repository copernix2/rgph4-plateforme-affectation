package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "jetons_rafraichissement")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class JetonRafraichissement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "jeton_hash", nullable = false, unique = true) private String jetonHash;
    @Column(name = "utilisateur_id", nullable = false) private Long utilisateurId;
    @Column(name = "expire_le", nullable = false) private Instant expireLe;
    @Builder.Default @Column(nullable = false) private boolean revoque = false;
    private String appareil;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
}
