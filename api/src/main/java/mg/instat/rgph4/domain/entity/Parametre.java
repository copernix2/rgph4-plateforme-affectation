package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Réglage de la plateforme modifiable sur le web (clé → valeur), par exemple la phase par défaut. */
@Entity @Table(name = "parametres")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Parametre {
    public static final String PHASE_PAR_DEFAUT = "phase_par_defaut";

    @Id @Column(length = 64) private String cle;
    @Column(nullable = false) private String valeur;
    @Column(name = "modifie_le", nullable = false) private Instant modifieLe;
    @Column(name = "modifie_par") private String modifiePar;
}
