package mg.instat.rgph4.application.service;

import jakarta.servlet.http.HttpServletRequest;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.EntreeJournal;
import mg.instat.rgph4.domain.repository.EntreeJournalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/**
 * Journalisation des actions, toujours écrite dans sa propre transaction.
 * {@link #tracer} attend la validation de la transaction en cours : une action annulée (rollback) ne laisse pas de trace trompeuse.
 * {@link #tracerPour} écrit tout de suite : il sert aux échecs (connexion refusée, bloquée) qui doivent rester visibles.
 */
@Service
public class ServiceJournal {

    private final EntreeJournalRepository journal;
    private final UtilisateurCourant courant;
    private final TransactionTemplate nouvelleTransaction;

    public ServiceJournal(EntreeJournalRepository journal, UtilisateurCourant courant, PlatformTransactionManager transactions) {
        this.journal = journal;
        this.courant = courant;
        this.nouvelleTransaction = new TransactionTemplate(transactions);
        this.nouvelleTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Trace une action métier ; si une transaction est en cours, l'entrée n'est écrite qu'après sa validation. */
    public void tracer(String action, String objetType, Object objetId, Map<String, Object> details) {
        EntreeJournal e = entree(null, action, objetType, objetId, details);
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { ecrire(e); }
            });
        } else {
            ecrire(e);
        }
    }

    /** Trace immédiatement, même si la transaction englobante est ensuite annulée (échecs d'authentification). */
    public void tracerPour(String login, String action, String objetType, Object objetId, Map<String, Object> details) {
        ecrire(entree(login, action, objetType, objetId, details));
    }

    private void ecrire(EntreeJournal e) { nouvelleTransaction.executeWithoutResult(t -> journal.save(e)); }

    /** L'entrée est construite au moment de l'appel : l'utilisateur et la requête HTTP sont encore connus. */
    private EntreeJournal entree(String login, String action, String objetType, Object objetId, Map<String, Object> details) {
        EntreeJournal e = EntreeJournal.builder().action(action).objetType(objetType)
                .objetId(objetId == null ? null : String.valueOf(objetId)).details(details).build();
        courant.optionnel().ifPresentOrElse(u -> { e.setUtilisateur(u.login()); e.setRole(u.role().name()); }, () -> e.setUtilisateur(login));
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String fwd = req.getHeader("X-Forwarded-For");
            e.setIp(fwd != null ? fwd.split(",")[0].trim() : req.getRemoteAddr());
            String ua = req.getHeader("User-Agent");
            e.setAgentUtilisateur(ua == null ? null : ua.substring(0, Math.min(ua.length(), 300)));
        }
        return e;
    }
}
