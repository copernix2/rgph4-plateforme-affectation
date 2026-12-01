package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

/** Commune. La géométrie (colonne geom, PostGIS) est lue et écrite en SQL natif. */
@Entity @Table(name = "communes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Commune {
    @Id private String code;
    @Column(nullable = false) private String nom;
    @Column(name = "district_code", nullable = false) private String districtCode;
    private String milieu;
}
