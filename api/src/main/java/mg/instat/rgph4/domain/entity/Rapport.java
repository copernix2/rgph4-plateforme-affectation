package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** Rapport de coordination généré et archivé (sprint G9). */
@Entity @Table(name = "rapports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Rapport {
    public enum Type { HEBDOMADAIRE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Type type;
    @Column(nullable = false, length = 200) private String titre;
    @Column(name = "region_code", length = 4) private String regionCode;
    @Column(name = "periode_du", nullable = false) private LocalDate periodeDu;
    @Column(name = "periode_au", nullable = false) private LocalDate periodeAu;
    @Builder.Default @Column(name = "genere_le", nullable = false) private Instant genereLe = Instant.now();
    @Column(name = "genere_par", length = 80) private String generePar;
    @Column(nullable = false, length = 300) private String chemin;
    @Builder.Default @Column(name = "taille_octets", nullable = false) private long tailleOctets = 0;
}
