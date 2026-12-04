package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Alerte métier émise vers l'extérieur (sprint G6) : ce qui a été envoyé, à qui, par quel canal, avec quel résultat. */
@Entity @Table(name = "alertes_envoyees")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AlerteEnvoyee {
    public enum Type { RETARD_DISTRICT, RESUME_QUOTIDIEN, TEST }
    public enum Statut { ENVOYEE, SANS_CANAL, ECHEC }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Type type;
    @Column(nullable = false) private String cle;
    @Column(name = "region_code") private String regionCode;
    @Column(name = "district_code") private String districtCode;
    @Column(nullable = false) private String sujet;
    @Column(nullable = false) private String texte;
    private String destinataires;
    private String canaux;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Statut statut;
    private String erreur;
    @Builder.Default @Column(name = "nb_anomalies", nullable = false) private int nbAnomalies = 0;
    @Builder.Default @Column(name = "envoye_le", nullable = false) private Instant envoyeLe = Instant.now();
}
