-- Comptes web (sprint G17) : mot de passe initial à changer (expire après app.securite.mdp-initial-jours),
-- réinitialisation par lien e-mail à usage unique.
ALTER TABLE utilisateurs ADD COLUMN mdp_a_changer boolean NOT NULL DEFAULT false,
                         ADD COLUMN mdp_modifie_le timestamptz;
CREATE TABLE jetons_reinitialisation (
    id             bigserial PRIMARY KEY,
    utilisateur_id bigint NOT NULL REFERENCES utilisateurs(id) ON DELETE CASCADE,
    jeton_hash     varchar(64) NOT NULL UNIQUE,
    expire_le      timestamptz NOT NULL,
    utilise_le     timestamptz,
    cree_le        timestamptz NOT NULL DEFAULT now(),
    adresse        varchar(64)
);
CREATE INDEX idx_jetons_reinit_utilisateur ON jetons_reinitialisation(utilisateur_id);
