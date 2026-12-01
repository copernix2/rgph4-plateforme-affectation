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
        if (equipes.findByCode(r.code()).isPresent()) throw ErreurMetier.conflit("Le code d'équipe " + r.code() + " existe déjà");
        verifierRegion(r.regionCode());
        Equipe e = equipes.save(Equipe.builder().code(r.code()).nom(r.nom()).regionCode(r.regionCode())
                .actif(r.actif() == null || r.actif()).build());
        journal.tracer("EQUIPE_CREEE", "EQUIPE", e.getId(), Map.of("code", e.getCode()));
        return vue(e);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.EquipeVue modifier(Long id, Requetes.Equipe r) {
        Equipe e = equipes.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        equipes.findByCode(r.code()).filter(x -> !x.getId().equals(id))
                .ifPresent(x -> { throw ErreurMetier.conflit("Le code d'équipe " + r.code() + " existe déjà"); });
        verifierRegion(r.regionCode());
        e.setCode(r.code()); e.setNom(r.nom()); e.setRegionCode(r.regionCode());
        if (r.actif() != null) e.setActif(r.actif());
        utilisateurs.findByEquipeIdOrderByNom(id).forEach(u -> u.setRegionCode(r.regionCode()));
        journal.tracer("EQUIPE_MODIFIEE", "EQUIPE", id, Map.of("code", e.getCode(), "actif", e.isActif()));
        return vue(e);
    }

    private void verifierRegion(String code) {
        if (code != null && !regions.existsById(code)) throw ErreurMetier.invalide("Région inconnue : " + code);
    }

    private Vues.EquipeVue vue(Equipe e) {
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
        String chef = membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif())
                .map(Utilisateur::nomComplet).findFirst().orElse(null);
        int agents = (int) membres.stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count();
        List<String> communes = affectations.findByEquipeId(e.getId()).stream().map(AffectationCommune::getCommuneCode).sorted().toList();
        return new Vues.EquipeVue(e.getId(), e.getCode(), e.getNom(), e.getRegionCode(), e.isActif(), chef, agents,
                communes, preZds.findByEquipeIdOrderByCode(e.getId()).size());
    }
}
