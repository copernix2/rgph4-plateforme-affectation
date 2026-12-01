-- Phase (chiffre Z des logins ZXXXYY) : 0 = formation, 1 = terrain (test de cartographie). Permet de séparer les données
-- de formation de celles du terrain. Le code d'équipe (001…N) est unique par phase.
ALTER TABLE equipes ADD COLUMN phase integer NOT NULL DEFAULT 1 CHECK (phase BETWEEN 0 AND 9);
ALTER TABLE equipes DROP CONSTRAINT equipes_code_key;
ALTER TABLE equipes ADD CONSTRAINT equipes_phase_code_key UNIQUE (phase, code);
ALTER TABLE utilisateurs ADD COLUMN phase integer CHECK (phase BETWEEN 0 AND 9);
UPDATE utilisateurs u SET phase = e.phase FROM equipes e WHERE e.id = u.equipe_id;
