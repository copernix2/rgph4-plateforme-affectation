package mg.instat.rgph4.application.dto;

import java.util.List;

/**
 * État de la réplication PostgreSQL (sprint G15), lu sur la base principale : rôle de ce serveur et secondaires raccordés.
 * @param primaire       ce serveur est le primaire (false = secondaire en réplication, non promu)
 * @param secondaires    secondaires raccordés en flux (adresse, état, retard d'application en octets)
 */
public record EtatReplication(boolean primaire, List<Secondaire> secondaires) {
    public record Secondaire(String adresse, String etat, Long retardOctets, Double retardSecondes) {}
}
