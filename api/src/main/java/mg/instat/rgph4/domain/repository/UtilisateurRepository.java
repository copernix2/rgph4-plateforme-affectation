package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UtilisateurRepository extends JpaRepository<Utilisateur, Long> {
    Optional<Utilisateur> findByLoginIgnoreCase(String login);
    Optional<Utilisateur> findFirstByEmailIgnoreCase(String email);
    boolean existsByLoginIgnoreCase(String login);
    List<Utilisateur> findByEquipeIdOrderByNom(Long equipeId);
    List<Utilisateur> findByEquipeIdAndRole(Long equipeId, Role role);
    List<Utilisateur> findAllByOrderByLogin();
    List<Utilisateur> findByRegionCodeOrderByLogin(String regionCode);
    /** Membres de toutes les équipes en une requête (reporting). */
    List<Utilisateur> findByEquipeIdIsNotNullOrderByNom();
    List<Utilisateur> findByRoleAndActifTrueAndEquipeIdIsNotNullOrderByNom(Role role);
}
