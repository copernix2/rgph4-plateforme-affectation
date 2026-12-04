package mg.instat.rgph4.application.dto;

import java.time.Instant;

/**
 * Une concession (unité de dénombrement) de la vue v_concessions (contrat documenté dans docs/DEPLOIEMENT.md) :
 * pre_zd_code, ilot_numero, numero, type (1 bâtiment, 2 infrastructure hors structure, 3 site sans-abri, 4 point à supprimer),
 * latitude, longitude, precision_gps, forme, etages, occupation, usage_local, nb_locaux, nb_menages, nb_personnes,
 * agent_login, chef_login, date_releve, cle.
 */
public record LigneConcession(String cle, String preZd, String ilot, Integer numero, int type, double latitude, double longitude,
                              Integer precisionGps, Integer forme, Integer etages, Integer occupation, String usageLocal,
                              Integer nbLocaux, Integer nbMenages, Integer nbPersonnes, String agentLogin, String chefLogin,
                              Instant dateReleve) {}
