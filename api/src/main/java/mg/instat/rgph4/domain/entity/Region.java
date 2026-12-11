package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity @Table(name = "regions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Region {
    @Id @Column(length = 4) private String code;
    @Column(nullable = false) private String nom;
}
