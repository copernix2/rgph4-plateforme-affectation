package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.ControleDecoupage;
import mg.instat.rgph4.domain.service.NommageCsweb;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Découpage d'une commune en ZD (décision d'Oumar du 07/12/2026) : le chef compose les ZD de la commune sur la tablette (ZD_DICT,
 * clé équipe + commune + n° de ZD, îlots en code complet) ou sur le web ; le central valide ou rejette la proposition de la commune
 * entière. Le statut est porté sur chaque pré-ZD de la commune tenue par l'équipe (et redescend dans REF_PREZD : RP_DECOUP).
 */
@Service
@RequiredArgsConstructor
public class ServiceDecoupage {

    private final UtilisateurCourant courant;
    private final DecoupageRepository decoupages;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final EquipeRepository equipes;
    private final CommuneRepository communes;
    private final ServicePerimetre perimetre;
    private final ServiceJournal journal;
    private final ServiceDepotCsweb depot;
    private final ServiceZd zd;

    @Transactional(readOnly = true)
    public List<Vues.DecoupageVue> lister(StatutDecoupage statut, String commune) {
        UtilisateurSession u = courant.utilisateur();
        List<Decoupage> liste = commune != null && !commune.isBlank() ? decoupages.findByCommuneCodeOrderByVersionDesc(commune)
                : statut != null ? decoupages.findByStatutOrderBySoumisLe(statut) : decoupages.findAllByOrderBySoumisLeDesc();
        Set<Long> visibles = u.voitToutLePays() ? null : perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        return liste.stream()
                .filter(d -> statut == null || d.getStatut() == statut)
                .filter(d -> visibles == null || (d.getEquipeId() != null && visibles.contains(d.getEquipeId())))
                .map(this::vue).toList();
    }

    /** Proposition saisie sur le web par le chef, pour une commune de son équipe : refusée si elle est incomplète ou incohérente. */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue soumettre(Requetes.SoumettreDecoupage r) {
        UtilisateurSession u = courant.utilisateur();
        if (u.role() != Role.CHEF_EQUIPE || u.equipeId() == null) throw ErreurMetier.interdit("Seul un chef d'équipe soumet un découpage");
        List<PreZd> ps = preZdsDeLEquipe(u.equipeId(), r.communeCode());
        if (ps.isEmpty()) throw ErreurMetier.interdit("La commune " + r.communeCode() + " n'a aucune pré-ZD tenue par votre équipe");
        if (ps.stream().anyMatch(p -> p.getStatut() == StatutPreZd.DECOUPAGE_SOUMIS)) throw ErreurMetier.conflit("Un découpage de cette commune attend déjà la validation");
        List<String> anomalies = ControleDecoupage.anomalies(ilotsAttendus(ps), r.zds().stream().map(z -> new ControleDecoupage.ZdProposee(z.numero(), z.ilots())).toList());
        if (!anomalies.isEmpty()) throw ErreurMetier.invalide(String.join(" ; ", anomalies));
        Decoupage d = enregistrer(u.equipeId(), r.communeCode(), decoupages.derniereVersion(u.equipeId(), r.communeCode()) + 1, u.login(),
                Decoupage.SOURCE_WEB, r.commentaire(), null, r.zds(), ps);
        return vue(d);
    }

