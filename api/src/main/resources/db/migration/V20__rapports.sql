-- Sprint G9 : rapports de coordination générés (PDF archivés dans le stockage, dossier rapports/)
CREATE TABLE rapports (
    id            bigserial PRIMARY KEY,
    type          varchar(20)  NOT NULL,
    titre         varchar(200) NOT NULL,
    region_code   varchar(4),
    periode_du    date         NOT NULL,
    periode_au    date         NOT NULL,
    genere_le     timestamptz  NOT NULL DEFAULT now(),
    genere_par    varchar(80),
    chemin        varchar(300) NOT NULL,
    taille_octets bigint       NOT NULL DEFAULT 0
);
CREATE INDEX idx_rapports_genere_le ON rapports (genere_le DESC);
