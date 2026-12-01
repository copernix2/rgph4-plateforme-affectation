package mg.instat.rgph4.infrastructure.seed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Au premier démarrage : crée le compte administrateur (APP_ADMIN_LOGIN / APP_ADMIN_MOT_DE_PASSE).
 * Avec APP_DEMO=true : ajoute un jeu de démonstration fictif (codes 99xx) pour la formation et les tests.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Amorcage implements ApplicationRunner {

    private final UtilisateurRepository utilisateurs;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final CommuneRepository communes;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final PasswordEncoder encodeur;

    @Value("${app.admin.login:admin}") private String adminLogin;
    @Value("${app.admin.mot-de-passe:}") private String adminMdp;
    @Value("${app.demo:false}") private boolean demo;
    @Value("${app.demo.mot-de-passe:Demo2026!}") private String demoMdp;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (utilisateurs.count() == 0) {
            if (adminMdp == null || adminMdp.length() < 12) {
                throw new IllegalStateException("Premier démarrage : définissez APP_ADMIN_MOT_DE_PASSE (12 caractères minimum)");
            }
            utilisateurs.save(Utilisateur.builder().login(adminLogin.toLowerCase()).nom("Administrateur").role(Role.ADMIN)
                    .motDePasse(encodeur.encode(adminMdp)).build());
            log.info("Compte administrateur « {} » créé", adminLogin);
        }
        if (demo && !regions.existsById("99")) demo();
    }

    private void demo() {
        regions.save(Region.builder().code("99").nom("Région démo").build());
        districts.save(District.builder().code("9901").nom("District démo").regionCode("99").build());
        String[][] cs = {{"9901", "Commune démo A", "URBAIN"}, {"9902", "Commune démo B", "RURAL"}};
        for (String[] c : cs) communes.save(Commune.builder().code(c[0]).nom(c[1]).districtCode("9901").milieu(c[2]).build());
        Equipe e1 = equipes.save(Equipe.builder().code("EQ-D01").nom("Équipe démo 1").regionCode("99").districtCode("9901").build());
        Equipe e2 = equipes.save(Equipe.builder().code("EQ-D02").nom("Équipe démo 2").regionCode("99").districtCode("9901").build());
        String h = encodeur.encode(demoMdp);
        utilisateurs.save(Utilisateur.builder().login("national.demo").nom("Superviseur national").prenom("Démo").role(Role.SUPERVISEUR_NATIONAL).motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("regional.demo").nom("Superviseur régional").prenom("Démo").role(Role.SUPERVISEUR_REGIONAL).regionCode("99").motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("departemental.demo").nom("Superviseur départemental").prenom("Démo").role(Role.SUPERVISEUR_DEPARTEMENTAL).regionCode("99").districtCode("9901").motDePasse(h).build());
        utilisateurs.save(Utilisateur.builder().login("controleur.demo").nom("Contrôleur").prenom("Démo").role(Role.CONTROLEUR).regionCode("99").districtCode("9901").motDePasse(h).build());
        int n = 0;
        for (Equipe e : new Equipe[]{e1, e2}) {
            n++;
            utilisateurs.save(Utilisateur.builder().login("chef" + n + ".demo").nom("Chef " + n).prenom("Démo").role(Role.CHEF_EQUIPE)
                    .equipeId(e.getId()).regionCode("99").districtCode("9901").motDePasse(h).build());
            for (int a = 1; a <= 3; a++) {
                utilisateurs.save(Utilisateur.builder().login("agent" + n + a + ".demo").nom("Agent " + n + "." + a).prenom("Démo")
                        .role(Role.AGENT).equipeId(e.getId()).regionCode("99").districtCode("9901").motDePasse(h).build());
            }
        }
        for (String c : new String[]{"9901", "9902"}) {
            for (int p = 1; p <= 4; p++) {
                String code = c + "_" + String.format("%03d", p);
                preZds.save(PreZd.builder().code(code).communeCode(c).numero(String.format("%03d", p))
                        .populationEstimee(900 + 37 * p).menagesEstimes(180 + 8 * p).build());
                for (int i = 1; i <= 6; i++) ilots.save(Ilot.builder().preZdCode(code).numero(String.format("%02d", i)).structuresAttendues(20 + i).build());
            }
        }
        log.info("Jeu de démonstration créé (mot de passe commun des comptes .demo défini par APP_DEMO_MOT_DE_PASSE)");
    }
}
