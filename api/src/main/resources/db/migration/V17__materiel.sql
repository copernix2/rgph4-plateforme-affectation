-- Suivi du matériel (sprint G2) : registre des équipements remis aux équipes (tablettes, power banks, GPS, cartes SIM…)
-- et journal de leurs mouvements (remise, retour, panne, perte, réparation, retrait).
CREATE TABLE equipements (
    id                   bigserial PRIMARY KEY,
    type                 varchar(12) NOT NULL CHECK (type IN ('TABLETTE','POWER_BANK','GPS','CARTE_SIM','CHARGEUR','AUTRE')),
    numero_serie         varchar(80) NOT NULL UNIQUE,
    modele               varchar(120),
    identifiant_appareil varchar(64),                      -- identifiant « device » vu par CSWeb (tablettes)
    etat                 varchar(10) NOT NULL DEFAULT 'EN_STOCK' CHECK (etat IN ('EN_STOCK','REMIS','EN_PANNE','PERDU','RETIRE')),
    agent_terrain_id     bigint REFERENCES agents_terrain(id) ON DELETE SET NULL,
    equipe_id            bigint REFERENCES equipes(id) ON DELETE SET NULL,
    region_code          varchar(4),
    district_code        varchar(8),
    remis_le             timestamptz,
    commentaire          text,
    cree_le              timestamptz NOT NULL DEFAULT now(),
    cree_par             varchar(64)
);
CREATE INDEX idx_equipements_etat ON equipements(etat);
CREATE INDEX idx_equipements_appareil ON equipements(identifiant_appareil);
CREATE TABLE mouvements_equipement (
    id               bigserial PRIMARY KEY,
    equipement_id    bigint NOT NULL REFERENCES equipements(id) ON DELETE CASCADE,
    type             varchar(12) NOT NULL CHECK (type IN ('ENTREE','REMISE','RETOUR','PANNE','REPARATION','PERTE','RETRAIT')),
    agent_terrain_id bigint,
    equipe_id        bigint,
    fait_le          timestamptz NOT NULL DEFAULT now(),
    fait_par         varchar(64) NOT NULL,
    commentaire      text
);
CREATE INDEX idx_mouvements_equipement ON mouvements_equipement(equipement_id, fait_le DESC);
