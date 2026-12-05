-- Dossier SIG d'une commune (shapefiles du labo cartographique) : fokontany et bâtis numérisés au bureau.
CREATE TABLE fokontany (
    code         varchar(12) PRIMARY KEY,                 -- ex. 11614001 (commune + 3 chiffres)
    commune_code varchar(8)  NOT NULL REFERENCES communes(code),
    numero       varchar(3)  NOT NULL,
    nom          varchar(120) NOT NULL,
    geom         geometry(MultiPolygon, 4326),
    UNIQUE (commune_code, numero)
);
CREATE INDEX idx_fokontany_commune ON fokontany(commune_code);
CREATE INDEX idx_fokontany_geom ON fokontany USING gist(geom);

-- Bâtis issus de la numérisation (BATI BUREAU) : servent de données test aux concessions tant que le breakout n'est pas branché.
CREATE TABLE batiments (
    code          varchar(20) PRIMARY KEY,                -- CODEBATI, ex. 1161400502700021
    pre_zd_code   varchar(12) NOT NULL REFERENCES pre_zd(code),
    ilot_numero   varchar(6)  NOT NULL,
    numero        varchar(6)  NOT NULL,
    menages_av    integer,
    population_av integer,
    geom          geometry(MultiPolygon, 4326),
    point         geometry(Point, 4326)                   -- centroïde, pour la carte des concessions
);
CREATE INDEX idx_batiments_pre_zd ON batiments(pre_zd_code, ilot_numero);
CREATE INDEX idx_batiments_point ON batiments USING gist(point);
