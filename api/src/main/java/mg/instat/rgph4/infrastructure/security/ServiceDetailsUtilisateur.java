package mg.instat.rgph4.infrastructure.security;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ServiceDetailsUtilisateur implements UserDetailsService {
    private final UtilisateurRepository utilisateurs;

    @Override
    public UserDetails loadUserByUsername(String login) {
        return utilisateurs.findByLoginIgnoreCase(login)
                .map(UtilisateurPrincipal::de)
                .orElseThrow(() -> new UsernameNotFoundException("Compte inconnu"));
    }
}
