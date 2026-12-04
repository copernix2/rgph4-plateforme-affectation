package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Découpage final pré-ZD → ZD : soumis par le chef d'équipe en fin de processus, validé ou rejeté par le central. */
@Service
@RequiredArgsConstructor
public class ServiceDecoupage {

    private final UtilisateurCourant courant;
    private final DecoupageRepository decoupages;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final EquipeRepository equipes;
    private final ServicePerimetre perimetre;
    private final ServiceJournal journal;
    private final ServiceDepotCsweb depot;
    private final ServiceZd zd;

    @Transactional(readOnly = true)
    public List<Vues.DecoupageVue> lister(StatutDecoupage statut, String preZd) {
        UtilisateurSession u = courant.utilisateur();
        List<Decoupage> liste = preZd != null ? decoupages.findByPreZdCodeOrderByVersionDesc(preZd)
                : statut != null ? decoupages.findByStatutOrderBySoumisLe(statut) : decoupages.findAllByOrderBySoumisLeDesc();
        if (preZd != null) perimetre.preZdVisible(preZd);
        Map<String, PreZd> pz = preZds.findAllById(liste.stream().map(Decoupage::getPreZdCode).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(PreZd::getCode, p -> p));
        Set<Long> visibles = u.voitToutLePays() ? null : perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        return liste.stream()
                .filter(d -> statut == null || d.getStatut() == statut)
                .filter(d -> visibles == null || (pz.get(d.getPreZdCode()) != null && visibles.contains(pz.get(d.getPreZdCode()).getEquipeId())))
                .map(d -> vue(d, pz.get(d.getPreZdCode()))).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue soumettre(Requetes.SoumettreDecoupage r) {
        PreZd p = perimetre.preZdDuChef(r.preZdCode());
        if (p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS) throw ErreurMetier.conflit("Un découpage est déjà en attente de validation pour cette pré-ZD");
        if (p.getStatut() == StatutPreZd.VALIDEE) throw ErreurMetier.conflit("Le découpage de cette pré-ZD est déjà validé");

        Set<String> attendus = ilots.findByPreZdCodeOrderByNumero(p.getCode()).stream().map(Ilot::getNumero).collect(Collectors.toCollection(TreeSet::new));
        if (attendus.isEmpty()) throw ErreurMetier.invalide("La pré-ZD n'a aucun îlot");
        Set<String> vus = new HashSet<>();
        Set<String> numerosZd = new HashSet<>();
        for (Requetes.ZdSoumise z : r.zds()) {
            if (!numerosZd.add(z.numero())) throw ErreurMetier.invalide("Numéro de ZD en double : " + z.numero());
            for (String i : z.ilots()) {
                if (!attendus.contains(i)) throw ErreurMetier.invalide("L'îlot " + i + " (ZD " + z.numero() + ") n'appartient pas à la pré-ZD");
                if (!vus.add(i)) throw ErreurMetier.invalide("L'îlot " + i + " est placé dans plusieurs ZD");
            }
        }
        Set<String> oublies = new TreeSet<>(attendus);
        oublies.removeAll(vus);
        if (!oublies.isEmpty()) throw ErreurMetier.invalide("Îlots non placés dans une ZD : " + String.join(", ", oublies));

        Decoupage d = Decoupage.builder().preZdCode(p.getCode()).version(decoupages.derniereVersion(p.getCode()) + 1)
                .soumisPar(courant.utilisateur().login()).commentaire(r.commentaire()).build();
        for (Requetes.ZdSoumise z : r.zds()) {
            d.getZds().add(Zd.builder().decoupage(d).numero(z.numero()).ilots(z.ilots().toArray(String[]::new))
                    .menages(z.menages()).population(z.population()).build());
        }
        decoupages.save(d);
        p.setStatut(StatutPreZd.DECOUPAGE_SOUMIS);
        journal.tracer("DECOUPAGE_SOUMIS", "PRE_ZD", p.getCode(), Map.of("version", d.getVersion(), "nbZd", r.zds().size()));
        depot.demanderManifestes(Set.of(p.getEquipeId()));
        return vue(d, p);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue valider(Long id) {
        Decoupage d = enAttente(id);
        PreZd p = perimetre.preZdVisible(d.getPreZdCode());
        d.setStatut(StatutDecoupage.VALIDE);
        d.setDecidePar(courant.utilisateur().login());
        d.setDecideLe(Instant.now());
        p.setStatut(StatutPreZd.VALIDEE);
        List<String> limites = zd.publierLimites(d, p); // sprint G12 : les limites des ZD validées redescendent vers les tablettes
        journal.tracer("DECOUPAGE_VALIDE", "PRE_ZD", p.getCode(), Map.of("version", d.getVersion(), "limitesZd", limites));
        depot.demanderManifestes(Set.of(p.getEquipeId()));
        return vue(d, p);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue rejeter(Long id, String motif) {
        Decoupage d = enAttente(id);
        PreZd p = perimetre.preZdVisible(d.getPreZdCode());
        d.setStatut(StatutDecoupage.REJETE);
        d.setMotifRejet(motif);
        d.setDecidePar(courant.utilisateur().login());
        d.setDecideLe(Instant.now());
        p.setStatut(StatutPreZd.EN_COURS);
        journal.tracer("DECOUPAGE_REJETE", "PRE_ZD", p.getCode(), Map.of("version", d.getVersion(), "motif", motif));
        depot.demanderManifestes(Set.of(p.getEquipeId()));
        return vue(d, p);
    }

    private Decoupage enAttente(Long id) {
        Decoupage d = decoupages.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Découpage introuvable"));
        if (d.getStatut() != StatutDecoupage.SOUMIS) throw ErreurMetier.conflit("Ce découpage a déjà été traité");
        return d;
    }

    private Vues.DecoupageVue vue(Decoupage d, PreZd p) {
        String eq = p == null || p.getEquipeId() == null ? null : equipes.findById(p.getEquipeId()).map(Equipe::getCode).orElse(null);
        return new Vues.DecoupageVue(d.getId(), d.getPreZdCode(), eq, d.getVersion(), d.getStatut(), d.getSoumisPar(), d.getSoumisLe(),
                d.getDecidePar(), d.getDecideLe(), d.getCommentaire(), d.getMotifRejet(),
                d.getZds().stream().map(z -> new Vues.ZdVue(z.getNumero(), List.of(z.getIlots()), z.getMenages(), z.getPopulation())).toList());
    }
}
