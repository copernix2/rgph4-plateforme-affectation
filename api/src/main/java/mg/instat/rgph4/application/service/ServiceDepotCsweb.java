package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.ManifesteEquipeRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.task.TaskExecutor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/**
 * File d'attente des dépôts dans CSWeb (paquets publiés et manifestes d'équipe), rejouée hors de toute transaction métier :
 * après validation de la transaction qui a demandé le dépôt, à la demande (bouton « Relancer ») et toutes les minutes.
 * La base reste la référence : un paquet est PUBLIE dès la validation, son fichier est EN_ATTENTE tant que CSWeb ne l'a pas reçu.
 */
@Slf4j
@Service
public class ServiceDepotCsweb {

    /** Compte rendu d'une passe de dépôt. */
    public record Bilan(boolean cswebActif, int paquetsDeposes, int manifestesDeposes, int casDeposes, int echecs, long enAttente, List<String> messages) {}

    private static final List<EtatDepot> A_TRAITER = List.of(EtatDepot.EN_ATTENTE, EtatDepot.ECHEC);

    private final PaquetCarteRepository paquets;
    private final ManifesteEquipeRepository manifestes;
    private final ServiceManifeste serviceManifeste;
    private final ServiceCasCsweb serviceCas;
    private final PasserelleCsweb csweb;
    private final TransactionTemplate tx;
    private final TaskExecutor executeur;
    private final ObjectMapper json;
    private final ReentrantLock verrou = new ReentrantLock();

