package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Mouvement d'un équipement (sprint G2) : entrée au registre, remise, retour, panne, réparation, perte, retrait. */
@Entity @Table(name = "mouvements_equipement")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MouvementEquipement {
    public enum Type { ENTREE, REMISE, RETOUR, PANNE, REPARATION, PERTE, RETRAIT }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "equipement_id", nullable = false) private Long equipementId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Type type;
    @Column(name = "agent_terrain_id") private Long agentTerrainId;
    @Column(name = "equipe_id") private Long equipeId;
    @Builder.Default @Column(name = "fait_le", nullable = false) private Instant faitLe = Instant.now();
    @Column(name = "fait_par", nullable = false) private String faitPar;
    private String commentaire;
}
