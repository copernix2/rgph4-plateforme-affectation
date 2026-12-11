package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Découpage d'une commune en ZD par une équipe (décision du 07/12/2026 : composition à l'échelle de la commune), proposé par le chef
 * (tablette ou web) et validé par le central. Les ZD listent leurs îlots en code complet (code CSWeb de la pré-ZD + numéro d'îlot).
 * preZdCode n'est renseigné que pour les découpages antérieurs, faits pré-ZD par pré-ZD.
 */
@Entity @Table(name = "decoupages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Decoupage {
    public static final String SOURCE_WEB = "WEB", SOURCE_TABLETTE = "TABLETTE";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "pre_zd_code") private String preZdCode;
    @Column(name = "equipe_id") private Long equipeId;
    @Column(name = "commune_code", nullable = false) private String communeCode;
    /** WEB ou TABLETTE (cas ZD_DICT soumis depuis CARTO2027). */
    @Builder.Default @Column(nullable = false) private String source = SOURCE_WEB;
    /** Contrôles non bloquants relevés à la réception d'une proposition de la tablette (îlots oubliés, inconnus, en double). */
    private String anomalies;
    @Column(nullable = false) private Integer version;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private StatutDecoupage statut = StatutDecoupage.SOUMIS;
    @Column(name = "soumis_par", nullable = false) private String soumisPar;
    @Builder.Default @Column(name = "soumis_le", nullable = false) private Instant soumisLe = Instant.now();
    @Column(name = "decide_par") private String decidePar;
    @Column(name = "decide_le") private Instant decideLe;
    private String commentaire;
    @Column(name = "motif_rejet") private String motifRejet;

    @Builder.Default
    @OneToMany(mappedBy = "decoupage", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("numero")
    private List<Zd> zds = new ArrayList<>();
}