    public ServiceDepotCsweb(PaquetCarteRepository paquets, ManifesteEquipeRepository manifestes, ServiceManifeste serviceManifeste,
                             ServiceCasCsweb serviceCas, PasserelleCsweb csweb, PlatformTransactionManager gestionnaire,
                             @org.springframework.beans.factory.annotation.Qualifier("applicationTaskExecutor") TaskExecutor executeur, ObjectMapper json) {
        this.paquets = paquets;
        this.manifestes = manifestes;
        this.serviceManifeste = serviceManifeste;
        this.serviceCas = serviceCas;
        this.csweb = csweb;
        this.executeur = executeur;
        this.json = json;
        // Les marquages se font toujours dans une transaction à part : la passe peut tourner dans un afterCommit,
        // où la transaction d'origine est encore liée au fil d'exécution mais déjà validée.
        this.tx = new TransactionTemplate(gestionnaire);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Marque les équipes dont CSWeb doit être remis à jour (cas REF_PREZD, BATI, AFFECT, EQUIPE_TERRAIN et, pendant la transition,
     * le manifeste), puis lance une passe de dépôt dès que la transaction courante est validée.
     */
    @Transactional
    public void demanderManifestes(Collection<Long> equipeIds) {
        for (Long id : new TreeSet<>(equipeIds.stream().filter(Objects::nonNull).toList())) {
            ManifesteEquipe m = manifestes.findById(id).orElseGet(() -> ManifesteEquipe.builder().equipeId(id).build());
            m.setEtat(EtatDepot.EN_ATTENTE);
            m.setDemandeLe(Instant.now());
            manifestes.save(m);
        }
        traiterApresValidation();
    }

    /** Lance une passe de dépôt en arrière-plan une fois la transaction courante validée (ou tout de suite s'il n'y en a pas). */
    public void traiterApresValidation() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { traiterEnArrierePlan(); }
            });
        } else traiterEnArrierePlan();
    }

    /** Passe de dépôt sur un fil d'exécution à part (jamais celui de la requête ni celui de la transaction qui l'a demandée). */
    public void traiterEnArrierePlan() {
        executeur.execute(() -> {
            try { traiter(); } catch (RuntimeException e) { log.error("Passe de dépôt CSWeb en échec : {}", e.getMessage()); }
        });
    }

    @Scheduled(fixedDelayString = "${csweb.relance-ms:60000}", initialDelayString = "${csweb.relance-initiale-ms:15000}")
    public void relancePeriodique() {
        if (csweb.actif()) traiterEnArrierePlan();
    }

    /** Dépose tout ce qui est en attente ou en échec. Bloquant : une seule passe à la fois, les autres attendent leur tour. */
    public Bilan traiter() {
        if (!csweb.actif()) {
            return new Bilan(false, 0, 0, 0, 0, enAttente(), List.of("CSWeb non branché : les fichiers publiés restent en attente de dépôt"));
        }
        verrou.lock();
        try {
            int deposes = 0, manifs = 0, casEnvoyes = 0, echecs = 0;
            List<String> messages = new ArrayList<>();
            for (PaquetCarte p : paquets.findByStatutAndDepotCswebInOrderByPublieLe(StatutPaquet.PUBLIE, A_TRAITER)) {
                String chemin = ServicePaquet.cheminCsweb(p, csweb.racine());
                try {
                    Path source = Paths.get(p.getCheminStockage());
                    if (!Files.isRegularFile(source)) throw new IOException("fichier absent du stockage de la plateforme : " + source.getFileName());
                    csweb.deposerFichier(chemin, source);
                    marquerPaquet(p.getId(), EtatDepot.DEPOSE, null);
                    deposes++;
                } catch (IOException | RuntimeException e) {
                    marquerPaquet(p.getId(), EtatDepot.ECHEC, e.getMessage());
                    echecs++;
                    messages.add(chemin + " : " + e.getMessage());
                }
            }
            for (ManifesteEquipe m : manifestes.findByEtatInOrderByDemandeLe(A_TRAITER)) {
                try {
                    deposerManifeste(m.getEquipeId());
                    marquerManifeste(m.getEquipeId(), EtatDepot.DEPOSE, null);
                    manifs++;
                } catch (IOException | RuntimeException e) {
                    marquerManifeste(m.getEquipeId(), EtatDepot.ECHEC, e.getMessage());
                    echecs++;
                    messages.add("manifeste de l'équipe " + m.getEquipeId() + " : " + e.getMessage());
                }
                // les cas des dictionnaires (ce que la tablette reçoit par syncdata) suivent le même signal que le manifeste
                try {
                    ServiceCasCsweb.Bilan b = serviceCas.publier(m.getEquipeId());
                    casEnvoyes += b.envoyes(); echecs += b.echecs(); messages.addAll(b.messages());
                } catch (RuntimeException e) {
                    echecs++;
                    messages.add("cas CSWeb de l'équipe " + m.getEquipeId() + " : " + e.getMessage());
                }
            }
            // relance de ce qui n'était pas passé (dictionnaire déclaré entre-temps, CSWeb revenu)
            if (serviceCas.enAttente() > 0) {
                ServiceCasCsweb.Bilan b = serviceCas.envoyer();
                casEnvoyes += b.envoyes(); echecs += b.echecs(); messages.addAll(b.messages());
            }
            messages.forEach(m -> log.warn("Dépôt CSWeb en échec : {}", m));
            if (deposes + manifs + casEnvoyes + echecs > 0) log.info("Dépôts CSWeb : {} paquet(s), {} manifeste(s), {} cas, {} échec(s)", deposes, manifs, casEnvoyes, echecs);
            return new Bilan(true, deposes, manifs, casEnvoyes, echecs, enAttente(), messages);
        } finally {
            verrou.unlock();
        }
    }

    public long enAttente() {
        return paquets.countByStatutAndDepotCsweb(StatutPaquet.PUBLIE, EtatDepot.EN_ATTENTE) + manifestes.countByEtat(EtatDepot.EN_ATTENTE)
                + serviceCas.enAttente() - serviceCas.enEchec();
    }

    public long enEchec() {
        return paquets.countByStatutAndDepotCsweb(StatutPaquet.PUBLIE, EtatDepot.ECHEC) + manifestes.countByEtat(EtatDepot.ECHEC) + serviceCas.enEchec();
    }

    /** Dernier message d'erreur de dépôt, pour l'afficher dans le bandeau de l'interface. */
    public Optional<String> derniereErreur() {
        Optional<String> p = paquets.findByStatutAndDepotCswebInOrderByPublieLe(StatutPaquet.PUBLIE, List.of(EtatDepot.ECHEC)).stream()
                .map(x -> ServicePaquet.cheminCsweb(x, csweb.racine()) + " : " + x.getDepotErreur()).reduce((a, b) -> b);
        if (p.isPresent()) return p;
        Optional<String> m = manifestes.findByEtatInOrderByDemandeLe(List.of(EtatDepot.ECHEC)).stream().map(x -> "manifeste équipe " + x.getEquipeId() + " : " + x.getErreur()).reduce((a, b) -> b);
        return m.isPresent() ? m : serviceCas.derniereErreur();
    }

    /** Dossier de l'équipe dans CSWeb = son univers de synchronisation ZXXX (phase + numéro), jamais le seul code (unique par phase). */
    static String cheminManifeste(String racine, Map<String, Object> manifeste) {
        Object u = manifeste.get("univers");
        if (u == null) throw new IllegalStateException("Manifeste sans univers de synchronisation");
        return racine + "/equipes/" + u + "/manifest.json";
    }

    private void deposerManifeste(Long equipeId) throws IOException {
        Map<String, Object> man = serviceManifeste.construire(equipeId);
        Path tmp = Files.createTempFile("manifest", ".json");
        try {
            json.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(tmp.toFile(), man);
            csweb.deposerFichier(cheminManifeste(csweb.racine(), man), tmp);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void marquerPaquet(Long id, EtatDepot etat, String erreur) {
        tx.executeWithoutResult(s -> paquets.findById(id).ifPresent(p -> {
            p.setDepotCsweb(etat);
            p.setDepotErreur(erreur == null ? null : erreur.substring(0, Math.min(erreur.length(), 500)));
            p.setDepotTentatives(p.getDepotTentatives() + 1);
            if (etat == EtatDepot.DEPOSE) p.setDeposeLe(Instant.now());
        }));
    }

    private void marquerManifeste(Long equipeId, EtatDepot etat, String erreur) {
        tx.executeWithoutResult(s -> manifestes.findById(equipeId).ifPresent(m -> {
            m.setEtat(etat);
            m.setErreur(erreur == null ? null : erreur.substring(0, Math.min(erreur.length(), 500)));
            m.setTentatives(m.getTentatives() + 1);
            if (etat == EtatDepot.DEPOSE) m.setDeposeLe(Instant.now());
        }));
    }
}
