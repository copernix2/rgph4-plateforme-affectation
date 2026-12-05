package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Jeton de réinitialisation de mot de passe envoyé par e-mail (sprint G17) : haché, à usage unique, à durée limitée. */
@Entity @Table(name = "jetons_reinitialisation")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class JetonReinitialisation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "utilisateur_id", nullable = false) private Long utilisateurId;
    @Column(name = "jeton_hash", nullable = false, unique = true) private String jetonHash;
    @Column(name = "expire_le", nullable = false) private Instant expireLe;
    @Column(name = "utilise_le") private Instant utiliseLe;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    private String adresse;
}
