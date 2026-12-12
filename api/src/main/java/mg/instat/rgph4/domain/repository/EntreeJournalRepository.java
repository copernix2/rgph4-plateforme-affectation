package mg.instat.rgph4.domain.repository;

import mg.instat.rgph4.domain.entity.EntreeJournal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EntreeJournalRepository extends JpaRepository<EntreeJournal, Long> {
    Page<EntreeJournal> findAllByOrderByHorodatageDesc(Pageable p);
    Page<EntreeJournal> findByUtilisateurOrderByHorodatageDesc(String utilisateur, Pageable p);
    Page<EntreeJournal> findByObjetTypeOrderByHorodatageDesc(String objetType, Pageable p);
}
