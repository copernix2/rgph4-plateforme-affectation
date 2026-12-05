-- Cas CSPro écrits par la plateforme dans les dictionnaires de CSWeb (REF_PREZD, BATI, AFFECT, EQUIPE_TERRAIN) : ce que
-- la tablette reçoit par syncdata avec son univers ZXXX. Une ligne par cas et par équipe ; la version monte à chaque
-- changement de contenu (révision de l'horloge vectorielle « plateforme ») ; envoye_version dit ce que CSWeb a reçu.
CREATE TABLE cas_csweb (
    id              bigserial     PRIMARY KEY,
    dictionnaire    varchar(40)   NOT NULL,
    cle             varchar(40)   NOT NULL,
    guid            uuid          NOT NULL,
    equipe_id       bigint        REFERENCES equipes(id) ON DELETE SET NULL,
    pre_zd_code     varchar(12),
    libelle         varchar(120),
    texte           text          NOT NULL,
    actif           boolean       NOT NULL DEFAULT true,   -- false : retiré (réaffectation, membre parti) ; le cas reste connu
    supprime        boolean       NOT NULL DEFAULT false,  -- true : envoyé à CSWeb avec deleted (BATI, AFFECT)
    version         integer       NOT NULL DEFAULT 1,
    envoye_version  integer       NOT NULL DEFAULT 0,
    envoye_le       timestamptz,
    erreur          varchar(500),
    tentatives      integer       NOT NULL DEFAULT 0,
    modifie_le      timestamptz   NOT NULL DEFAULT now(),
    UNIQUE (dictionnaire, cle)
);
CREATE INDEX idx_cas_csweb_equipe ON cas_csweb(equipe_id);
CREATE INDEX idx_cas_csweb_a_envoyer ON cas_csweb(dictionnaire) WHERE envoye_version < version;
