package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.CommentaireSignalement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CommentaireSignalementRepository extends JpaRepository<CommentaireSignalement, Long> {
    List<CommentaireSignalement> findBySignalementIdOrderByLe(Long signalementId);
    List<CommentaireSignalement> findBySignalementIdInOrderByLe(Collection<Long> ids);
}
