package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.RoleParametre;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoleParametreRepository extends JpaRepository<RoleParametre, Long> {
    Optional<RoleParametre> findByCode(String code);
    List<RoleParametre> findAllByOrderBySystemeDescIdAsc();
    List<RoleParametre> findByCodeIn(java.util.Collection<String> codes);
}
