package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.dto.Vues.ControlePreparation;
import mg.instat.rgph4.application.dto.Vues.EtatControle;
import mg.instat.rgph4.application.dto.Vues.Feu;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.SourceAvancement;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Contrôle « prêt pour le terrain » d'une commune (sprint G1) : avant le départ des équipes, tout ce que la tablette attend
 * doit être en place. Six prérequis, chacun OK, en réserve (ATTENTION) ou manquant (MANQUE) ; le feu résume :
 * ROUGE dès qu'un prérequis manque, ORANGE s'il n'y a que des réserves, VERT sinon.
 */
@Service
@RequiredArgsConstructor
public class ServicePreparation {

    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final AffectationCommuneRepository affectations;
    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final PaquetCarteRepository paquets;
    private final SourceAvancement sources;
    private final PasserelleCsweb csweb;
    private final ServicePerimetre perimetre;

    @Transactional(readOnly = true)
    public Vues.PreparationCommune commune(String code) {
        Commune c = perimetre.communeVisible(code);
        return preparer(List.of(c)).get(0);
    }

    /** Toutes les communes du périmètre, les moins prêtes d'abord. */
    @Transactional(readOnly = true)
    public List<Vues.PreparationCommune> communes() {
        Optional<Set<String>> v = perimetre.communesVisibles();
        List<Commune> liste = v.isPresent() ? communes.findAllById(v.get()) : communes.findAll();
        liste = liste.stream().sorted(Comparator.comparing(Commune::getCode)).toList();
        return preparer(liste).stream().sorted(Comparator.comparing((Vues.PreparationCommune p) -> p.feu().ordinal()).reversed()
                .thenComparing(Vues.PreparationCommune::code)).toList();
    }

    private List<Vues.PreparationCommune> preparer(List<Commune> liste) {
        if (liste.isEmpty()) return List.of();
        List<String> codes = liste.stream().map(Commune::getCode).toList();
        Map<String, List<PreZd>> pz = preZds.findByCommuneCodeInOrderByCode(codes).stream().collect(Collectors.groupingBy(PreZd::getCommuneCode));
        Map<String, Set<Long>> equipesParCommune = new HashMap<>();
        affectations.findByCommuneCodeIn(codes).forEach(a -> equipesParCommune.computeIfAbsent(a.getCommuneCode(), k -> new TreeSet<>()).add(a.getEquipeId()));
        pz.forEach((k, l) -> l.stream().map(PreZd::getEquipeId).filter(Objects::nonNull).forEach(id -> equipesParCommune.computeIfAbsent(k, x -> new TreeSet<>()).add(id)));
        Set<Long> tousIds = equipesParCommune.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
        Map<Long, Equipe> eqs = equipes.findAllById(tousIds).stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        Map<Long, List<Utilisateur>> membres = utilisateurs.findByEquipeIdIsNotNullOrderByNom().stream().filter(Utilisateur::isActif)
                .filter(u -> tousIds.contains(u.getEquipeId())).collect(Collectors.groupingBy(Utilisateur::getEquipeId));
        Map<String, List<PaquetCarte>> publies = paquets.findByStatutAndCommuneCodeIn(StatutPaquet.PUBLIE, codes).stream().collect(Collectors.groupingBy(PaquetCarte::getCommuneCode));
        List<String> codesPreZd = pz.values().stream().flatMap(List::stream).map(PreZd::getCode).toList();
        Map<String, long[]> ilotsParPreZd = new HashMap<>();
        Set<String> avecLimite = new HashSet<>(preZds.codesAvecLimite());
        if (!codesPreZd.isEmpty()) ilots.findByPreZdCodeIn(codesPreZd).forEach(i -> {
            long[] n = ilotsParPreZd.computeIfAbsent(i.getPreZdCode(), k -> new long[2]); n[0]++; if (Boolean.TRUE.equals(i.getAvecGeometrie())) n[1]++;
        });
        boolean cswebActif = csweb.actif();
        SituationSource sitSynchro = sources.situationSynchros();
        Map<String, Instant> synchros = sitSynchro.etat() == SituationSource.Etat.NON_CONFIGUREE ? Map.of() : sources.dernieresSynchros();
        sitSynchro = sources.situationSynchros();

        Map<String, String> regionDuDistrict = districts.findAll().stream().collect(Collectors.toMap(District::getCode, District::getRegionCode, (a, b) -> a));
        List<Vues.PreparationCommune> res = new ArrayList<>();
        for (Commune c : liste) {
            List<PreZd> p = pz.getOrDefault(c.getCode(), List.of());
            Set<Long> ids = equipesParCommune.getOrDefault(c.getCode(), Set.of());
            List<Utilisateur> tablettes = ids.stream().flatMap(id -> membres.getOrDefault(id, List.of()).stream())
                    .filter(u -> u.getRole() == Role.CHEF_EQUIPE || u.getRole() == Role.AGENT).toList();
            List<PaquetCarte> pub = publies.getOrDefault(c.getCode(), List.of());
            List<ControlePreparation> ctl = new ArrayList<>();
            ctl.add(equipe(p, ids, eqs, membres));
            ctl.add(comptes(tablettes, cswebActif));
            ctl.add(fichiersPreZd("cartes", "Cartes des pré-ZD déposées dans CSWeb", TypePaquet.RASTER_PREZD, p, pub, cswebActif, EtatControle.MANQUE));
            ctl.add(limitesPreZd(p, avecLimite));
            ctl.add(limitesIlots(p, ilotsParPreZd));
            ctl.add(carteCommune(c, pub, cswebActif));
            ctl.add(synchro(tablettes, synchros, sitSynchro));
            int manques = (int) ctl.stream().filter(x -> x.etat() == EtatControle.MANQUE).count();
            int reserves = (int) ctl.stream().filter(x -> x.etat() == EtatControle.ATTENTION).count();
            Feu feu = manques > 0 ? Feu.ROUGE : reserves > 0 ? Feu.ORANGE : Feu.VERT;
            res.add(new Vues.PreparationCommune(c.getCode(), c.getNom(), c.getDistrictCode(), regionDuDistrict.get(c.getDistrictCode()), feu, manques, reserves, ctl));
        }
        return res;
    }

