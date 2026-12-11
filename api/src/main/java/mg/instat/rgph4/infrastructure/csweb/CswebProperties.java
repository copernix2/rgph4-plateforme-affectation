package mg.instat.rgph4.infrastructure.csweb;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Branchement sur CSWeb Community.
 * modeFichiers = "volume" : écriture directe dans le volume Docker des fichiers CSWeb (conseillé pour les MBTiles) ;
 * modeFichiers = "api" : PUT /api/files/{chemin}/content.
 */
@ConfigurationProperties(prefix = "csweb")
public record CswebProperties(boolean actif, String urlApi, String compteService, String motDePasseService,
                              String clientId, String clientSecret, String modeFichiers, String dossierFichiers,
                              String racine, int roleTablette) {}
