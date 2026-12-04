package mg.instat.rgph4.application.dto;

import java.time.Instant;

/** Un couple (login, appareil) de l'historique de synchronisation CSWeb : première et dernière synchro, nombre de synchros. */
public record LigneAppareil(String login, String appareil, Instant premiere, Instant derniere, long nbSynchros) {}
