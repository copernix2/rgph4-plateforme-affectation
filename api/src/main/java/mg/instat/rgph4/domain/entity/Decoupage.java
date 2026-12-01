package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Découpage final d'une pré-ZD en ZD, soumis par le chef d'équipe et validé par le central. */
@Entity @Table(name = "decoupages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Decoupage {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "pre_zd_code", nullable = false) private String preZdCode;
    @Column(nullable = false) private Integer version;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private StatutDecoupage statut = StatutDecoupage.SOUMIS;
    @Column(name = "soumis_par", nullable = false) private String soumisPar;
    @Builder.Default @Column(name = "soumis_le", nullable = false) private Instant soumisLe = Instant.now();
    @Column(name = "decide_par") private String decidePar;
    @Column(name = "decide_le") private Instant decideLe;
    private String commentaire;
    @Column(name = "motif_rejet") private String motifRejet;

    @Builder.Default
    @OneToMany(mappedBy = "decoupage", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("numero")
    private List<Zd> zds = new ArrayList<>();
}
