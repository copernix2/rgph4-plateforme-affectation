-- Supervision de terrain (sprint G10) : fiches de visite du contrôleur (ou d'un superviseur) auprès d'une équipe.
CREATE TABLE visites_controle (
    id                    bigserial PRIMARY KEY,
    equipe_id             bigint NOT NULL REFERENCES equipes(id) ON DELETE CASCADE,
    pre_zd_code           varchar(16) REFERENCES pre_zd(code) ON DELETE SET NULL,
    date_visite           date NOT NULL,
    controleur_login      varchar(64) NOT NULL,
    ilots_verifies        text[] NOT NULL DEFAULT '{}',
    structures_verifiees  integer,
    conforme              boolean,
    constats              text NOT NULL,
    recommandations       text,
    cree_le               timestamptz NOT NULL DEFAULT now(),
    modifie_le            timestamptz
);
CREATE INDEX idx_visites_equipe ON visites_controle(equipe_id, date_visite DESC);
