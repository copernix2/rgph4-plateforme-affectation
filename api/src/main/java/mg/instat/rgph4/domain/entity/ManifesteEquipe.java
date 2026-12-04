package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** File d'attente des manifestes d'équipe à déposer dans CSWeb (RGPH4/equipes/{ZXXX}/manifest.json, ZXXX = univers de synchronisation). */
@Entity @Table(name = "manifestes_equipe")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ManifesteEquipe {
    @Id @Column(name = "equipe_id") private Long equipeId;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private EtatDepot etat = EtatDepot.EN_ATTENTE;
    private String erreur;
    @Builder.Default @Column(nullable = false) private int tentatives = 0;
    @Builder.Default @Column(name = "demande_le", nullable = false) private Instant demandeLe = Instant.now();
    @Column(name = "depose_le") private Instant deposeLe;
}
