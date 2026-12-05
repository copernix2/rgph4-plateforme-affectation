package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Échange sur un signalement : question du responsable, précision du déclarant. */
@Entity @Table(name = "signalement_commentaires")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CommentaireSignalement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "signalement_id", nullable = false) private Long signalementId;
    @Column(nullable = false) private String auteur;
    private String role;
    @Column(nullable = false) private String texte;
    @Builder.Default @Column(nullable = false) private Instant le = Instant.now();
}
