-- RGPH-4 Madagascar : schéma initial de la plateforme d'affectation et de reporting
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE regions (
    code        varchar(4)   PRIMARY KEY,
    nom         varchar(120) NOT NULL
);

CREATE TABLE districts (
    code        varchar(6)   PRIMARY KEY,
    nom         varchar(120) NOT NULL,
    region_code varchar(4)   NOT NULL REFERENCES regions(code)
);

CREATE TABLE communes (
    code          varchar(8)   PRIMARY KEY,
    nom           varchar(120) NOT NULL,
    district_code varchar(6)   NOT NULL REFERENCES districts(code),
    milieu        varchar(10),
    geom          geometry(MultiPolygon, 4326)
);
CREATE INDEX idx_communes_district ON communes(district_code);
CREATE INDEX idx_communes_geom ON communes USING gist(geom);

CREATE TABLE equipes (
    id          bigserial    PRIMARY KEY,
    code        varchar(20)  NOT NULL UNIQUE,
    nom         varchar(120) NOT NULL,
    region_code varchar(4)   REFERENCES regions(code),
    district_code varchar(6) REFERENCES districts(code),
    actif       boolean      NOT NULL DEFAULT true,
    cree_le     timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE utilisateurs (
    id                 bigserial    PRIMARY KEY,
    login              varchar(64)  NOT NULL UNIQUE,
    nom                varchar(120) NOT NULL,
    prenom             varchar(120),
    telephone          varchar(32),
    email              varchar(160),
    role               varchar(30)  NOT NULL
        CHECK (role IN ('ADMIN','SUPERVISEUR_NATIONAL','SUPERVISEUR_REGIONAL','SUPERVISEUR_DEPARTEMENTAL','CONTROLEUR','CHEF_EQUIPE','AGENT')),
    equipe_id          bigint       REFERENCES equipes(id),
    region_code        varchar(4)   REFERENCES regions(code),
    district_code      varchar(6)   REFERENCES districts(code),
    mot_de_passe       varchar(100) NOT NULL,
    actif              boolean      NOT NULL DEFAULT true,
    csweb_synchro_le   timestamptz,
    csweb_erreur       varchar(500),
    derniere_connexion timestamptz,
    cree_le            timestamptz  NOT NULL DEFAULT now(),
    modifie_le         timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_utilisateurs_equipe ON utilisateurs(equipe_id);

CREATE TABLE jetons_rafraichissement (
    id             bigserial   PRIMARY KEY,
    jeton_hash     varchar(64)    NOT NULL UNIQUE,
    utilisateur_id bigint      NOT NULL REFERENCES utilisateurs(id) ON DELETE CASCADE,
    expire_le      timestamptz NOT NULL,
    revoque        boolean     NOT NULL DEFAULT false,
    appareil       varchar(200),
    cree_le        timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE affectations_commune (
    id           bigserial   PRIMARY KEY,
    commune_code varchar(8)  NOT NULL REFERENCES communes(code),
    equipe_id    bigint      NOT NULL REFERENCES equipes(id),
    affecte_par  varchar(64) NOT NULL,
    affecte_le   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (commune_code, equipe_id)
);

CREATE TABLE pre_zd (
    code              varchar(12) PRIMARY KEY,
    commune_code      varchar(8)  NOT NULL REFERENCES communes(code),
    numero            varchar(3)  NOT NULL,
    population_estimee integer,
    menages_estimes   integer,
    equipe_id         bigint      REFERENCES equipes(id),
    statut            varchar(20) NOT NULL DEFAULT 'A_AFFECTER'
        CHECK (statut IN ('A_AFFECTER','AFFECTEE','EN_COURS','DECOUPAGE_SOUMIS','VALIDEE')),
    affecte_par       varchar(64),
    affecte_le        timestamptz,
    geom              geometry(MultiPolygon, 4326),
    UNIQUE (commune_code, numero)
);
CREATE INDEX idx_prezd_equipe ON pre_zd(equipe_id);
CREATE INDEX idx_prezd_geom ON pre_zd USING gist(geom);

CREATE TABLE ilots (
    id                   bigserial   PRIMARY KEY,
    pre_zd_code          varchar(12) NOT NULL REFERENCES pre_zd(code),
    numero               varchar(6)  NOT NULL,
    agent_id             bigint      REFERENCES utilisateurs(id),
    statut               varchar(20) NOT NULL DEFAULT 'A_FAIRE'
        CHECK (statut IN ('A_FAIRE','EN_COURS','TERMINE')),
    structures_attendues integer,
    affecte_par          varchar(64),
    affecte_le           timestamptz,
    UNIQUE (pre_zd_code, numero)
);
CREATE INDEX idx_ilots_agent ON ilots(agent_id);

CREATE TABLE paquets_cartes (
    id              bigserial    PRIMARY KEY,
    type            varchar(20)  NOT NULL CHECK (type IN ('RASTER_PREZD','VECTEUR_COMMUNE')),
    commune_code    varchar(8)   NOT NULL REFERENCES communes(code),
    pre_zd_code     varchar(12)  REFERENCES pre_zd(code),
    version         integer      NOT NULL,
    nom_fichier     varchar(80)  NOT NULL UNIQUE,
    taille_octets   bigint       NOT NULL,
    md5             varchar(32)    NOT NULL,
    sha256          varchar(64)    NOT NULL,
    zone_tampon_m   integer,
    statut          varchar(10)  NOT NULL DEFAULT 'BROUILLON' CHECK (statut IN ('BROUILLON','PUBLIE','RETIRE')),
    chemin_stockage varchar(300) NOT NULL,
    chemin_csweb    varchar(300),
    commentaire     varchar(500),
    cree_par        varchar(64)  NOT NULL,
    cree_le         timestamptz  NOT NULL DEFAULT now(),
    publie_par      varchar(64),
    publie_le       timestamptz,
    CHECK ((type = 'RASTER_PREZD' AND pre_zd_code IS NOT NULL) OR (type = 'VECTEUR_COMMUNE' AND pre_zd_code IS NULL))
);
CREATE INDEX idx_paquets_commune ON paquets_cartes(commune_code);

CREATE TABLE decoupages (
    id           bigserial    PRIMARY KEY,
    pre_zd_code  varchar(12)  NOT NULL REFERENCES pre_zd(code),
    version      integer      NOT NULL,
    statut       varchar(10)  NOT NULL DEFAULT 'SOUMIS' CHECK (statut IN ('SOUMIS','VALIDE','REJETE')),
    soumis_par   varchar(64)  NOT NULL,
    soumis_le    timestamptz  NOT NULL DEFAULT now(),
    decide_par   varchar(64),
    decide_le    timestamptz,
    commentaire  varchar(1000),
    motif_rejet  varchar(1000),
    UNIQUE (pre_zd_code, version)
);

CREATE TABLE zd (
    id           bigserial  PRIMARY KEY,
    decoupage_id bigint     NOT NULL REFERENCES decoupages(id) ON DELETE CASCADE,
    numero       varchar(4) NOT NULL,
    ilots        text[]     NOT NULL,
    menages      integer,
    population   integer,
    UNIQUE (decoupage_id, numero)
);

CREATE TABLE journal (
    id                bigserial    PRIMARY KEY,
    horodatage        timestamptz  NOT NULL DEFAULT now(),
    utilisateur       varchar(64),
    role              varchar(30),
    action            varchar(60)  NOT NULL,
    objet_type        varchar(40),
    objet_id          varchar(80),
    details           jsonb,
    ip                varchar(64),
    agent_utilisateur varchar(300)
);
CREATE INDEX idx_journal_horodatage ON journal(horodatage DESC);
CREATE INDEX idx_journal_utilisateur ON journal(utilisateur);

-- Le journal n'est jamais modifié ni effacé par l'application
CREATE OR REPLACE FUNCTION journal_immuable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Le journal est en ajout seul';
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER tr_journal_immuable BEFORE UPDATE OR DELETE ON journal
    FOR EACH ROW EXECUTE FUNCTION journal_immuable();
