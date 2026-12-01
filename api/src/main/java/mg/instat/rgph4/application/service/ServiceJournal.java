package mg.instat.rgph4.application.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.entity.EntreeJournal;
import mg.instat.rgph4.domain.repository.EntreeJournalRepository;
import mg.instat.rgph4.infrastructure.security.UtilisateurPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/** Journalisation des actions : écrite dans sa propre transaction, pour garder aussi les échecs. */
@Service
@RequiredArgsConstructor
public class ServiceJournal {

    private final EntreeJournalRepository journal;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void tracer(String action, String objetType, Object objetId, Map<String, Object> details) {
        tracerPour(null, action, objetType, objetId, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void tracerPour(String login, String action, String objetType, Object objetId, Map<String, Object> details) {
        EntreeJournal e = EntreeJournal.builder().action(action).objetType(objetType)
                .objetId(objetId == null ? null : String.valueOf(objetId)).details(details).build();
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof UtilisateurPrincipal u) {
            e.setUtilisateur(u.login());
            e.setRole(u.role().name());
        } else {
            e.setUtilisateur(login);
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String fwd = req.getHeader("X-Forwarded-For");
            e.setIp(fwd != null ? fwd.split(",")[0].trim() : req.getRemoteAddr());
            String ua = req.getHeader("User-Agent");
            e.setAgentUtilisateur(ua == null ? null : ua.substring(0, Math.min(ua.length(), 300)));
        }
        journal.save(e);
    }
}
