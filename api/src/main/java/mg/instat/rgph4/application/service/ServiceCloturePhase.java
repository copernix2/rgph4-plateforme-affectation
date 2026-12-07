package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Sprint G4 : clôture de la phase de formation (phase 0). Les équipes de formation et leurs comptes de tablette (plateforme
 * et CSWeb) sont supprimés, les personnes retournent au vivier ; les communes, pré-ZD et îlots qu'elles tenaient sont
 * libérés et les découpages d'exercice effacés, pour que les compteurs du terrain repartent de zéro. Ce qui est effacé est
 * d'abord archivé en JSON dans le stockage (archives/phase0_<horodatage>.json) et l'opération est journalisée.
 */
@Service
public class ServiceCloturePhase {

    private static final Logger log = LoggerFactory.getLogger(ServiceCloturePhase.class);
    static final int PHASE_FORMATION = Phase.FORMATION.chiffre;

    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final AffectationCommuneRepository affectations;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final DecoupageRepository decoupages;
    private final ServiceEquipe serviceEquipe;
    private final StockageFichiers stockage;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final ObjectMapper json;
    private final Clock horloge;

    public ServiceCloturePhase(EquipeRepository equipes, UtilisateurRepository utilisateurs, AffectationCommuneRepository affectations, PreZdRepository preZds,
                               IlotRepository ilots, DecoupageRepository decoupages, ServiceEquipe serviceEquipe, StockageFichiers stockage,
                               UtilisateurCourant courant, ServiceJournal journal, ObjectMapper json, Clock horloge) {
        this.equipes = equipes; this.utilisateurs = utilisateurs; this.affectations = affectations; this.preZds = preZds; this.ilots = ilots;
        this.decoupages = decoupages; this.serviceEquipe = serviceEquipe; this.stockage = stockage; this.courant = courant; this.journal = journal;
        this.json = json; this.horloge = horloge;
    }

    /** Ce que la clôture toucherait aujourd'hui (pour l'écran de confirmation). */
    @Transactional(readOnly = true)
    public Vues.ApercuPhaseFormation apercu() {
        List<Equipe> es = equipes.findByPhaseOrderByCode(PHASE_FORMATION);
        int comptes = 0, communes = 0, preZd = 0, ilotsAff = 0, decoup = 0;
        for (Equipe e : es) {
            comptes += utilisateurs.findByEquipeIdOrderByNom(e.getId()).size();
            communes += affectations.findByEquipeId(e.getId()).size();
            List<PreZd> ps = preZds.findByEquipeIdOrderByCode(e.getId());
            preZd += ps.size();
            for (PreZd p : ps) ilotsAff += (int) ilots.findByPreZdCodeOrderByNumero(p.getCode()).stream().filter(i -> i.getAgentId() != null).count();
            decoup += decoupages.findByEquipeIdOrderByCommuneCodeAscVersionDesc(e.getId()).size();
        }
        return new Vues.ApercuPhaseFormation(es.size(), comptes, communes, preZd, ilotsAff, decoup, es.stream().map(Equipe::getCode).toList());
    }