    private static ControlePreparation equipe(List<PreZd> p, Set<Long> ids, Map<Long, Equipe> eqs, Map<Long, List<Utilisateur>> membres) {
        if (p.isEmpty()) return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.MANQUE, "aucune pré-ZD chargée pour cette commune", List.of());
        List<String> libres = p.stream().filter(x -> x.getEquipeId() == null).map(PreZd::getCode).toList();
        if (ids.isEmpty()) return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.MANQUE, "commune non affectée", List.of());
        List<String> sansChef = ids.stream().map(eqs::get).filter(Objects::nonNull)
                .filter(e -> membres.getOrDefault(e.getId(), List.of()).stream().noneMatch(u -> u.getRole() == Role.CHEF_EQUIPE)).map(Equipe::getCode).toList();
        List<String> sansAgent = ids.stream().map(eqs::get).filter(Objects::nonNull)
                .filter(e -> membres.getOrDefault(e.getId(), List.of()).stream().noneMatch(u -> u.getRole() == Role.AGENT)).map(Equipe::getCode).toList();
        if (!libres.isEmpty()) return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.MANQUE, libres.size() + " pré-ZD sur " + p.size() + " sans équipe", libres);
        if (!sansChef.isEmpty()) return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.MANQUE, "équipe sans chef : " + String.join(", ", sansChef), sansChef);
        if (!sansAgent.isEmpty()) return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.MANQUE, "équipe sans agent : " + String.join(", ", sansAgent), sansAgent);
        return new ControlePreparation("equipe", "Équipe affectée à toutes les pré-ZD", EtatControle.OK, p.size() + " pré-ZD, " + ids.size() + " équipe" + (ids.size() > 1 ? "s" : ""), List.of());
    }

    private static ControlePreparation comptes(List<Utilisateur> tablettes, boolean cswebActif) {
        String lib = "Comptes des chefs et agents créés dans CSWeb";
        if (tablettes.isEmpty()) return new ControlePreparation("comptes", lib, EtatControle.MANQUE, "aucun chef ni agent dans les équipes affectées", List.of());
        if (!cswebActif) return new ControlePreparation("comptes", lib, EtatControle.ATTENTION, "CSWeb n'est pas branché : les " + tablettes.size() + " comptes ne peuvent pas être créés", List.of());
        List<String> ko = tablettes.stream().filter(u -> u.getCswebSynchroLe() == null || u.getCswebErreur() != null).map(Utilisateur::getLogin).toList();
        if (!ko.isEmpty()) return new ControlePreparation("comptes", lib, EtatControle.MANQUE, ko.size() + " compte" + (ko.size() > 1 ? "s" : "") + " sur " + tablettes.size() + " non créé(s) ou en erreur dans CSWeb", ko);
        return new ControlePreparation("comptes", lib, EtatControle.OK, tablettes.size() + " comptes synchronisés", List.of());
    }

    /** Un fichier par pré-ZD, publié ET déposé (sans CSWeb branché, « publié » suffit mais le contrôle reste en réserve). */
    private static ControlePreparation fichiersPreZd(String cle, String lib, TypePaquet type, List<PreZd> p, List<PaquetCarte> pub, boolean cswebActif, EtatControle siManque) {
        if (p.isEmpty()) return new ControlePreparation(cle, lib, EtatControle.MANQUE, "aucune pré-ZD", List.of());
        Map<String, PaquetCarte> parPreZd = pub.stream().filter(x -> x.getType() == type && x.getPreZdCode() != null)
                .collect(Collectors.toMap(PaquetCarte::getPreZdCode, x -> x, (a, b) -> a));
        List<String> absents = p.stream().filter(x -> !parPreZd.containsKey(x.getCode())).map(PreZd::getCode).toList();
        List<String> nonDeposes = p.stream().filter(x -> parPreZd.containsKey(x.getCode()) && parPreZd.get(x.getCode()).getDepotCsweb() != EtatDepot.DEPOSE).map(PreZd::getCode).toList();
        if (!absents.isEmpty()) return new ControlePreparation(cle, lib, siManque, absents.size() + " pré-ZD sur " + p.size() + " sans fichier publié", absents);
        if (!nonDeposes.isEmpty()) return new ControlePreparation(cle, lib, cswebActif ? siManque : EtatControle.ATTENTION,
                nonDeposes.size() + " fichier" + (nonDeposes.size() > 1 ? "s" : "") + " publié(s) mais pas encore déposé(s) dans CSWeb" + (cswebActif ? "" : " (CSWeb non branché)"), nonDeposes);
        return new ControlePreparation(cle, lib, EtatControle.OK, p.size() + " fichiers déposés", List.of());
    }

    /** Limite de chaque pré-ZD en base : elle part vers la tablette dans le cas REF_PREZD (RP_LIM), refonte du 14/12/2026. */
    private static ControlePreparation limitesPreZd(List<PreZd> p, Set<String> avecLimite) {
        String lib = "Limites des pré-ZD (envoyées dans REF_PREZD)";
        if (p.isEmpty()) return new ControlePreparation("limites", lib, EtatControle.MANQUE, "aucune pré-ZD", List.of());
        List<String> sans = p.stream().map(PreZd::getCode).filter(c -> !avecLimite.contains(c)).toList();
        if (!sans.isEmpty()) return new ControlePreparation("limites", lib, EtatControle.MANQUE, sans.size() + " pré-ZD sur " + p.size() + " sans limite : importez le dossier SIG", sans);
        return new ControlePreparation("limites", lib, EtatControle.OK, p.size() + " limites en base", List.of());
    }

    /** Limites des îlots en base : elles partent vers la tablette dans les cas ILOT (IL_GEO), refonte du 14/12/2026. */
    private static ControlePreparation limitesIlots(List<PreZd> p, Map<String, long[]> ilotsParPreZd) {
        String lib = "Limites des îlots (envoyées dans les cas ILOT)";
        if (p.isEmpty()) return new ControlePreparation("ilots", lib, EtatControle.ATTENTION, "aucune pré-ZD", List.of());
        List<String> incompletes = p.stream().filter(x -> { long[] n = ilotsParPreZd.getOrDefault(x.getCode(), new long[2]); return n[0] == 0 || n[1] < n[0]; })
                .map(PreZd::getCode).toList();
        if (!incompletes.isEmpty()) return new ControlePreparation("ilots", lib, EtatControle.ATTENTION,
                incompletes.size() + " pré-ZD sur " + p.size() + " sans îlots ou avec des îlots sans limite", incompletes);
        return new ControlePreparation("ilots", lib, EtatControle.OK, "tous les îlots ont leur limite", List.of());
    }

    private static ControlePreparation carteCommune(Commune c, List<PaquetCarte> pub, boolean cswebActif) {
        String lib = "Carte de la commune (map_" + c.getCode() + ".mbtiles) déposée";
        Optional<PaquetCarte> carte = pub.stream().filter(x -> x.getType() == TypePaquet.CARTE_COMMUNE).findFirst();
        if (carte.isEmpty()) return new ControlePreparation("carteCommune", lib, EtatControle.ATTENTION, "carte de commune absente : l'affectation n'est pas bloquée, mais la tablette n'aura pas la vue d'ensemble", List.of());
        if (carte.get().getDepotCsweb() != EtatDepot.DEPOSE) return new ControlePreparation("carteCommune", lib, EtatControle.ATTENTION, "publiée mais pas encore déposée dans CSWeb" + (cswebActif ? "" : " (CSWeb non branché)"), List.of());
        return new ControlePreparation("carteCommune", lib, EtatControle.OK, "version " + carte.get().getVersion(), List.of());
    }

    private static ControlePreparation synchro(List<Utilisateur> tablettes, Map<String, Instant> synchros, SituationSource sit) {
        String lib = "Chaque tablette a synchronisé au moins une fois";
        if (sit.etat() == SituationSource.Etat.NON_CONFIGUREE) return new ControlePreparation("synchro", lib, EtatControle.ATTENTION, "historique de synchronisation CSWeb non branché : impossible à vérifier", List.of());
        if (sit.etat() != SituationSource.Etat.DISPONIBLE) return new ControlePreparation("synchro", lib, EtatControle.ATTENTION, "historique de synchronisation CSWeb indisponible (" + sit.etat() + ")", List.of());
        if (tablettes.isEmpty()) return new ControlePreparation("synchro", lib, EtatControle.MANQUE, "aucune tablette", List.of());
        List<String> jamais = tablettes.stream().map(u -> u.getLogin().toLowerCase()).filter(l -> !synchros.containsKey(l)).toList();
        if (!jamais.isEmpty()) return new ControlePreparation("synchro", lib, EtatControle.MANQUE, jamais.size() + " tablette" + (jamais.size() > 1 ? "s" : "") + " sur " + tablettes.size() + " jamais synchronisée(s)", jamais);
        return new ControlePreparation("synchro", lib, EtatControle.OK, tablettes.size() + " tablettes ont synchronisé", List.of());
    }
}
