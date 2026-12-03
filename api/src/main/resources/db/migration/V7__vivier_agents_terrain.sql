-- Vivier des agents de terrain (03/12/2026) : on importe ou on saisit d'abord les personnes, puis on compose une équipe
-- en choisissant son chef et ses agents. Le compte de tablette (login ZXXXYY, code à 4 chiffres) est créé à ce moment-là :
-- utilisateur_id relie la personne à son compte tant qu'elle est membre d'une équipe ; NULL = disponible.
CREATE TABLE agents_terrain (
    id             bigserial    PRIMARY KEY,
    nom            varchar(120) NOT NULL,
    prenom         varchar(120),
    telephone      varchar(40),
    email          varchar(200),
    region_code    varchar(4)   REFERENCES regions(code),
    district_code  varchar(6)   REFERENCES districts(code),
    utilisateur_id bigint       UNIQUE REFERENCES utilisateurs(id) ON DELETE SET NULL,
    cree_le        timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX agents_terrain_zone_idx ON agents_terrain (region_code, district_code);

-- Les chefs et agents déjà créés (import du 01/12) entrent dans le vivier, rattachés à leur compte.
INSERT INTO agents_terrain (nom, prenom, telephone, email, region_code, district_code, utilisateur_id)
SELECT nom, prenom, telephone, email, region_code, district_code, id FROM utilisateurs
WHERE role IN ('CHEF_EQUIPE', 'AGENT');