    /**
     * Proposition lue dans CSWeb (ZD_DICT, ZD au statut 2 « soumise ») : enregistrée telle quelle si cette version n'est pas déjà connue,
     * les contrôles devenant des anomalies affichées au valideur. Une proposition plus ancienne encore en attente est écartée.
     * Retourne vide si rien de nouveau.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Optional<Decoupage> recevoirDeTablette(Long equipeId, String commune, int version, String par, List<Requetes.ZdSoumise> zds) {
        List<Decoupage> existants = decoupages.findByEquipeIdAndCommuneCodeOrderByVersionDesc(equipeId, commune);
        if (existants.stream().anyMatch(d -> d.getVersion() >= version)) return Optional.empty();
        List<PreZd> ps = preZdsDeLEquipe(equipeId, commune);
        if (ps.isEmpty()) return Optional.empty(); // commune plus tenue par l'équipe
        for (Decoupage ancien : existants) {
            if (ancien.getStatut() != StatutDecoupage.SOUMIS) continue;
            ancien.setStatut(StatutDecoupage.REJETE);
            ancien.setMotifRejet("Remplacée par la version " + version + " envoyée par la tablette");
            ancien.setDecidePar("plateforme");
            ancien.setDecideLe(Instant.now());
        }
        zds = versCodesPlateforme(zds, ps);
        List<String> anomalies = ControleDecoupage.anomalies(ilotsAttendus(ps), zds.stream().map(z -> new ControleDecoupage.ZdProposee(z.numero(), z.ilots())).toList());
        String a = anomalies.isEmpty() ? null : tronquer(String.join(" ; ", anomalies), 2000);
        return Optional.of(enregistrer(equipeId, commune, version, par, Decoupage.SOURCE_TABLETTE, null, a, zds, ps));
    }

    private Decoupage enregistrer(Long equipeId, String commune, int version, String par, String source, String commentaire, String anomalies,
                                  List<Requetes.ZdSoumise> zds, List<PreZd> ps) {
        Decoupage d = Decoupage.builder().equipeId(equipeId).communeCode(commune).version(version).soumisPar(par == null || par.isBlank() ? "tablette" : par)
                .source(source).commentaire(commentaire).anomalies(anomalies).build();
        for (Requetes.ZdSoumise z : zds) {
            d.getZds().add(Zd.builder().decoupage(d).numero(z.numero()).ilots(z.ilots().toArray(String[]::new))
                    .menages(z.menages()).population(z.population()).build());
        }
        decoupages.save(d);
        ps.forEach(p -> p.setStatut(StatutPreZd.DECOUPAGE_SOUMIS));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("version", version); details.put("nbZd", zds.size()); details.put("source", source);
        if (anomalies != null) details.put("anomalies", anomalies);
        journal.tracer("DECOUPAGE_SOUMIS", "COMMUNE", commune, details);
        depot.demanderManifestes(Set.of(equipeId));
        return d;
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue valider(Long id) {
        Decoupage d = enAttente(id);
        d.setStatut(StatutDecoupage.VALIDE);
        d.setDecidePar(courant.utilisateur().login());
        d.setDecideLe(Instant.now());
        List<PreZd> ps = preZdsDeLEquipe(d.getEquipeId(), d.getCommuneCode());
        ps.forEach(p -> p.setStatut(StatutPreZd.VALIDEE));
        List<String> limites = zd.publierLimites(d, ps); // les limites des ZD validées redescendent vers les tablettes
        journal.tracer("DECOUPAGE_VALIDE", "COMMUNE", d.getCommuneCode(), Map.of("version", d.getVersion(), "limitesZd", limites));
        if (d.getEquipeId() != null) depot.demanderManifestes(Set.of(d.getEquipeId()));
        return vue(d);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.DecoupageVue rejeter(Long id, String motif) {
        Decoupage d = enAttente(id);
        d.setStatut(StatutDecoupage.REJETE);
        d.setMotifRejet(motif);
        d.setDecidePar(courant.utilisateur().login());
        d.setDecideLe(Instant.now());
        preZdsDeLEquipe(d.getEquipeId(), d.getCommuneCode()).forEach(p -> p.setStatut(StatutPreZd.EN_COURS));
        journal.tracer("DECOUPAGE_REJETE", "COMMUNE", d.getCommuneCode(), Map.of("version", d.getVersion(), "motif", motif));
        if (d.getEquipeId() != null) depot.demanderManifestes(Set.of(d.getEquipeId()));
        return vue(d);
    }

    /** Dernier découpage de la commune par l'équipe (pour RP_DECOUP de REF_PREZD). */
    @Transactional(readOnly = true)
    public Optional<Decoupage> dernier(Long equipeId, String commune) {
        return decoupages.findByEquipeIdAndCommuneCodeOrderByVersionDesc(equipeId, commune).stream().findFirst();
    }

