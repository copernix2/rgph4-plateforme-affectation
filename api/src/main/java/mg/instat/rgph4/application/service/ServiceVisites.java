package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Sprint G10 : fiches de visite de contrôle. Le contrôleur (ou un superviseur) consigne sa visite auprès d'une équipe :
 * date, pré-ZD, îlots vérifiés sur la carte, structures recomptées, conformité, constats et recommandations.
 * Visible dans la fiche équipe ; l'auteur ou l'admin peut corriger ou supprimer la fiche.
 */
@Service
public class ServiceVisites {

    private final VisiteControleRepository visites;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final UtilisateurRepository utilisateurs;
    private final ServicePerimetre perimetre;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final Clock horloge;

    public ServiceVisites(VisiteControleRepository visites, EquipeRepository equipes, PreZdRepository preZds, IlotRepository ilots, UtilisateurRepository utilisateurs,
                          ServicePerimetre perimetre, UtilisateurCourant courant, ServiceJournal journal, Clock horloge) {
        this.visites = visites; this.equipes = equipes; this.preZds = preZds; this.ilots = ilots; this.utilisateurs = utilisateurs;
        this.perimetre = perimetre; this.courant = courant; this.journal = journal; this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public List<Vues.VisiteVue> lister(Long equipeId) {
        if (equipeId != null) { perimetre.equipeVisible(equipeId); return vues(visites.findByEquipeIdOrderByDateVisiteDescIdDesc(equipeId)); }
        Set<Long> visibles = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        UtilisateurSession u = courant.utilisateur();
        return vues(visites.findAllByOrderByDateVisiteDescIdDesc().stream().filter(v -> u.voitToutLePays() || visibles.contains(v.getEquipeId()) || v.getEquipeId().equals(u.equipeId())).toList());
    }

    @Transactional
    public Vues.VisiteVue creer(Requetes.Visite r) {
        Equipe e = perimetre.equipeVisible(r.equipeId());
        VisiteControle v = VisiteControle.builder().equipeId(e.getId()).controleurLogin(courant.utilisateur().login()).creeLe(horloge.instant()).build();
        appliquer(v, e, r);
        v = visites.save(v);
        journal.tracer("VISITE_CREEE", "EQUIPE", e.getId(), Map.of("visite", v.getId(), "code", e.getCode(), "date", v.getDateVisite().toString(), "conforme", String.valueOf(v.getConforme())));
        return vues(List.of(v)).get(0);
    }

    @Transactional
    public Vues.VisiteVue modifier(Long id, Requetes.Visite r) {
        VisiteControle v = visiteModifiable(id);
        Equipe e = perimetre.equipeVisible(r.equipeId());
        if (!e.getId().equals(v.getEquipeId())) throw ErreurMetier.invalide("Une fiche de visite ne change pas d'équipe");
        appliquer(v, e, r);
        v.setModifieLe(horloge.instant());
        journal.tracer("VISITE_MODIFIEE", "EQUIPE", e.getId(), Map.of("visite", id));
        return vues(List.of(v)).get(0);
    }

    @Transactional
    public void supprimer(Long id) {
        VisiteControle v = visiteModifiable(id);
        visites.delete(v);
        journal.tracer("VISITE_SUPPRIMEE", "EQUIPE", v.getEquipeId(), Map.of("visite", id));
    }

    private void appliquer(VisiteControle v, Equipe e, Requetes.Visite r) {
        if (r.dateVisite().isAfter(LocalDate.now(horloge).plusDays(1))) throw ErreurMetier.invalide("La date de visite est dans le futur");
        String preZd = r.preZdCode() == null || r.preZdCode().isBlank() ? null : r.preZdCode().trim();
        List<String> ilotsOk = r.ilotsVerifies() == null ? List.of() : r.ilotsVerifies().stream().map(String::trim).filter(x -> !x.isEmpty()).distinct().toList();
        if (preZd != null) {
            PreZd p = preZds.findById(preZd).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD introuvable : " + preZd));
            if (!e.getId().equals(p.getEquipeId())) throw ErreurMetier.invalide("La pré-ZD " + preZd + " n'est pas affectée à l'équipe " + e.getCode());
            Set<String> numeros = ilots.findByPreZdCodeOrderByNumero(preZd).stream().map(Ilot::getNumero).collect(Collectors.toSet());
            for (String i : ilotsOk) if (!numeros.contains(i)) throw ErreurMetier.invalide("Îlot " + i + " inconnu dans la pré-ZD " + preZd);
        } else if (!ilotsOk.isEmpty()) throw ErreurMetier.invalide("Indiquez la pré-ZD des îlots vérifiés");
        if (r.structuresVerifiees() != null && r.structuresVerifiees() < 0) throw ErreurMetier.invalide("Structures vérifiées négatives");
        v.setPreZdCode(preZd); v.setDateVisite(r.dateVisite()); v.setIlotsVerifies(ilotsOk.toArray(String[]::new)); v.setStructuresVerifiees(r.structuresVerifiees());
        v.setConforme(r.conforme()); v.setConstats(r.constats().trim()); v.setRecommandations(r.recommandations() == null || r.recommandations().isBlank() ? null : r.recommandations().trim());
    }

    private VisiteControle visiteModifiable(Long id) {
        VisiteControle v = visites.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Fiche de visite introuvable"));
        perimetre.equipeVisible(v.getEquipeId());
        UtilisateurSession u = courant.utilisateur();
        if (!u.a(mg.instat.rgph4.domain.entity.Permission.COMPTES_GERER) && !u.login().equalsIgnoreCase(v.getControleurLogin())) throw ErreurMetier.interdit("Seul l'auteur de la fiche (ou l'administrateur) peut la modifier");
        return v;
    }

    private List<Vues.VisiteVue> vues(List<VisiteControle> l) {
        Map<Long, String> codes = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Equipe::getCode));
        Map<String, String> noms = utilisateurs.findAll().stream().collect(Collectors.toMap(x -> x.getLogin().toLowerCase(Locale.ROOT), Utilisateur::nomComplet, (a, b) -> a));
        return l.stream().map(v -> new Vues.VisiteVue(v.getId(), v.getEquipeId(), codes.get(v.getEquipeId()), v.getPreZdCode(), v.getDateVisite(), v.getControleurLogin(),
                noms.get(v.getControleurLogin().toLowerCase(Locale.ROOT)), List.of(v.getIlotsVerifies() == null ? new String[0] : v.getIlotsVerifies()), v.getStructuresVerifiees(), v.getConforme(),
                v.getConstats(), v.getRecommandations(), v.getCreeLe(), v.getModifieLe())).toList();
    }
}