    /** Clôt la phase 0 : archive, libère, supprime, journalise. Refusé s'il n'y a aucune équipe de formation. */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.BilanPhaseFormation clore() {
        Vues.ApercuPhaseFormation a = apercu();
        if (a.equipes() == 0) throw ErreurMetier.conflit("Aucune équipe de formation (phase 0) : rien à clore");
        Instant maintenant = horloge.instant();
        String par = courant.utilisateur().login();
        ObjectNode archive = json.createObjectNode().put("phase", PHASE_FORMATION).put("closLe", maintenant.toString()).put("closPar", par);
        ArrayNode eqs = archive.putArray("equipes");
        for (Equipe e : equipes.findByPhaseOrderByCode(PHASE_FORMATION)) {
            ObjectNode ne = eqs.addObject().put("id", e.getId()).put("code", e.getCode()).put("nom", e.getNom()).put("regionCode", e.getRegionCode()).put("districtCode", e.getDistrictCode());
            List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(e.getId());
            ArrayNode nm = ne.putArray("membres");
            membres.forEach(u -> nm.addObject().put("login", u.getLogin()).put("role", u.getRole().name()).put("nom", u.getNom()).put("prenom", u.getPrenom()));
            List<AffectationCommune> ac = affectations.findByEquipeId(e.getId());
            ArrayNode nc = ne.putArray("communes");
            ac.forEach(x -> nc.add(x.getCommuneCode()));
            ArrayNode np = ne.putArray("preZd");
            List<PreZd> ps = preZds.findByEquipeIdOrderByCode(e.getId());
            for (PreZd p : ps) {
                ObjectNode pn = np.addObject().put("code", p.getCode()).put("statut", p.getStatut().name());
                ArrayNode ni = pn.putArray("ilots");
                for (Ilot i : ilots.findByPreZdCodeOrderByNumero(p.getCode())) {
                    if (i.getAgentId() != null || i.getStatut() != StatutIlot.A_FAIRE) ni.addObject().put("numero", i.getNumero()).put("agentId", i.getAgentId()).put("statut", i.getStatut().name());
                    i.setAgentId(null); i.setAffecteLe(null); i.setAffectePar(null); i.setStatut(StatutIlot.A_FAIRE);
                }
                p.setEquipeId(null); p.setStatut(StatutPreZd.A_AFFECTER); p.setAffectePar(null); p.setAffecteLe(null);
                p.setCloturee(false); p.setClotureLe(null); p.setCloturePar(null); p.setClotureIlots(null); p.setClotureUd(null); p.setClotureMenages(null);
            }
            // découpages par commune de l'équipe (décision du 07/12/2026)
            ArrayNode nd = ne.putArray("decoupages");
            List<Decoupage> ds = decoupages.findByEquipeIdOrderByCommuneCodeAscVersionDesc(e.getId());
            for (Decoupage d : ds) {
                ObjectNode dn = nd.addObject().put("commune", d.getCommuneCode()).put("version", d.getVersion()).put("statut", d.getStatut().name())
                        .put("source", d.getSource()).put("soumisPar", d.getSoumisPar()).put("soumisLe", d.getSoumisLe().toString());
                ArrayNode nz = dn.putArray("zds");
                d.getZds().forEach(z -> nz.addObject().put("numero", z.getNumero()).put("menages", z.getMenages()).put("ilots", String.join(",", z.getIlots() == null ? new String[0] : z.getIlots())));
            }
            decoupages.deleteAll(ds);
            affectations.deleteAll(ac);
            membres.forEach(serviceEquipe::supprimerCompte);
            utilisateurs.flush();
            equipes.delete(e);
        }
        String chemin = archiver(archive, maintenant);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("equipes", a.codesEquipes()); details.put("comptes", a.comptes()); details.put("communes", a.communesAffectees());
        details.put("preZd", a.preZdAffectees()); details.put("ilots", a.ilotsAffectes()); details.put("decoupages", a.decoupages()); details.put("archive", chemin);
        journal.tracer("PHASE_FORMATION_CLOSE", "PHASE", PHASE_FORMATION, details);
        log.info("Phase de formation close par {} : {} équipe(s), {} compte(s), archive {}", par, a.equipes(), a.comptes(), chemin);
        return new Vues.BilanPhaseFormation(a, chemin, maintenant, par);
    }

    private String archiver(ObjectNode archive, Instant maintenant) {
        String nom = "phase0_" + DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneOffset.UTC).format(maintenant) + ".json";
        try {
            Path dossier = stockage.racine().resolve("archives");
            Files.createDirectories(dossier);
            Path f = dossier.resolve(nom);
            Files.writeString(f, json.writerWithDefaultPrettyPrinter().writeValueAsString(archive));
            return "archives/" + nom;
        } catch (IOException e) {
            throw new ErreurMetier(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "Archive impossible à écrire : " + e.getMessage());
        }
    }
}
