package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.Parametre;
import mg.instat.rgph4.domain.entity.Phase;
import mg.instat.rgph4.domain.repository.ParametreRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Réglages de la plateforme tenus par l'administrateur. La phase par défaut (formation ou terrain) est celle que la
 * plateforme propose d'office : création d'équipe (et phase retenue quand la requête n'en donne pas), filtres des listes.
 */
@Service
@RequiredArgsConstructor
public class ServiceParametres {

    private final ParametreRepository parametres;
    private final UtilisateurCourant courant;
    private final ServiceJournal journal;
    private final Clock horloge;

    @Transactional(readOnly = true)
    public Vues.Parametres lire() {
        Phase p = phaseParDefaut();
        Parametre brut = parametres.findById(Parametre.PHASE_PAR_DEFAUT).orElse(null);
        Parametre fusion = parametres.findById(Parametre.CARTE_COMMUNE_FUSION).orElse(null);
        return new Vues.Parametres(p.chiffre, p.libelle, brut == null ? null : brut.getModifieLe(), brut == null ? null : brut.getModifiePar(),
                carteCommuneFusion(), fusion == null ? null : fusion.getModifieLe(), fusion == null ? null : fusion.getModifiePar());
    }

    /** Mode de la fusion des cartes de pré-ZD face à une carte de commune déposée à la main ; « garder » si absent ou illisible. */
    @Transactional(readOnly = true)
    public String carteCommuneFusion() {
        return parametres.findById(Parametre.CARTE_COMMUNE_FUSION).map(x -> x.getValeur().trim())
                .filter(v -> v.equals(Parametre.FUSION_REMPLACER) || v.equals(Parametre.FUSION_GARDER)).orElse(Parametre.FUSION_GARDER);
    }

    /** Vrai quand la fusion doit remplacer une carte de commune déposée à la main devenue plus ancienne que les cartes de pré-ZD. */
    @Transactional(readOnly = true)
    public boolean fusionRemplaceCarteManuelle() { return Parametre.FUSION_REMPLACER.equals(carteCommuneFusion()); }

    @Transactional
    public Vues.Parametres changerCarteCommuneFusion(String mode) {
        if (!Parametre.FUSION_GARDER.equals(mode) && !Parametre.FUSION_REMPLACER.equals(mode)) throw ErreurMetier.invalide("Mode attendu : garder ou remplacer");
        String ancien = carteCommuneFusion();
        Parametre p = parametres.findById(Parametre.CARTE_COMMUNE_FUSION).orElseGet(() -> Parametre.builder().cle(Parametre.CARTE_COMMUNE_FUSION).build());
        p.setValeur(mode);
        p.setModifieLe(Instant.now(horloge));
        p.setModifiePar(courant.utilisateur().login());
        parametres.save(p);
        if (!ancien.equals(mode))
            journal.tracer("CARTE_COMMUNE_FUSION_MODIFIEE", "PARAMETRE", Parametre.CARTE_COMMUNE_FUSION, Map.of("avant", ancien, "apres", mode));
        return lire();
    }

    /** Phase par défaut ; terrain si le réglage est absent ou illisible. */
    @Transactional(readOnly = true)
    public Phase phaseParDefaut() {
        return parametres.findById(Parametre.PHASE_PAR_DEFAUT).map(x -> {
            try { return Phase.de(Integer.parseInt(x.getValeur().trim())); } catch (RuntimeException e) { return Phase.TERRAIN; }
        }).orElse(Phase.TERRAIN);
    }

    @Transactional
    public Vues.Parametres changerPhaseParDefaut(int chiffre) {
        Phase nouvelle;
        try { nouvelle = Phase.de(chiffre); } catch (IllegalArgumentException e) { throw ErreurMetier.invalide(e.getMessage()); }
        Phase ancienne = phaseParDefaut();
        String par = courant.utilisateur().login();
        Parametre p = parametres.findById(Parametre.PHASE_PAR_DEFAUT).orElseGet(() -> Parametre.builder().cle(Parametre.PHASE_PAR_DEFAUT).build());
        p.setValeur(String.valueOf(nouvelle.chiffre));
        p.setModifieLe(Instant.now(horloge));
        p.setModifiePar(par);
        parametres.save(p);
        if (ancienne != nouvelle)
            journal.tracer("PHASE_PAR_DEFAUT_MODIFIEE", "PARAMETRE", Parametre.PHASE_PAR_DEFAUT, Map.of("avant", ancienne.chiffre, "apres", nouvelle.chiffre));
        return lire();
    }
}
