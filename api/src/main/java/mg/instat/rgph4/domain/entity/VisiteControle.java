package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** Fiche de visite de contrôle d'une équipe sur le terrain (sprint G10). */
@Entity @Table(name = "visites_controle")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VisiteControle {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "equipe_id", nullable = false) private Long equipeId;
    @Column(name = "pre_zd_code") private String preZdCode;
    @Column(name = "date_visite", nullable = false) private LocalDate dateVisite;
    @Column(name = "controleur_login", nullable = false) private String controleurLogin;
    @Builder.Default @Column(name = "ilots_verifies", nullable = false, columnDefinition = "text[]") private String[] ilotsVerifies = new String[0];
    @Column(name = "structures_verifiees") private Integer structuresVerifiees;
    private Boolean conforme;
    @Column(nullable = false) private String constats;
    private String recommandations;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Column(name = "modifie_le") private Instant modifieLe;
}
