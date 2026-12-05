package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity @Table(name = "districts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class District {
    @Id private String code;
    @Column(nullable = false) private String nom;
    @Column(name = "region_code", nullable = false) private String regionCode;
}
