package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "equipes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Equipe {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String code;
    /** 0 = formation, 1 = terrain : le code d'équipe est unique par phase. */
    @Builder.Default @Column(nullable = false) private int phase = 1;

    /** Univers de synchronisation ZXXX (phase + numéro d'équipe) : clé CSPro et dossier CSWeb de l'équipe. */
    public String univers() { return mg.instat.rgph4.domain.service.IdentifiantsTablette.univers(phase, code); }
    @Column(nullable = false) private String nom;
    @Column(name = "region_code") private String regionCode;
    @Column(name = "district_code") private String districtCode;
    @Builder.Default @Column(nullable = false) private boolean actif = true;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
}
