package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * Personne recrutée pour le terrain (vivier). Elle est importée ou saisie avant la composition des équipes ;
 * utilisateurId pointe vers son compte de tablette tant qu'elle est membre d'une équipe (null = disponible).
 */
@Entity @Table(name = "agents_terrain")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AgentTerrain {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String nom;
    private String prenom;
    private String telephone;
    private String email;
    /** Matricule de recrutement (alpha, 12 au plus, unique) : retrouve la note de l'évaluation QCM saisie sur la tablette. */
    private String matricule;
    @Column(name = "region_code") private String regionCode;
    @Column(name = "district_code") private String districtCode;
    @Column(name = "utilisateur_id") private Long utilisateurId;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();

    public boolean estDisponible() { return utilisateurId == null; }

    public String nomComplet() { return prenom == null ? nom : prenom + " " + nom; }
}
