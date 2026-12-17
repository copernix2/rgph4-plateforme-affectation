-- Détail de l'évaluation QCM (décision d'Oumar du 17/12/2026) : les résultats ne se voient que sur la plateforme, avec pour chaque
-- agent les questions réussies et ratées. La tablette envoie, question par question, le n° de la banque, la réponse donnée et la
-- bonne réponse (enregistrement EV_QUESTION de EVAL_DICT) ; le texte des questions vient de la même banque, importée ici.

CREATE TABLE qcm_questions (
    numero      integer      PRIMARY KEY,          -- N° de la banque (QQ_ID de la tablette)
    theme       varchar(120),
    libelle     text         NOT NULL,
    reponse_a   text,
    reponse_b   text,
    reponse_c   text,
    reponse_d   text,
    bonne       integer      NOT NULL,             -- 1 = A … 4 = D
    active      boolean      NOT NULL DEFAULT true,
    importee_le timestamptz  NOT NULL DEFAULT now(),
    importee_par varchar(120)
);

-- [{"q":12,"r":2,"a":4,"p":0}, …] : n° de question, réponse donnée (null = sans réponse), bonne réponse, point
ALTER TABLE evaluations_qcm ADD COLUMN reponses jsonb;

INSERT INTO role_permissions (role_id, permission)
SELECT r.id, 'EVALUATIONS_BANQUE' FROM roles r WHERE r.code IN ('ADMIN', 'SUPERVISEUR_NATIONAL')
ON CONFLICT DO NOTHING;
