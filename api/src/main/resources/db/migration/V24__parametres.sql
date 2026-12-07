-- Réglages de la plateforme modifiables sur le web par l'administrateur (clé → valeur).
-- phase_par_defaut : phase proposée d'office (0 formation, 1 terrain) à la création d'une équipe et dans les filtres.
CREATE TABLE IF NOT EXISTS parametres (
    cle         varchar(64) PRIMARY KEY,
    valeur      varchar(255) NOT NULL,
    modifie_le  timestamptz NOT NULL DEFAULT now(),
    modifie_par varchar(64)
);
INSERT INTO parametres (cle, valeur) VALUES ('phase_par_defaut', '1') ON CONFLICT (cle) DO NOTHING;
