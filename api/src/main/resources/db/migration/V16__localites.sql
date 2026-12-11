-- Localités attendues par pré-ZD (sprint G3) : villages, hameaux ou quartiers que l'agent doit trouver sur le terrain.
-- Saisies, importées (CSV) ou proposées depuis les fokontany du SIG ; reprises dans le manifeste de l'équipe.
CREATE TABLE localites (
    id              bigserial PRIMARY KEY,
    pre_zd_code     varchar(16) NOT NULL REFERENCES pre_zd(code) ON DELETE CASCADE,
    nom             varchar(120) NOT NULL,
    type            varchar(12) NOT NULL DEFAULT 'VILLAGE' CHECK (type IN ('VILLAGE','HAMEAU','QUARTIER','AUTRE')),
    menages_estimes integer,
    longitude       double precision,
    latitude        double precision,
    source          varchar(8) NOT NULL DEFAULT 'SAISIE' CHECK (source IN ('SAISIE','IMPORT','SIG')),
    ordre           integer NOT NULL DEFAULT 0,
    UNIQUE (pre_zd_code, nom)
);
CREATE INDEX idx_localites_pre_zd ON localites(pre_zd_code);
