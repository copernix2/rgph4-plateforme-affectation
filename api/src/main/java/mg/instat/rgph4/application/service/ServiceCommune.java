package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Détail d'une commune : pour chaque pré-ZD, l'équipe, la carte publiée, et les données arrivées dans CSWeb
 * (structures, ménages, dernière mise à jour, dernière synchronisation des tablettes), avec les alertes.
 */
@Service
@RequiredArgsConstructor
public class ServiceCommune {

    /** Au-delà de ce délai sans synchronisation, une pré-ZD en cours est signalée en retard. */
    static final Duration RETARD = Duration.ofHours(48);

    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final AffectationCommuneRepository affectations;
    private final PaquetCarteRepository paquets;
    private final SourcesReporting sources;
    private final ServicePerimetre perimetre;

    @Transactional(readOnly = true)
    public Vues.DetailCommune detail(String code) {
        Commune c = perimetre.communeVisible(code);
        District d = districts.findById(c.getDistrictCode()).orElse(null);
        Region r = d == null ? null : regions.findById(d.getRegionCode()).orElse(null);
        List<PreZd> pz = preZds.findByCommuneCodeOrderByCode(code);
        Map<String, List<Ilot>> ilotsParPreZd = ilots.findByPreZdCodeIn(pz.stream().map(PreZd::getCode).toList()).stream()
                .collect(Collectors.groupingBy(Ilot::getPreZdCode));
        Map<Long, Equipe> eqs = equipes.findAllById(affectations.findByCommuneCode(code).stream().map(AffectationCommune::getEquipeId).toList())
                .stream().collect(Collectors.toMap(Equipe::getId, e -> e, (a, b) -> a, TreeMap::new));
        pz.stream().map(PreZd::getEquipeId).filter(Objects::nonNull).filter(id -> !eqs.containsKey(id))
                .forEach(id -> equipes.findById(id).ifPresent(e -> eqs.put(id, e)));
        Map<Long, List<Utilisateur>> membres = new HashMap<>();
        eqs.keySet().forEach(id -> membres.put(id, utilisateurs.findByEquipeIdOrderByNom(id)));
        Map<Long, Utilisateur> parId = membres.values().stream().flatMap(List::stream).collect(Collectors.toMap(Utilisateur::getId, u -> u, (a, b) -> a));

        Optional<List<SourcesReporting.LigneBreakout>> bo = sources.avancementIlots();
        Map<String, List<SourcesReporting.LigneBreakout>> boParPreZd = bo.map(l -> l.stream().collect(Collectors.groupingBy(SourcesReporting.LigneBreakout::preZd))).orElse(Map.of());
        Map<String, Instant> synchros = sources.dernieresSynchros();
        List<PaquetCarte> publies = paquets.findByStatutAndCommuneCodeIn(StatutPaquet.PUBLIE, List.of(code));
        Vues.CarteVue vecteur = publies.stream().filter(p -> p.getType() == TypePaquet.VECTEUR_COMMUNE).findFirst().map(Vues.CarteVue::de).orElse(null);
        Instant maintenant = Instant.now();

        List<Vues.DetailPreZd> lignes = new ArrayList<>();
        int affectees = 0, avecCarte = 0, avecDonnees = 0, validees = 0, enRetard = 0, menEst = 0;
        long menages = 0, structures = 0;
        for (PreZd p : pz) {
            List<Ilot> is = ilotsParPreZd.getOrDefault(p.getCode(), List.of());
            Set<Long> agents = is.stream().map(Ilot::getAgentId).filter(Objects::nonNull).collect(Collectors.toSet());
            Equipe e = p.getEquipeId() == null ? null : eqs.get(p.getEquipeId());
            Vues.CarteVue raster = publies.stream().filter(x -> x.getType() == TypePaquet.RASTER_PREZD && p.getCode().equals(x.getPreZdCode()))
                    .findFirst().map(Vues.CarteVue::de).orElse(null);
            List<SourcesReporting.LigneBreakout> lb = boParPreZd.getOrDefault(p.getCode(), List.of());
            boolean recues = !lb.isEmpty();
            Long st = bo.isPresent() ? lb.stream().mapToLong(SourcesReporting.LigneBreakout::structures).sum() : null;
            Long me = bo.isPresent() ? lb.stream().mapToLong(SourcesReporting.LigneBreakout::menages).sum() : null;
            Instant maj = lb.stream().map(SourcesReporting.LigneBreakout::derniereMaj).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
            Instant synchro = agents.stream().map(parId::get).filter(Objects::nonNull).map(u -> synchros.get(u.getLogin().toLowerCase()))
                    .filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
            Instant derniere = maj != null ? maj : synchro;
            boolean enCours = p.getStatut() == StatutPreZd.EN_COURS || (p.getStatut() == StatutPreZd.AFFECTEE && !agents.isEmpty());
            boolean retard = enCours && derniere != null && Duration.between(derniere, maintenant).compareTo(RETARD) > 0;
            String alerte = null;
            if (e == null) alerte = "à affecter";
            else if (raster == null) alerte = "carte à produire";
            else if (retard) alerte = "sans synchro depuis " + Duration.between(derniere, maintenant).toDays() + " j";
            else if (bo.isPresent() && enCours && !recues) alerte = "aucune donnée reçue";

            if (e != null) affectees++;
            if (raster != null) avecCarte++;
            if (recues) avecDonnees++;
            if (p.getStatut() == StatutPreZd.VALIDEE) validees++;
            if (retard) enRetard++;
            if (p.getMenagesEstimes() != null) menEst += p.getMenagesEstimes();
            if (me != null) menages += me;
            if (st != null) structures += st;
            lignes.add(new Vues.DetailPreZd(p.getCode(), p.getNumero(), p.getStatut(), p.getEquipeId(), e == null ? null : e.getCode(),
                    is.size(), (int) is.stream().filter(i -> i.getAgentId() != null).count(),
                    (int) is.stream().filter(i -> i.getStatut() == StatutIlot.TERMINE).count(), agents.size(), p.getMenagesEstimes(),
                    raster, recues, st, me, maj, synchro, retard, alerte));
        }
        List<Vues.EquipeAffectee> ea = eqs.values().stream().map(e -> new Vues.EquipeAffectee(e.getId(), e.getCode(), e.getNom(),
                membres.get(e.getId()).stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::nomComplet).findFirst().orElse(null),
                (int) membres.get(e.getId()).stream().filter(u -> u.getRole() == Role.AGENT && u.isActif()).count(),
                pz.stream().filter(p -> e.getId().equals(p.getEquipeId())).map(PreZd::getNumero).toList())).toList();
        return new Vues.DetailCommune(c.getCode(), c.getNom(), c.getMilieu(), c.getDistrictCode(), d == null ? null : d.getNom(),
                d == null ? null : d.getRegionCode(), r == null ? null : r.getNom(), ea, vecteur, pz.size(), affectees, avecCarte,
                avecDonnees, validees, enRetard, menEst, bo.isPresent() ? menages : null, bo.isPresent() ? structures : null,
                bo.isPresent(), !synchros.isEmpty(), lignes);
    }

    /** Données de listing de la commune reçues dans CSWeb, en CSV (séparateur ;), pour le labo SIG. */
    @Transactional(readOnly = true)
    public String exporterDonneesCsv(String code) {
        perimetre.communeVisible(code);
        List<SourcesReporting.LigneBreakout> bo = sources.avancementIlots()
                .orElseThrow(() -> new ErreurMetier(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "La base de breakout CSWeb n'est pas branchée : aucune donnée à récupérer"));
        Set<String> codes = preZds.findByCommuneCodeOrderByCode(code).stream().map(PreZd::getCode).collect(Collectors.toSet());
        StringBuilder sb = new StringBuilder("commune;pre_zd;ilot;agent;structures;menages;derniere_maj\n");
        bo.stream().filter(l -> codes.contains(l.preZd()))
                .sorted(Comparator.comparing(SourcesReporting.LigneBreakout::preZd).thenComparing(l -> l.ilot() == null ? "" : l.ilot()))
                .forEach(l -> sb.append(code).append(';').append(l.preZd()).append(';').append(n(l.ilot())).append(';').append(n(l.agent()))
                        .append(';').append(l.structures()).append(';').append(l.menages()).append(';')
                        .append(l.derniereMaj() == null ? "" : l.derniereMaj()).append('\n'));
        return sb.toString();
    }

    private static String n(String s) { return s == null ? "" : s; }
}
