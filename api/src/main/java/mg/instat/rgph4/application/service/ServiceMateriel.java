package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Sprint G2 : registre du matériel (tablettes, power banks, GPS, cartes SIM…), remise et retour par agent ou équipe,
 * pannes, pertes et retraits, journal des mouvements. L'identifiant « device » d'une tablette permet de la retrouver à
 * partir de l'historique de synchronisation CSWeb (menu Appareils). Périmètre : zone de l'équipement (région / district).
 */
@Service
public class ServiceMateriel {

    private final EquipementRepository equipements;
    private final MouvementEquipementRepository mouvements;
    private final AgentTerrainRepository agents;
    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final ServicePerimetre perimetre;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final Clock horloge;

    public ServiceMateriel(EquipementRepository equipements, MouvementEquipementRepository mouvements, AgentTerrainRepository agents, EquipeRepository equipes,
                           UtilisateurRepository utilisateurs, ServicePerimetre perimetre, UtilisateurCourant courant, ServiceJournal journal, Clock horloge) {
        this.equipements = equipements; this.mouvements = mouvements; this.agents = agents; this.equipes = equipes; this.utilisateurs = utilisateurs;
        this.perimetre = perimetre; this.courant = courant; this.journal = journal; this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public Vues.SyntheseMateriel synthese(Equipement.Type type, Equipement.Etat etat, Long equipeId, String appareil) {
        List<Equipement> l = equipements.findAllByOrderByTypeAscNumeroSerieAsc().stream().filter(this::visible)
                .filter(e -> type == null || e.getType() == type).filter(e -> etat == null || e.getEtat() == etat)
                .filter(e -> equipeId == null || equipeId.equals(e.getEquipeId()))
                .filter(e -> appareil == null || appareil.isBlank() || (e.getIdentifiantAppareil() != null && e.getIdentifiantAppareil().equalsIgnoreCase(appareil.trim())))
                .toList();
        Map<String, Long> parType = new TreeMap<>(), parEtat = new TreeMap<>();
        l.forEach(e -> { parType.merge(e.getType().name(), 1L, Long::sum); parEtat.merge(e.getEtat().name(), 1L, Long::sum); });
        return new Vues.SyntheseMateriel(l.size(), parType, parEtat, (int) l.stream().filter(e -> e.getType() == Equipement.Type.TABLETTE && e.getIdentifiantAppareil() == null && e.getEtat() != Equipement.Etat.RETIRE).count(), vues(l));
    }

    @Transactional(readOnly = true)
    public Vues.EquipementVue lire(Long id) { return vues(List.of(equipementVisible(id))).get(0); }

    @Transactional(readOnly = true)
    public List<Vues.MouvementVue> historique(Long id) {
        equipementVisible(id);
        Map<Long, AgentTerrain> as = agents.findAll().stream().collect(Collectors.toMap(AgentTerrain::getId, a -> a));
        Map<Long, Equipe> es = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        return mouvements.findByEquipementIdOrderByFaitLeDescIdDesc(id).stream().map(m -> {
            AgentTerrain a = m.getAgentTerrainId() == null ? null : as.get(m.getAgentTerrainId());
            Equipe e = m.getEquipeId() == null ? null : es.get(m.getEquipeId());
            return new Vues.MouvementVue(m.getId(), m.getType(), m.getAgentTerrainId(), a == null ? null : a.nomComplet(), m.getEquipeId(), e == null ? null : e.getCode(), m.getFaitLe(), m.getFaitPar(), m.getCommentaire());
        }).toList();
    }

    @Transactional
    public Vues.EquipementVue creer(Requetes.Equipement r) {
        String serie = r.numeroSerie().trim();
        if (equipements.findByNumeroSerieIgnoreCase(serie).isPresent()) throw ErreurMetier.conflit("Le numéro de série " + serie + " est déjà au registre");
        String[] zone = zone(r.regionCode(), r.districtCode());
        Equipement e = equipements.save(Equipement.builder().type(r.type()).numeroSerie(serie).modele(vide(r.modele())).identifiantAppareil(vide(r.identifiantAppareil()))
                .regionCode(zone[0]).districtCode(zone[1]).commentaire(vide(r.commentaire())).creeLe(horloge.instant()).creePar(courant.utilisateur().login()).build());
        mouvements.save(MouvementEquipement.builder().equipementId(e.getId()).type(MouvementEquipement.Type.ENTREE).faitLe(horloge.instant()).faitPar(e.getCreePar()).commentaire("Entrée au registre").build());
        journal.tracer("EQUIPEMENT_CREE", "EQUIPEMENT", e.getId(), Map.of("type", e.getType().name(), "numeroSerie", serie));
        return lire(e.getId());
    }

    @Transactional
    public Vues.EquipementVue modifier(Long id, Requetes.Equipement r) {
        Equipement e = equipementGere(id);
        String serie = r.numeroSerie().trim();
        equipements.findByNumeroSerieIgnoreCase(serie).filter(x -> !x.getId().equals(id)).ifPresent(x -> { throw ErreurMetier.conflit("Le numéro de série " + serie + " est déjà au registre"); });
        e.setType(r.type()); e.setNumeroSerie(serie); e.setModele(vide(r.modele())); e.setIdentifiantAppareil(vide(r.identifiantAppareil())); e.setCommentaire(vide(r.commentaire()));
        if (e.getEtat() == Equipement.Etat.EN_STOCK && (r.regionCode() != null || r.districtCode() != null)) { String[] z = zone(r.regionCode(), r.districtCode()); e.setRegionCode(z[0]); e.setDistrictCode(z[1]); }
        journal.tracer("EQUIPEMENT_MODIFIE", "EQUIPEMENT", id, Map.of("numeroSerie", serie));
        return lire(id);
    }

    /** Applique un mouvement : remise (à un agent du vivier ou à une équipe), retour, panne, réparation, perte, retrait. */
    @Transactional
    public Vues.EquipementVue mouvement(Long id, Requetes.MouvementEquipement r) {
        Equipement e = equipementGere(id);
        if (e.getEtat() == Equipement.Etat.RETIRE) throw ErreurMetier.conflit("Cet équipement est retiré du registre");
        String par = courant.utilisateur().login();
        Long agentId = null, equipeId = null;
        switch (r.type()) {
            case ENTREE -> throw ErreurMetier.invalide("L'entrée au registre se fait à la création");
            case REMISE -> {
                if (e.getEtat() == Equipement.Etat.REMIS) throw ErreurMetier.conflit("Déjà remis : enregistrez d'abord le retour");
                if (e.getEtat() == Equipement.Etat.PERDU) throw ErreurMetier.conflit("Équipement déclaré perdu : enregistrez d'abord son retour");
                if (r.agentTerrainId() == null && r.equipeId() == null) throw ErreurMetier.invalide("Indiquez à qui l'équipement est remis (agent ou équipe)");
                AgentTerrain a = r.agentTerrainId() == null ? null : agents.findById(r.agentTerrainId()).orElseThrow(() -> ErreurMetier.introuvable("Agent introuvable"));
                Equipe eq = r.equipeId() != null ? equipes.findById(r.equipeId()).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"))
                        : a != null && a.getUtilisateurId() != null ? utilisateurs.findById(a.getUtilisateurId()).map(Utilisateur::getEquipeId).flatMap(equipes::findById).orElse(null) : null;
                if (a != null && !perimetre.zoneGeree(a.getRegionCode(), a.getDistrictCode())) throw ErreurMetier.interdit(a.nomComplet() + " n'est pas dans votre territoire");
                if (eq != null && !perimetre.zoneGeree(eq.getRegionCode(), eq.getDistrictCode())) throw ErreurMetier.interdit("L'équipe " + eq.getCode() + " n'est pas dans votre territoire");
                agentId = a == null ? null : a.getId(); equipeId = eq == null ? null : eq.getId();
                e.setAgentTerrainId(agentId); e.setEquipeId(equipeId); e.setRemisLe(horloge.instant()); e.setEtat(Equipement.Etat.REMIS);
                if (eq != null) { e.setRegionCode(eq.getRegionCode()); e.setDistrictCode(eq.getDistrictCode()); }
                else if (a != null && (a.getRegionCode() != null || a.getDistrictCode() != null)) { e.setRegionCode(a.getRegionCode()); e.setDistrictCode(a.getDistrictCode()); }
            }
            case RETOUR -> { agentId = e.getAgentTerrainId(); equipeId = e.getEquipeId(); e.setAgentTerrainId(null); e.setEquipeId(null); e.setRemisLe(null); e.setEtat(Equipement.Etat.EN_STOCK); }
            case PANNE -> { agentId = e.getAgentTerrainId(); equipeId = e.getEquipeId(); e.setEtat(Equipement.Etat.EN_PANNE); }
            case REPARATION -> {
                if (e.getEtat() != Equipement.Etat.EN_PANNE) throw ErreurMetier.conflit("Seul un équipement en panne peut être réparé");
                agentId = e.getAgentTerrainId(); equipeId = e.getEquipeId();
                e.setEtat(e.getAgentTerrainId() != null || e.getEquipeId() != null ? Equipement.Etat.REMIS : Equipement.Etat.EN_STOCK);
            }
            case PERTE -> { agentId = e.getAgentTerrainId(); equipeId = e.getEquipeId(); e.setEtat(Equipement.Etat.PERDU); }
            case RETRAIT -> { agentId = e.getAgentTerrainId(); equipeId = e.getEquipeId(); e.setAgentTerrainId(null); e.setEquipeId(null); e.setEtat(Equipement.Etat.RETIRE); }
        }
        mouvements.save(MouvementEquipement.builder().equipementId(id).type(r.type()).agentTerrainId(agentId).equipeId(equipeId).faitLe(horloge.instant()).faitPar(par).commentaire(vide(r.commentaire())).build());
        Map<String, Object> d = new LinkedHashMap<>(); d.put("numeroSerie", e.getNumeroSerie()); d.put("mouvement", r.type().name()); d.put("etat", e.getEtat().name());
        if (agentId != null) d.put("agentTerrainId", agentId); if (equipeId != null) d.put("equipeId", equipeId);
        journal.tracer("EQUIPEMENT_MOUVEMENT", "EQUIPEMENT", id, d);
        return lire(id);
    }

    /** Import CSV type;numero_serie;modele;identifiant_appareil;zone (zone = code région ou district) — modèle : modeles/materiel. */
    @Transactional
    public Vues.ResultatImportMateriel importer(InputStream csv) throws IOException {
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 2);
        List<Vues.EquipementImporte> res = new ArrayList<>();
        int crees = 0, existants = 0, erreurs = 0, n = 1;
        for (String[] l : lignes) {
            n++;
            String serie = l[1].trim();
            try {
                Equipement.Type type;
                try { type = Equipement.Type.valueOf(l[0].trim().toUpperCase(Locale.ROOT).replace(' ', '_')); }
                catch (IllegalArgumentException ex) { throw ErreurMetier.invalide("type « " + l[0] + " » inconnu (TABLETTE, POWER_BANK, GPS, CARTE_SIM, CHARGEUR, AUTRE)"); }
                if (serie.isEmpty()) throw ErreurMetier.invalide("numéro de série manquant");
                String zoneTexte = col(l, 4);
                String[] zone = zoneTexte == null ? zone(null, null) : zoneTexte.length() <= 2 ? zone(zoneTexte, null) : zone(null, zoneTexte);
                Optional<Equipement> deja = equipements.findByNumeroSerieIgnoreCase(serie);
                if (deja.isPresent()) {
                    Equipement e = deja.get();
                    if (!visible(e)) throw ErreurMetier.invalide("déjà au registre d'un autre territoire");
                    if (col(l, 2) != null) e.setModele(col(l, 2));
                    if (col(l, 3) != null) e.setIdentifiantAppareil(col(l, 3));
                    existants++;
                    res.add(new Vues.EquipementImporte(n, "EXISTANT", serie, "déjà au registre, modèle et identifiant mis à jour"));
                    continue;
                }
                Equipement e = equipements.save(Equipement.builder().type(type).numeroSerie(serie).modele(col(l, 2)).identifiantAppareil(col(l, 3))
                        .regionCode(zone[0]).districtCode(zone[1]).creeLe(horloge.instant()).creePar(courant.utilisateur().login()).build());
                mouvements.save(MouvementEquipement.builder().equipementId(e.getId()).type(MouvementEquipement.Type.ENTREE).faitLe(horloge.instant()).faitPar(e.getCreePar()).commentaire("Import CSV").build());
                crees++;
                res.add(new Vues.EquipementImporte(n, "CREE", serie, null));
            } catch (ErreurMetier ex) {
                erreurs++;
                res.add(new Vues.EquipementImporte(n, "ERREUR", serie, ex.getMessage()));
            }
        }
        journal.tracer("MATERIEL_IMPORTE", "EQUIPEMENT", null, Map.of("crees", crees, "existants", existants, "erreurs", erreurs));
        return new Vues.ResultatImportMateriel(crees, existants, erreurs, res);
    }

