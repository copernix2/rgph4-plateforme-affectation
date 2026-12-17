-- Évaluation QCM de la formation (demande d'Oumar du 16/12/2026, modèle de l'appli superviseur du Niger) : l'agent passe
-- l'épreuve sur la tablette (appli CARTO_EVAL, dictionnaire EVAL_DICT) en saisissant son matricule et son nom, la note remonte
-- dans CSWeb à la synchronisation ; la plateforme la relit et la rattache à la personne du vivier qui porte ce matricule.
-- Une note qui ne trouve personne (matricule mal saisi, compte démo) est rattachée à la main (find_mark / assign_mark du Niger).

ALTER TABLE agents_terrain ADD COLUMN matricule varchar(6);
CREATE UNIQUE INDEX agents_terrain_matricule_uk ON agents_terrain (upper(matricule)) WHERE matricule IS NOT NULL;

CREATE TABLE evaluations_qcm (
    id             bigserial    PRIMARY KEY,
    cle_cas        varchar(40)  NOT NULL UNIQUE,      -- clé du cas CSPro (EV_EQUIPE + EV_MATRICULE)
    guid_cas       uuid,
    equipe         varchar(4)   NOT NULL,             -- univers ZXXX de l'équipe (0999 = compte démo)
    matricule      varchar(12),                       -- tel que saisi sur la tablette (EV_MATRICULE a6)
    login          varchar(12),                       -- compte utilisé pour l'épreuve
    nom            varchar(160),
    note           integer,
    nb_questions   integer,
    statut         integer      NOT NULL DEFAULT 0,   -- 1 en cours, 2 terminée, 3 temps écoulé
    debut          varchar(20),
    duree_s        integer,
    formateur      varchar(12),
    agent_id       bigint       REFERENCES agents_terrain(id) ON DELETE SET NULL,
    rattachement   varchar(16),                       -- MATRICULE (automatique) ou MANUEL
    rattache_par   varchar(120),
    rattache_le    timestamptz,
    supprimee      boolean      NOT NULL DEFAULT false,
    recue_le       timestamptz  NOT NULL DEFAULT now(),
    modifiee_le    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX evaluations_qcm_agent_idx ON evaluations_qcm (agent_id);
CREATE INDEX evaluations_qcm_equipe_idx ON evaluations_qcm (equipe);

-- Les rôles système déjà semés reçoivent les deux permissions (NOMS de constante, voir V31) ; sur une base neuve,
-- la semence de Permission.java les donne déjà et ces insertions ne font rien.
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, 'EVALUATIONS_LIRE' FROM roles r
WHERE r.code IN ('ADMIN', 'SUPERVISEUR_NATIONAL', 'SUPERVISEUR_REGIONAL', 'SUPERVISEUR_DEPARTEMENTAL', 'CONTROLEUR')
ON CONFLICT DO NOTHING;
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, 'EVALUATIONS_RATTACHER' FROM roles r
WHERE r.code IN ('ADMIN', 'SUPERVISEUR_NATIONAL', 'SUPERVISEUR_REGIONAL', 'SUPERVISEUR_DEPARTEMENTAL')
ON CONFLICT DO NOTHING;
