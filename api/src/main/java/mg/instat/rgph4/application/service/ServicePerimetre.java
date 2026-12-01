package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.AffectationCommuneRepository;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.infrastructure.security.Courant;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Contrôle du périmètre : le rôle ne suffit pas, l'objet doit être dans le territoire de l'utilisateur.
 *  - ADMIN, SUPERVISEUR_NATIONAL : tout le pays ;
 *  - SUPERVISEUR_REGIONAL : les communes de sa région et les équipes qui y travaillent ;
 *  - SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR : les communes de son district et les équipes qui y travaillent ;
 *  - CHEF_EQUIPE, AGENT : leur équipe et les communes qui lui sont affectées.
 */
@Service
@RequiredArgsConstructor
public class ServicePerimetre {

    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final AffectationCommuneRepository affectations;

    /** Codes des communes visibles, ou vide (Optional) pour « toutes ». */
    public Optional<Set<String>> communesVisibles() {
        UtilisateurPrincipal u = Courant.utilisateur();
        if (u.estNational()) return Optional.empty();
        List<Commune> liste = switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> u.regionCode() == null ? List.of() : communes.findByRegion(u.regionCode());
            case SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR -> u.districtCode() == null ? List.of() : communes.findByDistrictCodeOrderByNom(u.districtCode());
            default -> List.of();
        };
        Set<String> codes = liste.stream().map(Commune::getCode).collect(Collectors.toCollection(TreeSet::new));
        if (u.equipeId() != null) affectations.findByEquipeId(u.equipeId()).forEach(a -> codes.add(a.getCommuneCode()));
        return Optional.of(codes);
    }

    public Commune communeVisible(String code) {
        Commune c = communes.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Commune introuvable : " + code));
        Optional<Set<String>> v = communesVisibles();
        if (v.isPresent() && !v.get().contains(code)) throw ErreurMetier.interdit("Cette commune n'est pas dans votre périmètre");
        return c;
    }

    public List<Equipe> equipesVisibles() {
        UtilisateurPrincipal u = Courant.utilisateur();
        if (u.estNational()) return equipes.findAllByOrderByCode();
        if (u.role() == Role.CHEF_EQUIPE || u.role() == Role.AGENT) {
            return u.equipeId() == null ? List.of() : equipes.findById(u.equipeId()).map(List::of).orElse(List.of());
        }
        Map<Long, Equipe> res = new TreeMap<>();
        List<Equipe> territoire = switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> u.regionCode() == null ? List.of() : equipes.findByRegionCodeOrderByCode(u.regionCode());
            case SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR -> u.districtCode() == null ? List.of() : equipes.findByDistrictCodeOrderByCode(u.districtCode());
            default -> List.of();
        };
        territoire.forEach(e -> res.put(e.getId(), e));
        // équipes venues d'ailleurs mais affectées à une commune du territoire
        Set<String> cv = communesVisibles().orElse(Set.of());
        Set<Long> ids = affectations.findAll().stream().filter(a -> cv.contains(a.getCommuneCode()))
                .map(AffectationCommune::getEquipeId).collect(Collectors.toSet());
        ids.removeAll(res.keySet());
        if (!ids.isEmpty()) equipes.findAllById(ids).forEach(e -> res.put(e.getId(), e));
        return res.values().stream().sorted(Comparator.comparing(Equipe::getCode)).toList();
    }

    public Equipe equipeVisible(Long equipeId) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        UtilisateurPrincipal u = Courant.utilisateur();
        boolean ok = u.estNational() || equipeId.equals(u.equipeId())
                || equipesVisibles().stream().anyMatch(x -> x.getId().equals(equipeId));
        if (!ok) throw ErreurMetier.interdit("Cette équipe n'est pas dans votre périmètre");
        return e;
    }

    public PreZd preZdVisible(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        UtilisateurPrincipal u = Courant.utilisateur();
        if (u.estNational()) return p;
        if (u.role() == Role.CHEF_EQUIPE || u.role() == Role.AGENT) {
            if (p.getEquipeId() == null || !p.getEquipeId().equals(u.equipeId())) throw ErreurMetier.interdit("Cette pré-ZD n'est pas affectée à votre équipe");
            return p;
        }
        communeVisible(p.getCommuneCode());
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
