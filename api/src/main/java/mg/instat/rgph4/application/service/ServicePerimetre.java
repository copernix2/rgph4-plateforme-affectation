package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.AffectationCommuneRepository;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Contrôle du périmètre : le rôle ne suffit pas, l'objet doit être dans le territoire de l'utilisateur.
 *  - ADMIN, SUPERVISEUR_NATIONAL : tout le pays ;
 *  - SUPERVISEUR_REGIONAL : les communes de sa région et les équipes qui y travaillent ;
 *  - SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR : les communes de son district et les équipes qui y travaillent ;
 *  - GEOMATICIEN : tout le pays, en lecture (il dépose les cartes) ;
 *  - CHEF_EQUIPE : son équipe et les communes qui lui sont affectées ;
 *  - AGENT : seulement ce qui le concerne (ses îlots, leurs pré-ZD et communes, lui-même).
 * Gestion du territoire (vivier, membres des équipes) : ADMIN et SUPERVISEUR_NATIONAL partout ; SUPERVISEUR_REGIONAL dans sa région ;
 * SUPERVISEUR_DEPARTEMENTAL dans son district.
 */
@Service
@RequiredArgsConstructor
public class ServicePerimetre {

    private final UtilisateurCourant courant;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final AffectationCommuneRepository affectations;
    private final mg.instat.rgph4.domain.repository.IlotRepository ilots;
    private final mg.instat.rgph4.domain.repository.DistrictRepository districts;

    /** Codes des communes visibles, ou vide (Optional) pour « toutes ». */
    public Optional<Set<String>> communesVisibles() {
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return Optional.empty();
        if (u.role() == Role.AGENT) return Optional.of(preZds.findAllById(preZdDeLAgent(u)).stream().map(PreZd::getCommuneCode).collect(Collectors.toCollection(TreeSet::new)));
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
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return equipes.findAllByOrderByCode();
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
        Set<Long> ids = cv.isEmpty() ? new HashSet<>() : affectations.findByCommuneCodeIn(cv).stream()
                .map(AffectationCommune::getEquipeId).collect(Collectors.toSet());
        ids.removeAll(res.keySet());
        if (!ids.isEmpty()) equipes.findAllById(ids).forEach(e -> res.put(e.getId(), e));
        return res.values().stream().sorted(Comparator.comparing(Equipe::getCode)).toList();
    }

    public Equipe equipeVisible(Long equipeId) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        UtilisateurSession u = courant.utilisateur();
        boolean ok = u.voitToutLePays() || equipeId.equals(u.equipeId())
                || equipesVisibles().stream().anyMatch(x -> x.getId().equals(equipeId));
        if (!ok) throw ErreurMetier.interdit("Cette équipe n'est pas dans votre périmètre");
        return e;
    }

    public PreZd preZdVisible(String code) {
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return p;
        if (u.role() == Role.AGENT && !preZdDeLAgent(u).contains(code)) throw ErreurMetier.interdit("Vous n'avez pas d'îlot dans cette pré-ZD");
        if (u.role() == Role.CHEF_EQUIPE || u.role() == Role.AGENT) {
            if (p.getEquipeId() == null || !p.getEquipeId().equals(u.equipeId())) throw ErreurMetier.interdit("Cette pré-ZD n'est pas affectée à votre équipe");
            return p;
        }
        communeVisible(p.getCommuneCode());
        return p;
    }

    /** Pré-ZD où l'agent connecté a des îlots. */
    public Set<String> preZdDeLAgent(UtilisateurSession u) {
        return ilots.findByAgentId(u.id()).stream().map(Ilot::getPreZdCode).collect(Collectors.toCollection(TreeSet::new));
    }

    // ---------- gestion du territoire (vivier, membres des équipes) ----------

    /** La zone (région, district) est-elle dans le territoire que gère l'utilisateur ? null/null = sans zone (national seulement). */
    public boolean zoneGeree(String regionCode, String districtCode) {
        UtilisateurSession u = courant.utilisateur();
        if (u.estNational()) return true;
        String region = regionCode != null ? regionCode : districtCode == null ? null : districts.findById(districtCode).map(District::getRegionCode).orElse(null);
        return switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> u.regionCode() != null && u.regionCode().equals(region);
            case SUPERVISEUR_DEPARTEMENTAL -> u.districtCode() != null && u.districtCode().equals(districtCode);
            default -> false;
        };
    }

    /** Zone imposée par défaut à une personne ajoutée par un coordonnateur : sa région ou son district. */
    public String[] zoneParDefaut() {
        UtilisateurSession u = courant.utilisateur();
        return switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> new String[]{u.regionCode(), null};
            case SUPERVISEUR_DEPARTEMENTAL -> new String[]{u.regionCode() != null ? u.regionCode()
                    : districts.findById(u.districtCode()).map(District::getRegionCode).orElse(null), u.districtCode()};
            default -> new String[]{null, null};
        };
    }

    /** Équipe que l'utilisateur peut recomposer (ajout ou retrait d'agents) : celles de son territoire. */
    public Equipe equipeGeree(Long equipeId) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        if (!zoneGeree(e.getRegionCode(), e.getDistrictCode()))
            throw ErreurMetier.interdit("L'équipe " + e.getCode() + " n'est pas dans votre territoire");
        return e;
    }

    /** Le chef d'équipe n'agit que sur les pré-ZD de sa propre équipe. */
    public PreZd preZdDuChef(String code) {
        UtilisateurSession u = courant.utilisateur();
        PreZd p = preZds.findById(code).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + code));
        if (u.role() != Role.CHEF_EQUIPE || p.getEquipeId() == null || !p.getEquipeId().equals(u.equipeId())) {
            throw ErreurMetier.interdit("Seul le chef de l'équipe affectée à cette pré-ZD peut faire cette action");
        }
        return p;
    }
}
