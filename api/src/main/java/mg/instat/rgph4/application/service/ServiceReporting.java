package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Reporting par équipe. Les statuts viennent de la plateforme ; les volumes collectés (structures, ménages) et la
 * dernière synchronisation viennent de CSWeb quand les sources de reporting sont configurées.
 * Les calculs sont mis en cache (Redis) ; le filtrage par périmètre se fait dans le contrôleur.
 */
@Service
@RequiredArgsConstructor
public class ServiceReporting {

    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final AffectationCommuneRepository affectations;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final DecoupageRepository decoupages;
    private final PaquetCarteRepository paquets;
    private final SourcesReporting sources;

    @Cacheable(cacheNames = "reporting", key = "'equipes'")
    @Transactional(readOnly = true)
    public ArrayList<Vues.AvancementEquipe> avancementEquipes() {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        List<PreZd> toutesPreZd = preZds.findAll();
        Map<String, List<Ilot>> ilotsParPreZd = ilots.findAll().stream().collect(Collectors.groupingBy(Ilot::getPreZdCode));
        ArrayList<Vues.AvancementEquipe> res = new ArrayList<>();
        for (Equipe e : equipes.findAllByOrderByCode()) {
            List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
            List<PreZd> pz = toutesPreZd.stream().filter(p -> e.getId().equals(p.getEquipeId())).toList();
            Set<String> codes = pz.stream().map(PreZd::getCode).collect(Collectors.toSet());
            List<Ilot> is = pz.stream().flatMap(p -> ilotsParPreZd.getOrDefault(p.getCode(), List.of()).stream()).toList();
            int termines = (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count();
            Long structures = null, menages = null;
            if (bo.isPresent()) {
                structures = bo.get().stream().filter(l -> codes.contains(l.preZd())).mapToLong(SourcesReporting.LigneBreakout::structures).sum();
                menages = bo.get().stream().filter(l -> codes.contains(l.preZd())).mapToLong(SourcesReporting.LigneBreakout::menages).sum();
            }
            Instant derniere = membres.stream().map(u -> synchros.get(u.getLogin().toLowerCase())).filter(Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
            res.add(new Vues.AvancementEquipe(e.getId(), e.getCode(), e.getNom(), e.getRegionCode(),
                    membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::nomComplet).findFirst().orElse(null),
                    (int) membres.stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count(),
                    affectations.findByEquipeId(e.getId()).size(), pz.size(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.EN_COURS).count(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS).count(),
                    (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                    is.size(), (int) is.stream().filter(i -> i.getAgentId() != null).count(), termines,
                    taux(termines, is.size()), structures, menages, derniere));
        }
        return res;
    }

    @Transactional(readOnly = true)
    public List<Vues.AvancementAgent> avancementAgents(Long equipeId) {
        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, Instant> synchros = sources.dernieresSynchros();
        return utilisateurs.findByEquipeIdOrderByNom(equipeId).stream().filter(u -> u.getRole() == Role.AGENT).map(u -> {
            List<Ilot> is = ilots.findByAgentId(u.getId());
            Long st = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::structures).sum()).orElse(null);
            Long me = bo.map(l -> l.stream().filter(x -> u.getLogin().equalsIgnoreCase(x.agent())).mapToLong(SourcesReporting.LigneBreakout::menages).sum()).orElse(null);
            return new Vues.AvancementAgent(u.getId(), u.getLogin(), u.nomComplet(), is.size(),
                    (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(), st, me, synchros.get(u.getLogin().toLowerCase()));
        }).toList();
    }

    @Cacheable(cacheNames = "reporting", key = "'synthese'")
    @Transactional(readOnly = true)
    public Vues.Synthese synthese() {
        List<PreZd> pz = preZds.findAll();
        List<Ilot> is = ilots.findAll();
        int termines = (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count();
        return new Vues.Synthese((int) equipes.count(), (int) communes.count(),
                (int) affectations.findAll().stream().map(AffectationCommune::getCommuneCode).distinct().count(),
                pz.size(), (int) pz.stream().filter(p -> p.getEquipeId() != null).count(),
                (int) pz.stream().filter(p -> p.getStatut() == StatutPreZd.VALIDEE).count(),
                decoupages.findByStatutOrderBySoumisLe(StatutDecoupage.SOUMIS).size(), is.size(), termines,
                (int) paquets.findAll().stream().filter(p -> p.getStatut() == StatutPaquet.PUBLIE).count(),
                taux(termines, is.size()), sources.avancementIlots().isPresent());
    }

    private static double taux(int n, int d) { return d == 0 ? 0 : Math.round(1000.0 * n / d) / 10.0; }
}
