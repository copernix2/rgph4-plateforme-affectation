package mg.instat.rgph4.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Entity @Table(name = "zd")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Zd {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @JsonIgnore @ManyToOne(optional = false) @JoinColumn(name = "decoupage_id") private Decoupage decoupage;
    @Column(nullable = false) private String numero;
    @Column(nullable = false, columnDefinition = "text[]") private String[] ilots;
    private Integer menages;
    private Integer population;
}
