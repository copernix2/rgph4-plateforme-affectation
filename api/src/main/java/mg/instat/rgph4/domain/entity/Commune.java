package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

/** Commune. La géométrie (colonnes geom et point, PostGIS) est lue et écrite en SQL natif. */
@Entity @Table(name = "communes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Commune {
    @Id private String code;
    @Column(nullable = false) private String nom;
    @Column(name = "district_code", nullable = false) private String districtCode;
    private String milieu;
    /** Nombre de fokontany et de ZD prévues selon la liste nationale des communes (labo SIG). */
    @Column(name = "nb_fokontany") private Integer nbFokontany;
    @Column(name = "nb_zd_prevues") private Integer nbZdPrevues;
    /** Population projetée (projection INSTAT), montrée au contrôle sur le web et dans le cahier commune de la tablette. */
    @Column(name = "population_projetee") private Integer populationProjetee;
}
