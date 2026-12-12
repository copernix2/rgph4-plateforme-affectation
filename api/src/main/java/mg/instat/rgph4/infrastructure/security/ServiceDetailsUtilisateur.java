package mg.instat.rgph4.infrastructure.security;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.service.ServiceDroits;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ServiceDetailsUtilisateur implements UserDetailsService {
    private final UtilisateurRepository utilisateurs;
    private final ServiceDroits droits;

    @Override
    public UserDetails loadUserByUsername(String login) {
        return utilisateurs.findByLoginIgnoreCase(login)
                .map(u -> UtilisateurPrincipal.de(u, droits.permissionsDe(u)))
                .orElseThrow(() -> new UsernameNotFoundException("Compte inconnu"));
    }
}