    private Decoupage enAttente(Long id) {
        Decoupage d = decoupages.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Découpage introuvable"));
        if (d.getEquipeId() == null) throw ErreurMetier.conflit("Ce découpage n'est plus rattaché à une équipe");
        perimetre.equipeVisible(d.getEquipeId());
        if (d.getStatut() != StatutDecoupage.SOUMIS) throw ErreurMetier.conflit("Ce découpage a déjà été traité");
        return d;
    }

    private List<PreZd> preZdsDeLEquipe(Long equipeId, String commune) {
        if (equipeId == null) return List.of();
        return preZds.findByCommuneCodeOrderByCode(commune).stream().filter(p -> equipeId.equals(p.getEquipeId())).toList();
    }

    /**
     * La tablette cite un îlot par ZDI_ILOT = pré-ZD + numéro LILOT(3)+EXT(2) (« 00100 ») ; la plateforme garde le numéro
     * de la base (« 001 »). Traduit les codes connus ; un code inconnu reste tel quel (il sortira en anomalie).
     */
    private List<Requetes.ZdSoumise> versCodesPlateforme(List<Requetes.ZdSoumise> zds, List<PreZd> ps) {
        Map<String, String> parCodeTablette = new HashMap<>();
        for (Ilot i : ilots.findByPreZdCodeIn(ps.stream().map(PreZd::getCode).toList())) {
            String num = NommageCsweb.numeroIlotTablette(i.getNumero()), plateforme = NommageCsweb.codeIlot(i.getPreZdCode(), i.getNumero());
            String c = NommageCsweb.codeCsweb(i.getPreZdCode());
            parCodeTablette.put(c + num, plateforme);
            if (c.matches("[0-9]{1,7}")) parCodeTablette.put(String.format("%8s", c).replace(' ', '0') + num, plateforme);
        }
        return zds.stream().map(z -> new Requetes.ZdSoumise(z.numero(),
                z.ilots() == null ? null : z.ilots().stream().map(x -> parCodeTablette.getOrDefault(x, x)).toList(), z.menages(), z.population())).toList();
    }

    private Set<String> ilotsAttendus(List<PreZd> ps) {
        return ilots.findByPreZdCodeIn(ps.stream().map(PreZd::getCode).toList()).stream()
                .map(i -> NommageCsweb.codeIlot(i.getPreZdCode(), i.getNumero())).collect(Collectors.toCollection(TreeSet::new));
    }

    private Vues.DecoupageVue vue(Decoupage d) {
        String eq = d.getEquipeId() == null ? null : equipes.findById(d.getEquipeId()).map(Equipe::getCode).orElse(null);
        String nom = communes.findById(d.getCommuneCode()).map(Commune::getNom).orElse(null);
        List<String> pz = d.getPreZdCode() != null ? List.of(d.getPreZdCode()) : preZdsDeLEquipe(d.getEquipeId(), d.getCommuneCode()).stream().map(PreZd::getCode).toList();
        return new Vues.DecoupageVue(d.getId(), d.getCommuneCode(), nom, eq, pz, d.getVersion(), d.getStatut(), d.getSource(), d.getSoumisPar(), d.getSoumisLe(),
                d.getDecidePar(), d.getDecideLe(), d.getCommentaire(), d.getMotifRejet(), d.getAnomalies(),
                d.getZds().stream().map(z -> new Vues.ZdVue(z.getNumero(), List.of(z.getIlots()), z.getMenages(), z.getPopulation())).toList());
    }

    private static String tronquer(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
