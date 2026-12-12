-- Rôles paramétrables et matrice des permissions (modèle KATS PRAPS-2, demande d'Oumar du 12/12/2026).
-- Les huit rôles système (code = profil de base Role) sont semés par l'application au démarrage avec les droits du 03/12/2026.
CREATE TABLE roles (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(40) NOT NULL UNIQUE,
    libelle     VARCHAR(80) NOT NULL,
    description TEXT,
    systeme     BOOLEAN NOT NULL DEFAULT FALSE,
    cree_le     TIMESTAMPTZ NOT NULL DEFAULT now(),
    modifie_le  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE role_permissions (
    role_id    BIGINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission VARCHAR(60) NOT NULL,
    PRIMARY KEY (role_id, permission)
);

-- Rôles attribués en plus du profil de base (utilisateurs.role) ; les permissions d'un compte = union de tous ses rôles.
CREATE TABLE utilisateur_roles (
    utilisateur_id BIGINT NOT NULL REFERENCES utilisateurs(id) ON DELETE CASCADE,
    role_id        BIGINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (utilisateur_id, role_id)
);
CREATE INDEX idx_utilisateur_roles_role ON utilisateur_roles(role_id);
