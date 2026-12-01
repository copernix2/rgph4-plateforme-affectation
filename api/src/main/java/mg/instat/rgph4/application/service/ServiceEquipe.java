package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ServiceEquipe {

    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final mg.instat.rgph4.domain.repository.DistrictRepository districts;
    private final UtilisateurRepository utilisateurs;
    private final AffectationCommuneRepository affectations;
    private final PreZdRepository preZds;
    private final ServicePerimetre perimetre;
    private final ServiceJournal journal;

    @Transactional(readOnly = true)
    public List<Vues.EquipeVue> lister() {
        return perimetre.equipesVisibles().stream().map(this::vue).toList();
    }

    @Transactional(readOnly = true)
    public Vues.EquipeVue lire(Long id) { return vue(perimetre.equipeVisible(id)); }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeVue creer(Requetes.Equipe r) {
        int phase = r.phase() == null ? 1 : r.phase();
        if (equipes.findByPhaseAndCode(phase, r.code()).isPresent()) throw ErreurMetier.conflit("Le code d'équipe " + r.code() + " existe déjà pour cette phase");
        verifierRegion(r.regionCode());
        verifierDistrict(r.districtCode());
        Equipe e = equipes.save(Equipe.builder().code(r.code()).phase(phase).nom(r.nom()).regionCode(regionDe(r)).districtCode(r.districtCode())
                .actif(r.actif() == null || r.actif()).build());
        journal.tracer("EQUIPE_CREEE", "EQUIPE", e.getId(), Map.of("code", e.getCode()));
        return vue(e);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeVue modifier(Long id, Requetes.Equipe r) {
        Equipe e = equipes.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        equipes.findByPhaseAndCode(e.getPhase(), r.code()).filter(x -> !x.getId().equals(id))
                .ifPresent(x -> { throw ErreurMetier.conflit("Le code d'équipe " + r.code() + " existe déjà"); });
        verifierRegion(r.regionCode());
        verifierDistrict(r.districtCode());
        e.setCode(r.code()); e.setNom(r.nom()); e.setRegionCode(regionDe(r)); e.setDistrictCode(r.districtCode());
        if (r.actif() != null) e.setActif(r.actif());
        utilisateurs.findByEquipeIdOrderByNom(id).forEach(u -> { u.setRegionCode(e.getRegionCode()); u.setDistrictCode(e.getDistrictCode()); });
        journal.tracer("EQUIPE_MODIFIEE", "EQUIPE", id, Map.of("code", e.getCode(), "actif", e.isActif()));
        return vue(e);
    }

    private void verifierRegion(String code) {
        if (code != null && !regions.existsById(code)) throw ErreurMetier.invalide("Région inconnue : " + code);
    }

    private void verifierDistrict(String code) {
        if (code != null && !districts.existsById(code)) throw ErreurMetier.invalide("District inconnu : " + code);
    }

    /** La région vient du district quand il est donné. */
    private String regionDe(Requetes.Equipe r) {
        if (r.districtCode() != null) return districts.findById(r.districtCode()).map(mg.instat.rgph4.domain.entity.District::getRegionCode).orElse(r.regionCode());
        return r.regionCode();
    }

    private Vues.EquipeVue vue(Equipe e) {
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
        String chef = membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif())
                .map(Utilisateur::nomComplet).findFirst().orElse(null);
        int agents = (int) membres.stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count();
        List<String> communes = affectations.findByEquipeId(e.getId()).stream().map(AffectationCommune::getCommuneCode).sorted().toList();
        return new Vues.EquipeVue(e.getId(), e.getCode(), e.getPhase(), e.getNom(), e.getRegionCode(), e.getDistrictCode(), e.isActif(), chef, agents,
                communes, preZds.findByEquipeIdOrderByCode(e.getId()).size());
    }
}