    // ---------- règles internes ----------

    private boolean visible(Equipement e) {
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return true;
        return switch (u.role()) {
            case SUPERVISEUR_REGIONAL -> u.regionCode() != null && u.regionCode().equals(e.getRegionCode());
            case SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR -> u.districtCode() != null && u.districtCode().equals(e.getDistrictCode());
            default -> false;
        };
    }

    private Equipement equipementVisible(Long id) {
        Equipement e = equipements.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Équipement introuvable"));
        if (!visible(e)) throw ErreurMetier.interdit("Cet équipement n'est pas dans votre territoire");
        return e;
    }

    private Equipement equipementGere(Long id) {
        Equipement e = equipementVisible(id);
        if (!perimetre.zoneGeree(e.getRegionCode(), e.getDistrictCode())) throw ErreurMetier.interdit("Cet équipement n'est pas dans votre territoire");
        return e;
    }

    /** Zone de l'équipement : celle demandée si elle est gérée par l'utilisateur, sinon sa zone par défaut. */
    private String[] zone(String regionCode, String districtCode) {
        String r = vide(regionCode), d = vide(districtCode);
        if (r == null && d == null) return perimetre.zoneParDefaut();
        if (!perimetre.zoneGeree(r, d)) throw ErreurMetier.interdit("Cette zone n'est pas dans votre territoire");
        return new String[]{r, d};
    }

