package mg.instat.rgph4.application.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Garde-fous communs aux dépôts de fichiers : espace disque restant. */
final class ControleFichiers {
    /** Marge conservée sur le volume des paquets : jamais remplir le disque (base, journaux, CSWeb sur la même machine). */
    static final long MARGE_OCTETS = 512L * 1024 * 1024;

    private ControleFichiers() {}

    /** Refuse (507) un fichier qui laisserait moins de 512 Mo libres sur le volume de stockage. */
    static void verifierEspace(Path dossier, long tailleOctets) throws IOException {
        long libre = Files.getFileStore(dossier).getUsableSpace();
        if (libre - tailleOctets < MARGE_OCTETS)
            throw new ErreurMetier(org.springframework.http.HttpStatus.INSUFFICIENT_STORAGE,
                    "Espace disque insuffisant sur le serveur : " + (libre / (1024 * 1024)) + " Mo libres pour un fichier de " + (tailleOctets / (1024 * 1024)) + " Mo");
    }
}
