-- Sprint A (revue ECC du 04/12/2026) : la publication d'un paquet et le dépôt dans CSWeb sont deux étapes distinctes.
-- La base enregistre l'état du dépôt (file d'attente rejouée après validation de la transaction et toutes les minutes) ;
-- un paquet « publié » dont le fichier n'a pas atteint CSWeb est visible comme tel au lieu de passer pour distribué.
ALTER TABLE paquets_cartes
    ADD COLUMN depot_csweb      varchar(12) NOT NULL DEFAULT 'SANS_OBJET' CHECK (depot_csweb IN ('SANS_OBJET','EN_ATTENTE','DEPOSE','ECHEC')),
    ADD COLUMN depot_erreur     varchar(500),
    ADD COLUMN depot_tentatives integer     NOT NULL DEFAULT 0,
    ADD COLUMN depose_le        timestamptz;

-- Les paquets déjà publiés sont redéposés une fois (copie idempotente) : on ne sait pas s'ils ont atteint CSWeb.
UPDATE paquets_cartes SET depot_csweb = 'EN_ATTENTE' WHERE statut = 'PUBLIE';

-- Une seule version par (type, commune, pré-ZD, îlot) et un seul paquet publié à la fois pour cette clé.
CREATE UNIQUE INDEX uq_paquets_version ON paquets_cartes (type, commune_code, pre_zd_code, ilot_numero, version) NULLS NOT DISTINCT;
CREATE UNIQUE INDEX uq_paquets_publie  ON paquets_cartes (type, commune_code, pre_zd_code, ilot_numero) NULLS NOT DISTINCT WHERE statut = 'PUBLIE';
CREATE INDEX idx_paquets_depot ON paquets_cartes (depot_csweb) WHERE depot_csweb IN ('EN_ATTENTE','ECHEC');

-- Manifestes d'équipe à (re)déposer dans CSWeb : une ligne par équipe, régénérée à chaque changement qui la concerne.
CREATE TABLE manifestes_equipe (
    equipe_id   bigint      PRIMARY KEY REFERENCES equipes(id) ON DELETE CASCADE,
    etat        varchar(12) NOT NULL DEFAULT 'EN_ATTENTE' CHECK (etat IN ('EN_ATTENTE','DEPOSE','ECHEC')),
    erreur      varchar(500),
    tentatives  integer     NOT NULL DEFAULT 0,
    demande_le  timestamptz NOT NULL DEFAULT now(),
    depose_le   timestamptz
);
INSERT INTO manifestes_equipe (equipe_id) SELECT id FROM equipes;