    private List<Vues.EquipementVue> vues(List<Equipement> l) {
        Map<Long, AgentTerrain> as = agents.findAll().stream().collect(Collectors.toMap(AgentTerrain::getId, Function.identity()));
        Map<Long, Equipe> es = equipes.findAll().stream().collect(Collectors.toMap(Equipe::getId, Function.identity()));
        Map<Long, Utilisateur> us = utilisateurs.findAll().stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        return l.stream().map(e -> {
            AgentTerrain a = e.getAgentTerrainId() == null ? null : as.get(e.getAgentTerrainId());
            Utilisateur u = a == null || a.getUtilisateurId() == null ? null : us.get(a.getUtilisateurId());
            Equipe eq = e.getEquipeId() == null ? null : es.get(e.getEquipeId());
            return new Vues.EquipementVue(e.getId(), e.getType(), e.getNumeroSerie(), e.getModele(), e.getIdentifiantAppareil(), e.getEtat(), e.getAgentTerrainId(),
                    a == null ? null : a.nomComplet(), u == null ? null : u.getLogin(), e.getEquipeId(), eq == null ? null : eq.getCode(), e.getRegionCode(), e.getDistrictCode(),
                    e.getRemisLe(), e.getCommentaire(), e.getCreeLe(), e.getCreePar());
        }).toList();
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String col(String[] l, int i) { return l.length > i && l[i] != null && !l[i].trim().isEmpty() ? l[i].trim() : null; }
}
