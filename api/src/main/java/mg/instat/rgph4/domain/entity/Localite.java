package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

/** Localité attendue dans une pré-ZD (sprint G3) : ce que l'agent doit trouver sur le terrain. */
@Entity @Table(name = "localites")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Localite {
    public enum Type { VILLAGE, HAMEAU, QUARTIER, AUTRE }
    public enum Source { SAISIE, IMPORT, SIG }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "pre_zd_code", nullable = false) private String preZdCode;
    @Column(nullable = false) private String nom;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Type type = Type.VILLAGE;
    @Column(name = "menages_estimes") private Integer menagesEstimes;
    private Double longitude;
    private Double latitude;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Source source = Source.SAISIE;
    @Builder.Default @Column(nullable = false) private int ordre = 0;
}
