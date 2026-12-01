package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.infrastructure.security.Courant;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.stereotype.Service;

import java.util.List;

/** Contrôle du périmètre : le rôle ne suffit pas, l'objet doit appartenir à l'équipe ou à la région de l'utilisateur. */
@Service
@RequiredArgsConstructor
public class ServicePerimetre {

    private final EquipeRepository equipes;
    private final PreZdRepository preZds;

    public List<Equipe> equipesVisibles() {
        UtilisateurPrincipal u = Courant.utilisateur();
        if (u.estNational()) return equipes.findAllByOrderByCode();
        if (u.role() == Role.SUPERVISEUR) return equipes.findByRegionCodeOrderByCode(u.regionCode());
        return u.equipeId() == null ? List.of() : equipes.findById(u.equipeId()).map(List::of).orElse(List.of());
    }

    public Equipe equipeVisible(Long equipeId) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        UtilisateurPrincipal u = Courant.utilisateur();
        boolean ok = u.estNational()
                || (u.role() == Role.SUPERVISEUR && u.regionCode() != null && u.regionCode().equals(e.getRegionCode()))
                || (equipeId.equals(u.equipeId()));
        if (!ok) throw ErreurMetier.interdit("Cette équipe n'est pas dans votre périmètre");
        return e;
    }

    public PreZd preZdVisible(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        UtilisateurPrincipal u = Courant.utilisateur();
        if (u.estNational()) return p;
        if (p.getEquipeId() == null) throw ErreurMetier.interdit("Cette pré-ZD n'est affectée à aucune équipe");
        equipeVisible(p.getEquipeId());
        return p;
    }

    /** Le chef d'équipe n'agit que sur les pré-ZD de sa propre équipe. */
    public PreZd preZdDuChef(String code) {
        UtilisateurPrincipal u = Courant.utilisateur();
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        if (u.role() != Role.CHEF_EQUIPE || p.getEquipeId() == null || !p.getEquipeId().equals(u.equipeId())) {
            throw ErreurMetier.interdit("Seul le chef de l'équipe affectée à cette pré-ZD peut faire cette action");
        }
        return p;
    }
}
