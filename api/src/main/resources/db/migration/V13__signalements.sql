-- Signalements (sprint G5, 04/12/2026) : un chef d'équipe, un agent ou un contrôleur signale un problème sur une pré-ZD ou une
-- équipe (carte absente ou illisible, limite erronée, localité manquante, tablette, synchronisation, autre) ; le signalement est
-- affecté à un responsable (labo SIG, cellule carto, informatique), suivi par statut, et commenté.
CREATE TABLE signalements (
    id                 BIGSERIAL PRIMARY KEY,
    categorie          VARCHAR(30)  NOT NULL,
    titre              VARCHAR(200) NOT NULL,
    description        TEXT,
    commune_code       VARCHAR(10)  REFERENCES communes (code),
    pre_zd_code        VARCHAR(20)  REFERENCES pre_zd (code),
    equipe_id          BIGINT       REFERENCES equipes (id),
    responsable        VARCHAR(30)  NOT NULL DEFAULT 'NON_AFFECTE',
    statut             VARCHAR(20)  NOT NULL DEFAULT 'A_TRAITER',
    priorite           VARCHAR(10)  NOT NULL DEFAULT 'NORMALE',
    photo_chemin       VARCHAR(300),
    photo_type         VARCHAR(60),
    cree_par           VARCHAR(80)  NOT NULL,
    cree_par_role      VARCHAR(40),
    cree_le            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    modifie_le         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    pris_en_charge_par VARCHAR(80),
    resolu_le          TIMESTAMPTZ,
    reponse            TEXT
);
CREATE INDEX idx_signalements_statut      ON signalements (statut);
CREATE INDEX idx_signalements_responsable ON signalements (responsable);
CREATE INDEX idx_signalements_commune     ON signalements (commune_code);
CREATE INDEX idx_signalements_prezd       ON signalements (pre_zd_code);
CREATE INDEX idx_signalements_equipe      ON signalements (equipe_id);

CREATE TABLE signalement_commentaires (
    id             BIGSERIAL PRIMARY KEY,
    signalement_id BIGINT      NOT NULL REFERENCES signalements (id) ON DELETE CASCADE,
    auteur         VARCHAR(80) NOT NULL,
    role           VARCHAR(40),
    texte          TEXT        NOT NULL,
    le             TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_signalement_commentaires ON signalement_commentaires (signalement_id, le);
