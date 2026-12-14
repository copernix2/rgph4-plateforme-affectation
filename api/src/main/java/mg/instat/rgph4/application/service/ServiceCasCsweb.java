package mg.instat.rgph4.application.service;

import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.CasCsweb;
import mg.instat.rgph4.domain.repository.CasCswebRepository;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * Cas CSPro de la plateforme dans CSWeb. Pour une équipe : on calcule ce qu'elle doit trouver ({@link GenerateurCasEquipe}),
 * on le compare à ce qui a déjà été écrit (table cas_csweb) et on ne renvoie que ce qui change, avec une révision d'horloge
 * plus haute. Ce qui n'est plus voulu est retiré sans jamais laisser deux équipes actives sur la même pré-ZD : REF_PREZD passe
 * au statut 9, un membre parti passe « remplacé », les bâtis et lots d'îlots de l'ancienne équipe sont supprimés dans CSWeb
 * (précaution d'Oumar du 05/12/2026 contre les doublons sur la tablette). Les données collectées (ILOT, UD, ZD, cahiers) ne
 * sont jamais touchées.
 */
@Slf4j
@Service
public class ServiceCasCsweb {

    public record Bilan(int envoyes, int echecs, List<String> messages) {}

    private static final int LOT = 500;

    private final CasCswebRepository cas;
    private final GenerateurCasEquipe generateur;
    private final DictionnairesCarto2027 dicos;
    private final PasserelleCsweb csweb;
    private final TransactionTemplate tx;
    private final Clock horloge;
    private final org.springframework.context.ApplicationEventPublisher evenements;

    public ServiceCasCsweb(CasCswebRepository cas, GenerateurCasEquipe generateur, DictionnairesCarto2027 dicos, PasserelleCsweb csweb,
                           PlatformTransactionManager gestionnaire, Clock horloge, org.springframework.context.ApplicationEventPublisher evenements) {
        this.cas = cas; this.generateur = generateur; this.dicos = dicos; this.csweb = csweb; this.horloge = horloge; this.evenements = evenements;
        this.tx = new TransactionTemplate(gestionnaire);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Met la table cas_csweb au niveau de ce que l'équipe doit recevoir, puis envoie à CSWeb tout ce qui est en attente. */
    public Bilan publier(Long equipeId) {
        List<String> avertissements = new ArrayList<>();
        tx.executeWithoutResult(s -> preparer(equipeId, avertissements));
        Bilan b = envoyer();
        if (avertissements.isEmpty()) return b;
        List<String> messages = new ArrayList<>(b.messages());
        avertissements.forEach(a -> messages.add("cas CSWeb non écrit, " + a));
        return new Bilan(b.envoyes(), b.echecs() + avertissements.size(), messages);
    }

    /** Compare le voulu et l'écrit ; ne fait que marquer en base (appelé dans une transaction). */
    void preparer(Long equipeId, List<String> avertissements) {
        Instant maintenant = horloge.instant();
        Map<String, CasCsweb> existants = new LinkedHashMap<>();
        for (CasCsweb c : cas.findByEquipeIdOrderByDictionnaireAscCleAsc(equipeId)) existants.put(c.getDictionnaire() + "|" + c.getCle(), c);
        Set<String> vus = new HashSet<>();
        for (GenerateurCasEquipe.CasVoulu v : generateur.generer(equipeId, avertissements)) {
            String k = v.dictionnaire() + "|" + v.cle();
            if (!vus.add(k)) continue;
            CasCsweb c = existants.get(k);
            if (c == null) c = cas.findByDictionnaireAndCle(v.dictionnaire(), v.cle()).orElse(null); // ancienne équipe supprimée
            if (c == null) {
                cas.save(CasCsweb.builder().dictionnaire(v.dictionnaire()).cle(v.cle()).guid(CasCspro.identifiant(v.dictionnaire(), v.cle()))
                        .equipeId(equipeId).preZdCode(v.preZdCode()).libelle(tronquer(v.libelle(), 120)).texte(v.texte()).modifieLe(maintenant).build());
            } else if (!c.isActif() || c.isSupprime() || !c.getTexte().equals(v.texte()) || !Objects.equals(c.getEquipeId(), equipeId)) {
                c.setEquipeId(equipeId); c.setPreZdCode(v.preZdCode()); c.setLibelle(tronquer(v.libelle(), 120)); c.setTexte(v.texte());
                c.setActif(true); c.setSupprime(false); c.setVersion(c.getVersion() + 1); c.setErreur(null); c.setModifieLe(maintenant);
                cas.save(c);
            }
        }
        for (Map.Entry<String, CasCsweb> e : existants.entrySet()) {
            CasCsweb c = e.getValue();
            if (vus.contains(e.getKey()) || !c.isActif()) continue;
            retirer(c);
            if (!jamaisRetire(c.getDictionnaire())) c.setVersion(c.getVersion() + 1); // le cahier commune et les îlots ne sont pas renvoyés
            c.setErreur(null); c.setModifieLe(maintenant);
            cas.save(c);
        }
    }

    /** Retire tous les cas encore actifs d'une équipe (suppression de l'équipe) ; l'envoi suit à la prochaine passe de dépôt. */
    @org.springframework.transaction.annotation.Transactional
    public void retirerTout(Long equipeId) {
        Instant maintenant = horloge.instant();
        for (CasCsweb c : cas.findByEquipeIdOrderByDictionnaireAscCleAsc(equipeId)) {
            if (!c.isActif()) continue;
            retirer(c);
            if (!jamaisRetire(c.getDictionnaire())) c.setVersion(c.getVersion() + 1); // le cahier commune et les îlots ne sont pas renvoyés
            c.setErreur(null); c.setModifieLe(maintenant);
            cas.save(c);
        }
    }

    /** Retrait d'un cas selon son dictionnaire : statut 9 (REF_PREZD), membre remplacé (EQUIPE_TERRAIN), sinon suppression. */
    void retirer(CasCsweb c) {
        c.setActif(false);
        DispositionCspro d = dicos.disposition(c.getDictionnaire());
        switch (c.getDictionnaire()) {
            case DictionnairesCarto2027.REF_PREZD -> {
                if (d.aItem("RP_STATUT") && DispositionCspro.estJson(c.getTexte())) c.setTexte(d.remplacer(c.getTexte(), "RP_STATUT", GenerateurCasEquipe.STATUT_RETIREE));
                else c.setSupprime(true); // sans RP_STATUT, ou cas encore à l'ancien format texte (illisible pour la tablette) : supprimé
            }
            case DictionnairesCarto2027.EQUIPE_TERRAIN -> {
                if (DispositionCspro.estJson(c.getTexte())) c.setTexte(d.remplacer(c.getTexte(), "CX106", GenerateurCasEquipe.CX106_REMPLACE));
                else c.setSupprime(true);
            }
            case DictionnairesCarto2027.COMMUNE, DictionnairesCarto2027.ILOT -> { /* le cahier commune et les îlots (travail de la tablette) restent dans CSWeb ; retrait porté par REF_PREZD à 9 */ }
            default -> c.setSupprime(true);
        }
    }

    /** Dictionnaires dont la plateforme ne supprime jamais un cas : la tablette y a écrit son travail. */
    static boolean jamaisRetire(String dictionnaire) {
        return DictionnairesCarto2027.COMMUNE.equals(dictionnaire) || DictionnairesCarto2027.ILOT.equals(dictionnaire);
    }

    /** Envoie à CSWeb, dictionnaire par dictionnaire et par lots, tout ce dont la version dépasse la version envoyée. */
    public Bilan envoyer() {
        if (!csweb.actif()) return new Bilan(0, 0, List.of());
        List<CasCsweb> attente = tx.execute(s -> cas.aEnvoyer());
        if (attente == null || attente.isEmpty()) return new Bilan(0, 0, List.of());
        Map<String, List<CasCsweb>> parDico = new TreeMap<>();
        for (CasCsweb c : attente) parDico.computeIfAbsent(c.getDictionnaire(), k -> new ArrayList<>()).add(c);
        int envoyes = 0, echecs = 0;
        List<String> messages = new ArrayList<>();
        for (Map.Entry<String, List<CasCsweb>> e : parDico.entrySet()) {
            List<CasCsweb> liste = e.getValue();
            Map<Long, CasCspro.Distant> distants;
            try {
                distants = rapprocher(e.getKey(), liste);
            } catch (RuntimeException ex) {
                marquer(liste, ex.getMessage() == null ? ex.toString() : ex.getMessage(), Set.of());
                echecs += liste.size();
                messages.add(e.getKey() + " : " + ex.getMessage());
                continue;
            }
            for (int i = 0; i < liste.size(); i += LOT) {
                List<CasCsweb> lot = liste.subList(i, Math.min(liste.size(), i + LOT));
                try {
                    // un îlot que la tablette a pris en main n'est plus réécrit : il compte comme envoyé
                    Set<Long> repris = new HashSet<>();
                    List<CasCspro> envoi = new ArrayList<>();
                    for (CasCsweb c : lot) {
                        CasCspro x = aEnvoyer(e.getKey(), c, distants.get(c.getId()));
                        if (x == null) repris.add(c.getId()); else envoi.add(x);
                    }
                    if (envoi.isEmpty()) { marquer(lot, null, repris); envoyes += lot.size(); continue; }
                    try {
                        csweb.deposerCas(e.getKey(), envoi);
                    } catch (mg.instat.rgph4.domain.service.cspro.DictionnaireInconnuException inconnu) {
                        // la plateforme déclare elle-même les dictionnaires qu'elle alimente, à partir de sa copie embarquée
                        String source = dicos.source(inconnu.dictionnaire()).orElseThrow(() -> new IllegalStateException(inconnu.getMessage() + " (à déclarer dans CSWeb)"));
                        log.info("Déclaration du dictionnaire {} dans CSWeb", inconnu.dictionnaire());
                        csweb.declarerDictionnaire(source);
                        evenements.publishEvent(new mg.instat.rgph4.application.dto.DictionnairesDeclares(List.of(inconnu.dictionnaire()), "dictionnaire déclaré automatiquement dans CSWeb"));
                        try {
                            csweb.deposerCas(e.getKey(), envoi);
                        } catch (mg.instat.rgph4.domain.service.cspro.DictionnaireInconnuException encore) {
                            throw new IllegalStateException("CSWeb refuse les cas " + e.getKey() + " après déclaration du dictionnaire (voir le journal CSWeb)");
                        }
                    }
                    marquer(lot, null, repris);
                    envoyes += lot.size();
                } catch (RuntimeException ex) {
                    marquer(lot, ex.getMessage() == null ? ex.toString() : ex.getMessage(), Set.of());
                    echecs += lot.size();
                    messages.add(e.getKey() + " : " + ex.getMessage());
                    break; // le dictionnaire est en défaut : inutile d'insister sur les lots suivants
                }
            }
        }
        if (envoyes + echecs > 0) log.info("Cas CSWeb : {} envoyé(s), {} en échec", envoyes, echecs);
        return new Bilan(envoyes, echecs, messages);
    }

    /**
     * Rapproche les cas à envoyer de ceux que CSWeb détient déjà (lus par univers) : avant le premier envoi, reprend le guid d'un cas de
     * même clé écrit par un autre rédacteur (chef d'équipe sur AFFECT, par exemple), car CSWeb n'identifie un cas que par son guid et un
     * second guid pour la même clé ferait un doublon sur la tablette ; pour un dictionnaire partagé (cahier commune), relit le cas à
     * chaque envoi pour n'en réécrire que les items de la plateforme et repartir de son horloge.
     */
    private Map<Long, CasCspro.Distant> rapprocher(String dictionnaire, List<CasCsweb> liste) {
        boolean partage = dicos.itemsPlateforme(dictionnaire).isPresent();
        Map<String, List<CasCsweb>> parUnivers = new TreeMap<>();
        for (CasCsweb c : liste) {
            if ((partage || c.getEnvoyeVersion() == 0) && c.getCle().length() >= 4) parUnivers.computeIfAbsent(c.getCle().substring(0, 4), k -> new ArrayList<>()).add(c);
        }
        Map<Long, CasCspro.Distant> distants = new HashMap<>();
        for (Map.Entry<String, List<CasCsweb>> u : parUnivers.entrySet()) {
            Map<String, CasCspro.Distant> existants = csweb.casDistants(dictionnaire, u.getKey());
            if (existants.isEmpty()) continue;
            List<CasCsweb> adoptes = new ArrayList<>();
            for (CasCsweb c : u.getValue()) {
                CasCspro.Distant d = existants.get(c.getCle());
                if (d == null) continue;
                distants.put(c.getId(), d);
                if (!d.id().equals(c.getGuid())) { c.setGuid(d.id()); adoptes.add(c); }
            }
            if (adoptes.isEmpty()) continue;
            tx.executeWithoutResult(s -> { for (CasCsweb c : adoptes) cas.findById(c.getId()).ifPresent(e -> { e.setGuid(c.getGuid()); cas.save(e); }); });
            log.info("Cas {} : {} identifiant(s) repris de CSWeb (univers {})", dictionnaire, adoptes.size(), u.getKey());
        }
        return distants;
    }

    /**
     * Le cas tel qu'il part vers CSWeb : texte entier de la plateforme, ou fusion avec le cas distant pour un dictionnaire partagé ;
     * null pour un îlot déjà pris en main par la tablette (validé ou limite validée), auquel la plateforme ne touche plus.
     */
    private CasCspro aEnvoyer(String dictionnaire, CasCsweb c, CasCspro.Distant distant) {
        if (DictionnairesCarto2027.ILOT.equals(dictionnaire) && distant != null && DictionnairesCarto2027.ilotPrisEnMainParLaTablette(distant.texte())) return null;
        String texte = c.getTexte();
        Optional<Set<String>> partage = distant == null ? dicos.itemsPlateforme(dictionnaire) : dicos.itemsPlateforme(dictionnaire, distant.texte());
        if (partage.isPresent() && distant != null) texte = dicos.disposition(dictionnaire).fusionner(distant.texte(), texte, partage.get(), dicos.clesOccurrences(dictionnaire));
        return new CasCspro(c.getGuid(), c.getCle(), c.getLibelle(), texte, c.isSupprime(), c.getVersion(), distant == null ? null : distant.horloge());
    }

    private void marquer(List<CasCsweb> lot, String erreur, Set<Long> repris) {
        Instant maintenant = horloge.instant();
        tx.executeWithoutResult(s -> {
            for (CasCsweb c : cas.findAllById(lot.stream().map(CasCsweb::getId).toList())) {
                c.setTentatives(c.getTentatives() + 1);
                if (erreur == null) { c.setEnvoyeVersion(c.getVersion()); c.setEnvoyeLe(maintenant); c.setErreur(null); c.setReprisParTablette(repris.contains(c.getId())); }
                else c.setErreur(tronquer(erreur, 500));
                cas.save(c);
            }
        });
    }

    /** Résultat de la déclaration d'un dictionnaire dans CSWeb. */
    public record Declaration(String dictionnaire, boolean ok, String erreur) {}

    /**
     * Déclare (ou met à jour) dans CSWeb les dictionnaires embarqués (ceux que la plateforme écrit et ceux du mobile seul), puis renvoie ce qui attendait. À lancer quand la
     * structure d'un dictionnaire a changé côté CARTO2027 : CSWeb ne met pas à jour tout seul un dictionnaire qu'il connaît déjà.
     */
    public List<Declaration> declarerDictionnaires() {
        if (!csweb.actif()) throw ErreurMetier.invalide("CSWeb n'est pas branché");
        List<Declaration> r = new ArrayList<>();
        for (Map.Entry<String, String> e : dicos.sources().entrySet()) {
            try { csweb.declarerDictionnaire(e.getValue()); r.add(new Declaration(e.getKey(), true, null)); }
            catch (RuntimeException ex) { r.add(new Declaration(e.getKey(), false, ex.getMessage())); }
        }
        // CSWeb refait les tables du breakout d'un dictionnaire modifié à son prochain passage : on le lance tout de suite
        List<String> declares = r.stream().filter(Declaration::ok).map(Declaration::dictionnaire).toList();
        if (!declares.isEmpty()) evenements.publishEvent(new mg.instat.rgph4.application.dto.DictionnairesDeclares(declares, "dictionnaires redéclarés dans CSWeb"));
        envoyer();
        return r;
    }

    public long enAttente() { return cas.compterAEnvoyer(); }
    public long enEchec() { return cas.compterEnEchec(); }

    public Optional<String> derniereErreur() {
        return cas.enEchec().stream().findFirst().map(c -> "cas " + c.getDictionnaire() + " " + c.getCle() + " : " + c.getErreur());
    }

    /** État des cas d'une équipe, pour les écrans et les contrôles. */
    public List<CasCsweb> deLEquipe(Long equipeId) { return cas.findByEquipeIdOrderByDictionnaireAscCleAsc(equipeId); }

    private static String tronquer(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
}
